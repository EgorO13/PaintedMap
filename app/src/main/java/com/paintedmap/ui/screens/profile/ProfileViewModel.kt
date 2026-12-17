package com.paintedmap.ui.screens.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.paintedmap.core.model.SettingsRepository
import com.paintedmap.data.RussiaRegions
import com.paintedmap.domain.model.LoadResult
import com.paintedmap.domain.model.NetworkError
import com.paintedmap.domain.model.userMessage
import com.paintedmap.domain.repository.UserRepository
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel


@OptIn(FlowPreview::class)
@HiltViewModel(assistedFactory = ProfileViewModel.Factory::class)
class ProfileViewModel @AssistedInject constructor(
    @Assisted private val userId: Int,
    private val userRepository: UserRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(userId: Int): ProfileViewModel
    }
    private val currentUserId: Int = 1
    private val isOwnProfile = userId == currentUserId
    private val searchQuery = MutableStateFlow("")
    private val _uiState = MutableStateFlow(
        ProfileUiState(
            userId = userId,
            isOwnProfile = isOwnProfile
        )
    )
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()

    private var refreshJob: Job? = null
    private var searchJob: Job? = null
    private var rateLimitJob: Job? = null
    private var circuitJob: Job? = null

    init {
        observeLocalCache()
        refreshData(force = false)

        if (isOwnProfile) {
            viewModelScope.launch {
                searchQuery
                    .debounce(300L)
                    .distinctUntilChanged()
                    .collectLatest { query ->
                        if (query.isNotBlank()) {
                            performSearch(query)
                        }
                    }
            }
        }
    }

    private fun observeLocalCache() {
        if (isOwnProfile) {
            viewModelScope.launch {
                combine(
                    userRepository.observeUser(userId),
                    userRepository.observeSubscriptions(userId),
                    searchQuery
                ) { cachedUser, cachedSubs, query ->
                    Triple(cachedUser, cachedSubs, query)
                }.collect { (cachedUser, cachedSubs, query) ->
                    val user = cachedUser.data
                    _uiState.update { state ->
                        val updatedAuthors = if (query.isBlank()) {
                            val list = cachedSubs.data.map {
                                ProfileAuthorUiState(it.userId, it.userName, it.userNickName)
                            }
                            if (list.isEmpty() && state.authorsState is AuthorsListState.Loading) {
                                state.authorsState
                            } else if (list.isEmpty()) {
                                AuthorsListState.Empty
                            } else {
                                AuthorsListState.Content(list = list)
                            }
                        } else {
                            state.authorsState
                        }

                        state.copy(
                            userId = user?.userId ?: state.userId,
                            userName = user?.userName ?: state.userName,
                            userNickName = user?.userNickName ?: state.userNickName,
                            userSubAmount = user?.userSubsCount ?: state.userSubAmount,
                            userAuthorsAmount = user?.userAuthorsCount ?: state.userAuthorsAmount,
                            userRegionsAmount = user?.userRegionsCount ?: state.userRegionsAmount,
                            authorsState = updatedAuthors
                        )
                    }
                }
            }
        } else {
            viewModelScope.launch {
                combine(
                    userRepository.observeUser(userId),
                    userRepository.observeUserRegions(userId),
                    userRepository.observeIsSubscribed(currentUserId, userId),
                    settingsRepository.settings
                ) { cachedUser, cachedRegions, subscribed, appSettings ->
                    val user = cachedUser.data
                    val visitedSet = RussiaRegions.filter { it.id in cachedRegions.data }.toSet()
                    _uiState.value.copy(
                        userId = user?.userId ?: _uiState.value.userId,
                        userName = user?.userName ?: _uiState.value.userName,
                        userNickName = user?.userNickName ?: _uiState.value.userNickName,
                        userSubAmount = user?.userSubsCount ?: _uiState.value.userSubAmount,
                        userAuthorsAmount = user?.userAuthorsCount ?: _uiState.value.userAuthorsAmount,
                        userRegionsAmount = user?.userRegionsCount ?: visitedSet.size,
                        visitedRegions = visitedSet,
                        isSubscribed = subscribed,
                        fillColor = androidx.compose.ui.graphics.Color(appSettings.mapFillColorArgb),
                        circuitColor = androidx.compose.ui.graphics.Color(appSettings.mapCircuitColorArgb)
                    )
                }.collect { newState ->
                    _uiState.value = newState
                }
            }
        }
    }

    private fun refreshData(force: Boolean) {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            userRepository.syncPendingOperations()
            val userRes = userRepository.refreshUser(userId, force = force)
            if (isOwnProfile) {
                val subsRes = userRepository.refreshSubscriptions(userId, force = force)
                if (userRes is LoadResult.Failure && subsRes is LoadResult.Failure) {
                    handleRateLimitIfNeeded(userRes.error)
                    if (_uiState.value.authorsState is AuthorsListState.Loading) {
                        _uiState.update {
                            it.copy(
                                authorsState = AuthorsListState.Error(
                                    error = userRes.error,
                                    message = userRes.error.userMessage()
                                )
                            )
                        }
                    }
                }
            } else {
                userRepository.refreshUserRegions(userId, force = force)
                userRepository.refreshSubscriptions(currentUserId, force = false)
            }
        }
    }

    private fun performSearch(query: String) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _uiState.update { it.copy(authorsState = AuthorsListState.Loading) }
            when (val result = userRepository.searchUsers(query = query, cursor = null)) {
                is LoadResult.Success -> {
                    val mapped = result.value.items
                        .filter { it.userId != userId }
                        .map { ProfileAuthorUiState(it.userId, it.userName, it.userNickName) }
                    _uiState.update {
                        it.copy(
                            authorsState = if (mapped.isEmpty()) {
                                AuthorsListState.EmptySearch
                            } else {
                                AuthorsListState.Content(
                                    list = mapped,
                                    nextCursor = result.value.nextCursor
                                )
                            }
                        )
                    }
                }
                is LoadResult.Failure -> {
                    handleRateLimitIfNeeded(result.error)
                    _uiState.update {
                        it.copy(
                            authorsState = AuthorsListState.Error(
                                error = result.error,
                                message = result.error.userMessage()
                            )
                        )
                    }
                }
            }
        }
    }

    fun onAction(action: ProfileAction) {
        when (action) {
            is ProfileAction.SearchAuthorChanged -> {
                _uiState.update { it.copy(search = action.search) }
                searchQuery.value = action.search
            }
            ProfileAction.ShareClicked -> {
                _uiState.update { it.copy(shareProfile = !it.shareProfile) }
            }
            ProfileAction.RetryClicked, ProfileAction.Refresh -> {
                if (!_uiState.value.isRetryBlocked) {
                    if (isOwnProfile && searchQuery.value.isNotBlank()) {
                        performSearch(searchQuery.value)
                    } else {
                        refreshData(force = action is ProfileAction.RetryClicked)
                    }
                }
            }
            ProfileAction.ToggleSubscriptionClicked -> {
                if (!isOwnProfile && !_uiState.value.isSubscriptionLoading) {
                    toggleSubscription()
                }
            }
            is ProfileAction.CircuitRegionClicked -> {
                circuitJob?.cancel()
                circuitJob = viewModelScope.launch {
                    _uiState.update { it.copy(circuitedRegion = action.region) }
                    delay(3000L)
                    _uiState.update { it.copy(circuitedRegion = null) }
                }
            }
            ProfileAction.LoadNextPage,
            is ProfileAction.AuthorClicked -> Unit
        }
    }

    private fun toggleSubscription() {
        val currentlySubscribed = _uiState.value.isSubscribed
        viewModelScope.launch {
            _uiState.update { it.copy(isSubscriptionLoading = true) }
            val result = if (currentlySubscribed) {
                userRepository.unsubscribe(followerId = currentUserId, followingId = userId)
            } else {
                userRepository.subscribe(followerId = currentUserId, followingId = userId)
            }
            if (result is LoadResult.Failure) {
                handleRateLimitIfNeeded(result.error)
            }
            _uiState.update { it.copy(isSubscriptionLoading = false) }
        }
    }

    private fun handleRateLimitIfNeeded(error: NetworkError) {
        if (error is NetworkError.RateLimited) {
            rateLimitJob?.cancel()
            val delayMs = error.retryAfter?.inWholeMilliseconds ?: 5_000L
            rateLimitJob = viewModelScope.launch {
                _uiState.update { it.copy(isRetryBlocked = true) }
                delay(delayMs)
                _uiState.update { it.copy(isRetryBlocked = false) }
            }
        }
    }
}
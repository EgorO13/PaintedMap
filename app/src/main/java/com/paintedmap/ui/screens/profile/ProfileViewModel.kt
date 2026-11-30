package com.paintedmap.ui.screens.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.paintedmap.data.RussiaRegions
import com.paintedmap.domain.model.LoadResult
import com.paintedmap.domain.model.NetworkError
import com.paintedmap.domain.model.User
import com.paintedmap.domain.model.UserPage
import com.paintedmap.domain.model.userMessage
import com.paintedmap.domain.repository.UserRepository
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@OptIn(FlowPreview::class)
class ProfileViewModel(
    private val userId: Int,
    private val currentUserId: Int = 1,
    private val userRepository: UserRepository,
) : ViewModel() {
    private val isOwnProfile = userId == currentUserId
    private val searchQuery = MutableStateFlow("")
    private val _uiState = MutableStateFlow(
        ProfileUiState(
            userId = userId,
            isOwnProfile = isOwnProfile
        )
    )
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var nextPageJob: Job? = null
    private var rateLimitJob: Job? = null
    private var circuitJob: Job? = null

    init {
        if (isOwnProfile) {
            viewModelScope.launch {
                searchQuery
                    .debounce(300L)
                    .distinctUntilChanged()
                    .collectLatest { query ->
                        loadOwnProfileData(query)
                    }
            }
        } else {
            loadOtherUserProfileData()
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
                    if (isOwnProfile) loadOwnProfileData(searchQuery.value)
                    else loadOtherUserProfileData()
                }
            }
            ProfileAction.LoadNextPage -> {
                if (isOwnProfile) loadNextPage()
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

            when (result) {
                is LoadResult.Success -> {
                    val delta = if (currentlySubscribed) -1 else 1
                    _uiState.update { state ->
                        state.copy(
                            isSubscribed = !currentlySubscribed,
                            isSubscriptionLoading = false,
                            userSubAmount = (state.userSubAmount + delta).coerceAtLeast(0)
                        )
                    }
                }
                is LoadResult.Failure -> {
                    handleRateLimitIfNeeded(result.error)
                    _uiState.update { it.copy(isSubscriptionLoading = false) }
                }
            }
        }
    }

    private fun loadOtherUserProfileData() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            coroutineScope {
                val userDeferred = async { userRepository.getUserById(userId) }
                val regionsDeferred = async { userRepository.getUserRegions(userId) }
                val mySubsDeferred = async { userRepository.getSubscriptions(currentUserId, cursor = null) }

                val userResult = userDeferred.await()
                val regionsResult = regionsDeferred.await()
                val mySubsResult = mySubsDeferred.await()

                val loadedUser = (userResult as? LoadResult.Success)?.value
                val visitedSet = if (regionsResult is LoadResult.Success) {
                    RussiaRegions.filter { it.id in regionsResult.value }.toSet()
                } else {
                    emptySet()
                }
                val subscribed = if (mySubsResult is LoadResult.Success) {
                    mySubsResult.value.items.any { it.userId == userId }
                } else {
                    _uiState.value.isSubscribed
                }

                _uiState.update { state ->
                    state.copy(
                        userId = loadedUser?.userId ?: state.userId,
                        userName = loadedUser?.userName ?: state.userName,
                        userNickName = loadedUser?.userNickName ?: state.userNickName,
                        userSubAmount = loadedUser?.userSubsCount ?: state.userSubAmount,
                        userAuthorsAmount = loadedUser?.userAuthorsCount ?: state.userAuthorsAmount,
                        userRegionsAmount = loadedUser?.userRegionsCount ?: visitedSet.size,
                        visitedRegions = visitedSet,
                        isSubscribed = subscribed
                    )
                }
            }
        }
    }

    private fun loadOwnProfileData(query: String) {
        loadJob?.cancel()
        nextPageJob?.cancel()

        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(authorsState = AuthorsListState.Loading) }
            coroutineScope {
                val userDeferred = async { userRepository.getUserById(userId) }
                val listDeferred = async {
                    if (query.isBlank()) {
                        userRepository.getSubscriptions(userId = userId, cursor = null)
                    } else {
                        userRepository.searchUsers(query = query, cursor = null)
                    }
                }

                val userResult = userDeferred.await()
                val listResult = listDeferred.await()

                val loadedUser: User? = when (userResult) {
                    is LoadResult.Success -> userResult.value
                    is LoadResult.Failure -> null
                }

                if (userResult is LoadResult.Failure && listResult is LoadResult.Failure) {
                    handleRateLimitIfNeeded(userResult.error)
                    _uiState.update {
                        it.copy(
                            authorsState = AuthorsListState.Error(
                                error = userResult.error,
                                message = userResult.error.userMessage()
                            )
                        )
                    }
                    return@coroutineScope
                }

                val newAuthorsState = when (listResult) {
                    is LoadResult.Success -> mapPageToState(listResult.value, query)
                    is LoadResult.Failure -> {
                        handleRateLimitIfNeeded(listResult.error)
                        AuthorsListState.Error(
                            error = listResult.error,
                            message = listResult.error.userMessage()
                        )
                    }
                }

                _uiState.update { state ->
                    state.copy(
                        userId = loadedUser?.userId ?: state.userId,
                        userName = loadedUser?.userName ?: state.userName,
                        userNickName = loadedUser?.userNickName ?: state.userNickName,
                        userSubAmount = loadedUser?.userSubsCount ?: state.userSubAmount,
                        userAuthorsAmount = loadedUser?.userAuthorsCount ?: state.userAuthorsAmount,
                        userRegionsAmount = loadedUser?.userRegionsCount ?: state.userRegionsAmount,
                        authorsState = newAuthorsState
                    )
                }
            }
        }
    }

    private fun loadNextPage() {
        val currentAuthors = _uiState.value.authorsState as? AuthorsListState.Content ?: return
        val cursor = currentAuthors.nextCursor ?: return
        if (currentAuthors.isLoadingNextPage || _uiState.value.isRetryBlocked) return

        nextPageJob?.cancel()
        nextPageJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    authorsState = currentAuthors.copy(
                        isLoadingNextPage = true,
                        paginationError = null
                    )
                )
            }

            val query = searchQuery.value
            val result = if (query.isBlank()) {
                userRepository.getSubscriptions(userId = userId, cursor = cursor)
            } else {
                userRepository.searchUsers(query = query, cursor = cursor)
            }

            when (result) {
                is LoadResult.Success -> {
                    val newItems = result.value.items
                        .filter { it.userId != userId }
                        .map { ProfileAuthorUiState(it.userId, it.userName, it.userNickName) }

                    _uiState.update {
                        it.copy(
                            authorsState = currentAuthors.copy(
                                list = currentAuthors.list + newItems,
                                nextCursor = result.value.nextCursor,
                                isLoadingNextPage = false,
                                paginationError = null
                            )
                        )
                    }
                }
                is LoadResult.Failure -> {
                    handleRateLimitIfNeeded(result.error)
                    _uiState.update {
                        it.copy(
                            authorsState = currentAuthors.copy(
                                isLoadingNextPage = false,
                                paginationError = result.error
                            )
                        )
                    }
                }
            }
        }
    }

    private fun mapPageToState(page: UserPage, query: String): AuthorsListState {
        val mapped = page.items
            .filter { it.userId != userId }
            .map { ProfileAuthorUiState(it.userId, it.userName, it.userNickName) }

        return when {
            mapped.isEmpty() && query.isBlank() -> AuthorsListState.Empty
            mapped.isEmpty() && query.isNotBlank() -> AuthorsListState.EmptySearch
            else -> AuthorsListState.Content(
                list = mapped,
                nextCursor = page.nextCursor
            )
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
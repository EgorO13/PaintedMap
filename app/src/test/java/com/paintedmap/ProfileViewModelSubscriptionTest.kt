package com.paintedmap

import android.net.Uri
import com.paintedmap.core.model.AppSettings
import com.paintedmap.core.model.AppThemeMode
import com.paintedmap.core.model.SettingsRepository
import com.paintedmap.domain.model.CachedData
import com.paintedmap.domain.model.LoadResult
import com.paintedmap.domain.model.NetworkError
import com.paintedmap.domain.model.User
import com.paintedmap.domain.model.UserPage
import com.paintedmap.domain.repository.UserRepository
import com.paintedmap.ui.screens.profile.ProfileAction
import com.paintedmap.ui.screens.profile.ProfileViewModel
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModelSubscriptionTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var fakeRepo: FakeUserRepository
    private lateinit var fakeSettings: FakeSettingsRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakeRepo = FakeUserRepository()
        fakeSettings = FakeSettingsRepository()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun subscribeSuccess() = runTest(testDispatcher) {
        val vm = ProfileViewModel(2, fakeRepo, fakeSettings)
        runCurrent()

        vm.onAction(ProfileAction.ToggleSubscriptionClicked)
        runCurrent()

        assertTrue(vm.uiState.value.isSubscribed)
        assertFalse(vm.uiState.value.isSubscriptionLoading)
        assertEquals(1, fakeRepo.subscribeCalls)
    }

    @Test
    fun unsubscribeSuccess() = runTest(testDispatcher) {
        fakeRepo.isSubscribedFlow.value = true
        val vm = ProfileViewModel(2, fakeRepo, fakeSettings)
        runCurrent()

        vm.onAction(ProfileAction.ToggleSubscriptionClicked)
        runCurrent()

        assertFalse(vm.uiState.value.isSubscribed)
        assertFalse(vm.uiState.value.isSubscriptionLoading)
        assertEquals(1, fakeRepo.unsubscribeCalls)
    }

    @Test
    fun loadingBlocksDoubleClick() = runTest(testDispatcher) {
        val gate = CompletableDeferred<Unit>()
        fakeRepo.pendingGate = gate
        val vm = ProfileViewModel(2, fakeRepo, fakeSettings)
        runCurrent()

        vm.onAction(ProfileAction.ToggleSubscriptionClicked)
        runCurrent()
        assertTrue(vm.uiState.value.isSubscriptionLoading)

        vm.onAction(ProfileAction.ToggleSubscriptionClicked)
        runCurrent()
        assertEquals(1, fakeRepo.subscribeCalls)

        gate.complete(Unit)
        runCurrent()
        assertFalse(vm.uiState.value.isSubscriptionLoading)
        assertTrue(vm.uiState.value.isSubscribed)
    }

    @Test
    fun ownProfileIgnoresToggle() = runTest(testDispatcher) {
        val vm = ProfileViewModel(1, fakeRepo, fakeSettings)
        runCurrent()

        vm.onAction(ProfileAction.ToggleSubscriptionClicked)
        runCurrent()

        assertEquals(0, fakeRepo.subscribeCalls)
        assertEquals(0, fakeRepo.unsubscribeCalls)
    }

    @Test
    fun rateLimitBlocksRetry() = runTest(testDispatcher) {
        fakeRepo.nextResult = LoadResult.Failure(NetworkError.RateLimited(5.seconds))
        val vm = ProfileViewModel(2, fakeRepo, fakeSettings)
        runCurrent()

        vm.onAction(ProfileAction.ToggleSubscriptionClicked)
        runCurrent()

        assertTrue(vm.uiState.value.isRetryBlocked)
        assertFalse(vm.uiState.value.isSubscriptionLoading)

        advanceTimeBy(5_000L)
        runCurrent()
        assertFalse(vm.uiState.value.isRetryBlocked)
    }

    @Test
    fun rateLimitDefaultDelay() = runTest(testDispatcher) {
        fakeRepo.nextResult = LoadResult.Failure(NetworkError.RateLimited(retryAfter = null))
        val vm = ProfileViewModel(2, fakeRepo, fakeSettings)
        runCurrent()

        vm.onAction(ProfileAction.ToggleSubscriptionClicked)
        runCurrent()
        assertTrue(vm.uiState.value.isRetryBlocked)

        advanceTimeBy(5_000L)
        runCurrent()
        assertFalse(vm.uiState.value.isRetryBlocked)
    }

    @Test
    fun serverErrorResetsLoading() = runTest(testDispatcher) {
        fakeRepo.nextResult = LoadResult.Failure(NetworkError.NotFound)
        val vm = ProfileViewModel(2, fakeRepo, fakeSettings)
        runCurrent()

        vm.onAction(ProfileAction.ToggleSubscriptionClicked)
        runCurrent()

        assertFalse(vm.uiState.value.isSubscribed)
        assertFalse(vm.uiState.value.isSubscriptionLoading)
        assertFalse(vm.uiState.value.isRetryBlocked)
    }
}

private class FakeUserRepository : UserRepository {
    val isSubscribedFlow = MutableStateFlow(false)
    var nextResult: LoadResult<Unit> = LoadResult.Success(Unit)
    var pendingGate: CompletableDeferred<Unit>? = null
    var subscribeCalls = 0
    var unsubscribeCalls = 0

    override fun observeUser(userId: Int): Flow<CachedData<User?>> =
        flowOf(CachedData(User(userId, "author", "Author", 10, 5, 3), isStale = false, isOffline = false))

    override fun observeSubscriptions(userId: Int): Flow<CachedData<List<User>>> =
        flowOf(CachedData(emptyList(), isStale = false, isOffline = false))

    override fun observeIsSubscribed(followerId: Int, followingId: Int): Flow<Boolean> = isSubscribedFlow

    override fun observeUserRegions(userId: Int): Flow<CachedData<Set<String>>> =
        flowOf(CachedData(emptySet(), isStale = false, isOffline = false))

    override fun observeUserRegionPhotos(userId: Int): Flow<Map<String, String>> = flowOf(emptyMap())

    override suspend fun subscribe(followerId: Int, followingId: Int): LoadResult<Unit> {
        subscribeCalls++
        pendingGate?.await()
        if (nextResult is LoadResult.Success) isSubscribedFlow.value = true
        return nextResult
    }

    override suspend fun unsubscribe(followerId: Int, followingId: Int): LoadResult<Unit> {
        unsubscribeCalls++
        pendingGate?.await()
        if (nextResult is LoadResult.Success) isSubscribedFlow.value = false
        return nextResult
    }

    override suspend fun refreshUser(userId: Int, force: Boolean) = LoadResult.Success(Unit)
    override suspend fun refreshSubscriptions(userId: Int, force: Boolean) = LoadResult.Success(Unit)
    override suspend fun refreshUserRegions(userId: Int, force: Boolean) = LoadResult.Success(Unit)
    override suspend fun searchUsers(query: String, cursor: String?) = LoadResult.Success(UserPage(emptyList(), null))
    override suspend fun addUserRegion(userId: Int, regionId: String, photoUri: Uri?) = LoadResult.Success(Unit)
    override suspend fun removeUserRegion(userId: Int, regionId: String) = LoadResult.Success(Unit)
    override suspend fun syncPendingOperations() = LoadResult.Success(Unit)
    override suspend fun clearCache() = Unit
}

private class FakeSettingsRepository : SettingsRepository {
    override val settings: Flow<AppSettings> = flowOf(AppSettings())
    override suspend fun getLastSyncTime(key: String): Long = 0L
    override suspend fun setLastSyncTime(key: String, timestamp: Long) = Unit
    override suspend fun setThemeMode(mode: AppThemeMode) = Unit
    override suspend fun setMapFillColor(colorArgb: Long) = Unit
    override suspend fun setMapCircuitColor(colorArgb: Long) = Unit
    override suspend fun clearAll() = Unit
}

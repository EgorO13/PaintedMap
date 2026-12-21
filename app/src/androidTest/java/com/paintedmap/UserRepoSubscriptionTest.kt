package com.paintedmap

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.paintedmap.core.model.AppSettings
import com.paintedmap.core.model.AppThemeMode
import com.paintedmap.core.model.SettingsRepository
import com.paintedmap.data.local.AppDatabase
import com.paintedmap.data.local.SubscriptionEntity
import com.paintedmap.data.local.SyncStatus
import com.paintedmap.data.local.UserDao
import com.paintedmap.data.local.UserEntity
import com.paintedmap.data.remote.RemoteUserDataSource
import com.paintedmap.data.remote.UserApiService
import com.paintedmap.data.remote.network.TokenProvider
import com.paintedmap.data.remote.network.createHttpClient
import com.paintedmap.data.repository.RegionPhotoRepo
import com.paintedmap.data.repository.UserRepo
import com.paintedmap.domain.model.LoadResult
import com.paintedmap.domain.model.NetworkError
import io.ktor.client.HttpClient
import io.ktor.http.Url
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UserRepoSubscriptionIntegrationTest {

    private lateinit var database: AppDatabase
    private lateinit var dao: UserDao
    private lateinit var server: MockWebServer
    private lateinit var httpClient: HttpClient
    private lateinit var repo: UserRepo

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = database.userDao()

        server = MockWebServer()
        server.start()

        httpClient = createHttpClient(
            baseUrl = Url(server.url("/").toString()),
            tokens = TokenProvider { null }
        )

        val api = UserApiService(httpClient)
        val remote = RemoteUserDataSource(api = api)

        val stubSettings = object : SettingsRepository {
            override val settings: Flow<AppSettings> = flowOf(AppSettings())
            override suspend fun getLastSyncTime(key: String): Long = 0L
            override suspend fun setLastSyncTime(key: String, timestamp: Long) = Unit
            override suspend fun setThemeMode(mode: AppThemeMode) = Unit
            override suspend fun setMapFillColor(colorArgb: Long) = Unit
            override suspend fun setMapCircuitColor(colorArgb: Long) = Unit
            override suspend fun clearAll() = Unit
        }

        repo = UserRepo(
            database = database,
            dao = dao,
            remote = remote,
            settings = stubSettings,
            photoRepo = RegionPhotoRepo(context)
        )
    }

    @After
    fun tearDown() {
        httpClient.close()
        server.shutdown()
        database.close()
    }

    private suspend fun seedUsers() {
        dao.upsertUsers(
            listOf(
                UserEntity(1, "me", "Me", subsCount = 0, authorsCount = 0, regionsCount = 0),
                UserEntity(2, "columbus", "Columbus", subsCount = 0, authorsCount = 0, regionsCount = 0),
                UserEntity(3, "polo", "Polo", subsCount = 0, authorsCount = 0, regionsCount = 0)
            )
        )
    }

    @Test
    fun subscribeOnline() = runTest {
        seedUsers()
        server.enqueue(MockResponse().setResponseCode(204))

        val res = repo.subscribe(1, 2)

        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/users/1/subscriptions/2", req.path)
        assertTrue(res is LoadResult.Success)
        assertTrue(repo.observeIsSubscribed(1, 2).first())
        assertTrue(dao.getPendingSubscriptions().isEmpty())
        assertEquals(1, dao.getUserOnce(1)?.authorsCount)
        assertEquals(1, dao.getUserOnce(2)?.subsCount)
    }

    @Test
    fun unsubscribeOnline() = runTest {
        seedUsers()
        dao.upsertSubscription(SubscriptionEntity(1, 2, SyncStatus.SYNCED))
        dao.updateAuthorsCount(1, 1)
        dao.updateSubsCount(2, 1)
        server.enqueue(MockResponse().setResponseCode(204))

        val res = repo.unsubscribe(1, 2)

        val req = server.takeRequest()
        assertEquals("DELETE", req.method)
        assertEquals("/users/1/subscriptions/2", req.path)
        assertTrue(res is LoadResult.Success)
        assertFalse(repo.observeIsSubscribed(1, 2).first())
        assertEquals(0, dao.getUserOnce(1)?.authorsCount)
        assertEquals(0, dao.getUserOnce(2)?.subsCount)
    }

    @Test
    fun subscribeOffline() = runTest {
        seedUsers()
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))

        val res = repo.subscribe(1, 2)

        assertTrue(res is LoadResult.Success)
        assertTrue(repo.observeIsSubscribed(1, 2).first())
        val pending = dao.getPendingSubscriptions()
        assertEquals(1, pending.size)
        assertEquals(SyncStatus.PENDING_ADD, pending.first().syncStatus)
    }

    @Test
    fun unsubscribeOffline() = runTest {
        seedUsers()
        dao.upsertSubscription(SubscriptionEntity(1, 2, SyncStatus.SYNCED))
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))

        val res = repo.unsubscribe(1, 2)

        assertTrue(res is LoadResult.Success)
        assertFalse(repo.observeIsSubscribed(1, 2).first())
        val pending = dao.getPendingSubscriptions()
        assertEquals(1, pending.size)
        assertEquals(SyncStatus.PENDING_DELETE, pending.first().syncStatus)
    }

    @Test
    fun subscribeError404() = runTest {
        seedUsers()
        server.enqueue(MockResponse().setResponseCode(404))

        val res = repo.subscribe(1, 2)

        assertTrue(res is LoadResult.Failure)
        assertEquals(NetworkError.NotFound, (res as LoadResult.Failure).error)
    }
}
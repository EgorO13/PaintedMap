package com.paintedmap.data.repository

import android.net.Uri
import androidx.room.withTransaction
import com.paintedmap.core.model.SettingsRepository
import com.paintedmap.data.local.AppDatabase
import com.paintedmap.data.local.SubscriptionEntity
import com.paintedmap.data.local.SyncStatus
import com.paintedmap.data.local.UserDao
import com.paintedmap.data.local.VisitedRegionEntity
import com.paintedmap.data.local.toDomain
import com.paintedmap.data.local.toEntity
import com.paintedmap.data.remote.RemoteUserDataSource
import com.paintedmap.data.remote.dto.ApiFailure
import com.paintedmap.data.remote.mapper.InvalidPayloadException
import com.paintedmap.data.remote.mapper.toDomain
import com.paintedmap.domain.model.CachedData
import com.paintedmap.domain.model.LoadResult
import com.paintedmap.domain.model.NetworkError
import com.paintedmap.domain.model.User
import com.paintedmap.domain.model.UserPage
import com.paintedmap.domain.repository.UserRepository
import io.ktor.client.call.NoTransformationFoundException
import io.ktor.serialization.ContentConvertException
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerializationException

class UserRepo @Inject constructor(
    private val database: AppDatabase,
    private val dao: UserDao,
    private val remote: RemoteUserDataSource,
    private val settings: SettingsRepository,
    private val photoRepo: RegionPhotoRepo
) : UserRepository {
    private val cacheTtlMillis: Long = 5 * 60 * 1000L
    private val isOfflineFlow = MutableStateFlow(false)
    private val staleKeysFlow = MutableStateFlow<Set<String>>(emptySet())

    override fun observeUser(userId: Int): Flow<CachedData<User?>> =
        combine(
            dao.observeUser(userId),
            isOfflineFlow,
            staleKeysFlow
        ) { entity, offline, staleKeys ->
            val expired = entity != null &&
                    (System.currentTimeMillis() - entity.lastUpdatedAt > cacheTtlMillis)
            CachedData(
                data = entity?.toDomain(),
                isStale = expired || "user_$userId" in staleKeys,
                isOffline = offline
            )
        }

    override fun observeSubscriptions(userId: Int): Flow<CachedData<List<User>>> =
        combine(
            dao.observeSubscriptions(userId),
            isOfflineFlow,
            staleKeysFlow
        ) { entities, offline, staleKeys ->
            CachedData(
                data = entities.map { it.toDomain() },
                isStale = "subs_$userId" in staleKeys,
                isOffline = offline
            )
        }

    override fun observeIsSubscribed(followerId: Int, followingId: Int): Flow<Boolean> =
        dao.observeIsSubscribed(followerId, followingId)

    override fun observeUserRegions(userId: Int): Flow<CachedData<Set<String>>> =
        combine(
            dao.observeUserRegionIds(userId),
            isOfflineFlow,
            staleKeysFlow
        ) { ids, offline, staleKeys ->
            CachedData(
                data = ids.toSet(),
                isStale = "regions_$userId" in staleKeys,
                isOffline = offline
            )
        }

    override fun observeUserRegionPhotos(userId: Int): Flow<Map<String, String>> =
        dao.observeVisitedRegions(userId).map { list ->
            list.mapNotNull { entity ->
                entity.photoPath?.let { path -> entity.regionId to path }
            }.toMap()
        }

    override suspend fun refreshUser(userId: Int, force: Boolean): LoadResult<Unit> {
        val now = System.currentTimeMillis()
        if (!force) {
            val cached = dao.getUserOnce(userId)
            if (cached != null && now - cached.lastUpdatedAt < cacheTtlMillis) {
                return LoadResult.Success(Unit)
            }
        }
        return safeSync("user_$userId") {
            val dto = remote.getUserById(userId)
            dao.upsertUser(dto.toEntity(now))
        }
    }

    override suspend fun refreshSubscriptions(userId: Int, force: Boolean): LoadResult<Unit> {
        val key = "subs_$userId"
        val now = System.currentTimeMillis()
        if (!force) {
            val lastSync = settings.getLastSyncTime(key)
            if (lastSync > 0L && now - lastSync < cacheTtlMillis) {
                return LoadResult.Success(Unit)
            }
        }
        return safeSync(key) {
            val allAuthors = mutableListOf<com.paintedmap.data.remote.dto.UserDTO>()
            var cursor: String? = null
            do {
                val page = remote.getSubscriptions(userId = userId, cursor = cursor)
                allAuthors.addAll(page.items)
                cursor = page.nextCursor
            } while (cursor != null)

            if (dao.getUserOnce(userId) == null) {
                val ownerDto = remote.getUserById(userId)
                dao.upsertUser(ownerDto.toEntity(now))
            }

            val entities = allAuthors.map { it.toEntity(now) }
            val links = allAuthors.map {
                SubscriptionEntity(
                    followerId = userId,
                    followingId = it.id,
                    syncStatus = SyncStatus.SYNCED
                )
            }
            dao.replaceSubscriptions(followerId = userId, authors = entities, links = links)
            settings.setLastSyncTime(key, now)
        }
    }

    override suspend fun refreshUserRegions(userId: Int, force: Boolean): LoadResult<Unit> {
        val key = "regions_$userId"
        val now = System.currentTimeMillis()
        if (!force) {
            val lastSync = settings.getLastSyncTime(key)
            val isFresh = lastSync > 0L && (now - lastSync) in 0 until cacheTtlMillis
            if (isFresh) {
                return LoadResult.Success(Unit)
            }
        }
        return safeSync(key) {
            if (dao.getUserOnce(userId) == null) {
                val ownerDto = remote.getUserById(userId)
                dao.upsertUser(ownerDto.toEntity(now))
            }
            val existingPhotos = dao.getVisitedRegionsOnce(userId)
                .mapNotNull { entity -> entity.photoPath?.let { entity.regionId to it } }
                .toMap()

            val remoteIds = remote.getUserRegions(userId)
            val regionEntities = remoteIds.map { regionId ->
                VisitedRegionEntity(
                    userId = userId,
                    regionId = regionId,
                    photoPath = existingPhotos[regionId],
                    syncStatus = SyncStatus.SYNCED
                )
            }
            dao.replaceUserRegions(userId = userId, regions = regionEntities)
            settings.setLastSyncTime(key, now)
        }
    }

    override suspend fun searchUsers(query: String, cursor: String?): LoadResult<UserPage> =
        safeCall {
            val page = remote.searchUsers(query, cursor)
            val now = System.currentTimeMillis()
            dao.upsertUsers(page.items.map { it.toEntity(now) })
            page.toDomain()
        }

    override suspend fun subscribe(followerId: Int, followingId: Int): LoadResult<Unit> {
        dao.setSubscriptionOfflineFirst(
            followerId = followerId,
            followingId = followingId,
            subscribe = true,
            status = SyncStatus.PENDING_ADD
        )
        val result = safeCall { remote.subscribe(followerId, followingId) }
        if (result is LoadResult.Success) {
            dao.upsertSubscription(
                SubscriptionEntity(followerId, followingId, SyncStatus.SYNCED)
            )
            isOfflineFlow.value = false
        } else if (result is LoadResult.Failure && result.error == NetworkError.Unavailable) {
            isOfflineFlow.value = true
            return LoadResult.Success(Unit)
        }
        return result
    }

    override suspend fun unsubscribe(followerId: Int, followingId: Int): LoadResult<Unit> {
        dao.setSubscriptionOfflineFirst(
            followerId = followerId,
            followingId = followingId,
            subscribe = false,
            status = SyncStatus.PENDING_DELETE
        )
        val result = safeCall { remote.unsubscribe(followerId, followingId) }
        if (result is LoadResult.Success) {
            dao.deleteSubscription(followerId, followingId)
            isOfflineFlow.value = false
        } else if (result is LoadResult.Failure && result.error == NetworkError.Unavailable) {
            isOfflineFlow.value = true
            return LoadResult.Success(Unit)
        }
        return result
    }

    override suspend fun addUserRegion(
        userId: Int,
        regionId: String,
        photoUri: Uri?
    ): LoadResult<Unit> {
        val savedPhotoPath = photoUri?.let { uri ->
            photoRepo.saveRegionPhoto(userId, regionId, uri)
        }

        database.withTransaction {
            dao.upsertVisitedRegion(
                VisitedRegionEntity(
                    userId = userId,
                    regionId = regionId,
                    photoPath = savedPhotoPath,
                    syncStatus = SyncStatus.PENDING_ADD
                )
            )
            dao.updateRegionsCount(userId, 1)
        }
        val result = safeCall { remote.addUserRegion(userId, regionId) }
        if (result is LoadResult.Success) {
            dao.upsertVisitedRegion(
                VisitedRegionEntity(
                    userId = userId,
                    regionId = regionId,
                    photoPath = savedPhotoPath,
                    syncStatus = SyncStatus.SYNCED
                )
            )
            isOfflineFlow.value = false
        } else if (result is LoadResult.Failure && result.error == NetworkError.Unavailable) {
            isOfflineFlow.value = true
            return LoadResult.Success(Unit)
        }
        return result
    }

    override suspend fun removeUserRegion(userId: Int, regionId: String): LoadResult<Unit> {
        database.withTransaction {
            dao.upsertVisitedRegion(
                VisitedRegionEntity(
                    userId = userId,
                    regionId = regionId,
                    syncStatus = SyncStatus.PENDING_DELETE
                )
            )
            dao.updateRegionsCount(userId, -1)
        }
        val result = safeCall { remote.removeUserRegion(userId, regionId) }
        if (result is LoadResult.Success) {
            dao.deleteVisitedRegion(userId, regionId)
            isOfflineFlow.value = false
        } else if (result is LoadResult.Failure && result.error == NetworkError.Unavailable) {
            isOfflineFlow.value = true
            return LoadResult.Success(Unit)
        }
        return result
    }

    override suspend fun syncPendingOperations(): LoadResult<Unit> {
        val pendingSubs = dao.getPendingSubscriptions()
        for (sub in pendingSubs) {
            val res = when (sub.syncStatus) {
                SyncStatus.PENDING_ADD -> safeCall {
                    remote.subscribe(sub.followerId, sub.followingId)
                }.also {
                    if (it is LoadResult.Success) {
                        dao.upsertSubscription(sub.copy(syncStatus = SyncStatus.SYNCED))
                    }
                }
                SyncStatus.PENDING_DELETE -> safeCall {
                    remote.unsubscribe(sub.followerId, sub.followingId)
                }.also {
                    if (it is LoadResult.Success) {
                        dao.deleteSubscription(sub.followerId, sub.followingId)
                    }
                }
                else -> LoadResult.Success(Unit)
            }
            if (res is LoadResult.Failure) {
                if (res.error == NetworkError.Unavailable) isOfflineFlow.value = true
                return res
            }
        }

        val pendingRegions = dao.getPendingRegions()
        for (region in pendingRegions) {
            val res = when (region.syncStatus) {
                SyncStatus.PENDING_ADD -> safeCall {
                    remote.addUserRegion(region.userId, region.regionId)
                }.also {
                    if (it is LoadResult.Success) {
                        dao.upsertVisitedRegion(region.copy(syncStatus = SyncStatus.SYNCED))
                    }
                }
                SyncStatus.PENDING_DELETE -> safeCall {
                    remote.removeUserRegion(region.userId, region.regionId)
                }.also {
                    if (it is LoadResult.Success) {
                        dao.deleteVisitedRegion(region.userId, region.regionId)
                    }
                }
                else -> LoadResult.Success(Unit)
            }
            if (res is LoadResult.Failure) {
                if (res.error == NetworkError.Unavailable) isOfflineFlow.value = true
                return res
            }
        }

        isOfflineFlow.value = false
        return LoadResult.Success(Unit)
    }

    override suspend fun clearCache() {
        database.clearAllTables()
        staleKeysFlow.value = emptySet()
    }

    private suspend inline fun safeSync(
        key: String,
        crossinline block: suspend () -> Unit
    ): LoadResult<Unit> {
        val result = safeCall(block)
        when (result) {
            is LoadResult.Success -> {
                isOfflineFlow.value = false
                staleKeysFlow.value -= key
            }
            is LoadResult.Failure -> {
                staleKeysFlow.value += key
                if (result.error == NetworkError.Unavailable) {
                    isOfflineFlow.value = true
                }
            }
        }
        return result
    }

    private suspend inline fun <T> safeCall(crossinline block: suspend () -> T): LoadResult<T> {
        return try {
            LoadResult.Success(block())
        } catch (error: Exception) {
            currentCoroutineContext().ensureActive()
            val failure = when (error) {
                is CancellationException -> throw error
                is ApiFailure -> error.error
                is IOException -> NetworkError.Unavailable
                is SerializationException,
                is ContentConvertException,
                is NoTransformationFoundException,
                is InvalidPayloadException -> NetworkError.InvalidData
                else -> throw error
            }
            LoadResult.Failure(failure)
        }
    }
}
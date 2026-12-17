package com.paintedmap.domain.repository

import android.net.Uri
import com.paintedmap.domain.model.CachedData
import com.paintedmap.domain.model.LoadResult
import com.paintedmap.domain.model.User
import com.paintedmap.domain.model.UserPage
import kotlinx.coroutines.flow.Flow

interface UserRepository {
    fun observeUser(userId: Int): Flow<CachedData<User?>>
    fun observeSubscriptions(userId: Int): Flow<CachedData<List<User>>>
    fun observeIsSubscribed(followerId: Int, followingId: Int): Flow<Boolean>
    fun observeUserRegions(userId: Int): Flow<CachedData<Set<String>>>
    fun observeUserRegionPhotos(userId: Int): Flow<Map<String, String>>

    suspend fun refreshUser(userId: Int, force: Boolean = false): LoadResult<Unit>
    suspend fun refreshSubscriptions(userId: Int, force: Boolean = false): LoadResult<Unit>
    suspend fun refreshUserRegions(userId: Int, force: Boolean = false): LoadResult<Unit>

    suspend fun searchUsers(query: String, cursor: String? = null): LoadResult<UserPage>
    suspend fun subscribe(followerId: Int, followingId: Int): LoadResult<Unit>
    suspend fun unsubscribe(followerId: Int, followingId: Int): LoadResult<Unit>
    suspend fun addUserRegion(userId: Int, regionId: String, photoUri: Uri? = null): LoadResult<Unit>
    suspend fun removeUserRegion(userId: Int, regionId: String): LoadResult<Unit>
    suspend fun syncPendingOperations(): LoadResult<Unit>
    suspend fun clearCache()
}
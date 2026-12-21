package com.paintedmap.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface UserDao {
    @Query(
        """
        SELECT * FROM visited_regions 
        WHERE userId = :userId AND syncStatus != 'PENDING_DELETE'
        """
    )
    fun observeVisitedRegions(userId: Int): Flow<List<VisitedRegionEntity>>

    @Query("SELECT * FROM visited_regions WHERE userId = :userId")
    suspend fun getVisitedRegionsOnce(userId: Int): List<VisitedRegionEntity>

    @Query("SELECT * FROM users WHERE id = :userId")
    fun observeUser(userId: Int): Flow<UserEntity?>

    @Query("SELECT * FROM users WHERE id = :userId")
    suspend fun getUserOnce(userId: Int): UserEntity?

    @Transaction
    @Query("SELECT * FROM users WHERE id = :userId")
    fun observeUserWithRegions(userId: Int): Flow<UserWithRegions?>

    @Query(
        """
        SELECT u.* FROM users u
        INNER JOIN subscriptions s ON u.id = s.followingId
        WHERE s.followerId = :followerId AND s.syncStatus != 'PENDING_DELETE'
        """
    )
    fun observeSubscriptions(followerId: Int): Flow<List<UserEntity>>

    @Query(
        """
        SELECT EXISTS(
            SELECT 1 FROM subscriptions 
            WHERE followerId = :followerId 
              AND followingId = :followingId 
              AND syncStatus != 'PENDING_DELETE'
        )
        """
    )
    fun observeIsSubscribed(followerId: Int, followingId: Int): Flow<Boolean>

    @Query(
        """
        SELECT regionId FROM visited_regions 
        WHERE userId = :userId AND syncStatus != 'PENDING_DELETE'
        """
    )
    fun observeUserRegionIds(userId: Int): Flow<List<String>>

    @Upsert
    suspend fun upsertUser(user: UserEntity)

    @Upsert
    suspend fun upsertUsers(users: List<UserEntity>)

    @Upsert
    suspend fun upsertSubscription(subscription: SubscriptionEntity)

    @Upsert
    suspend fun upsertSubscriptions(subscriptions: List<SubscriptionEntity>)

    @Query("DELETE FROM subscriptions WHERE followerId = :followerId AND syncStatus = 'SYNCED'")
    suspend fun deleteSyncedSubscriptions(followerId: Int)

    @Query("DELETE FROM subscriptions WHERE followerId = :followerId AND followingId = :followingId")
    suspend fun deleteSubscription(followerId: Int, followingId: Int)

    @Upsert
    suspend fun upsertVisitedRegion(region: VisitedRegionEntity)

    @Upsert
    suspend fun upsertVisitedRegions(regions: List<VisitedRegionEntity>)

    @Query("DELETE FROM visited_regions WHERE userId = :userId AND syncStatus = 'SYNCED'")
    suspend fun deleteSyncedRegions(userId: Int)

    @Query("DELETE FROM visited_regions WHERE userId = :userId AND regionId = :regionId")
    suspend fun deleteVisitedRegion(userId: Int, regionId: String)

    @Query("UPDATE users SET authorsCount = MAX(0, COALESCE(authorsCount, 0) + :delta) WHERE id = :userId")
    suspend fun updateAuthorsCount(userId: Int, delta: Int)

    @Query("UPDATE users SET subsCount = MAX(0, COALESCE(subsCount, 0) + :delta) WHERE id = :userId")
    suspend fun updateSubsCount(userId: Int, delta: Int)

    @Query("UPDATE users SET regionsCount = MAX(0, COALESCE(regionsCount, 0) + :delta) WHERE id = :userId")
    suspend fun updateRegionsCount(userId: Int, delta: Int)

    @Query("SELECT * FROM subscriptions WHERE syncStatus != 'SYNCED'")
    suspend fun getPendingSubscriptions(): List<SubscriptionEntity>

    @Query("SELECT * FROM visited_regions WHERE syncStatus != 'SYNCED'")
    suspend fun getPendingRegions(): List<VisitedRegionEntity>

    @Query("SELECT regionId FROM visited_regions WHERE userId = :userId")
    suspend fun getUserRegionIdsOnce(userId: Int): List<String>

    @Query("SELECT u.* FROM users u INNER JOIN subscriptions s ON u.id = s.followingId WHERE s.followerId = :followerId AND s.syncStatus != 'PENDING_DELETE'")
    suspend fun getSubscriptionsOnce(followerId: Int): List<UserEntity>

    @Transaction
    suspend fun replaceSubscriptions(
        followerId: Int,
        authors: List<UserEntity>,
        links: List<SubscriptionEntity>
    ) {
        upsertUsers(authors)
        deleteSyncedSubscriptions(followerId)
        upsertSubscriptions(links)
    }

    @Transaction
    suspend fun replaceUserRegions(
        userId: Int,
        regions: List<VisitedRegionEntity>
    ) {
        deleteSyncedRegions(userId)
        upsertVisitedRegions(regions)
    }

    @Transaction
    suspend fun setSubscriptionOfflineFirst(
        followerId: Int,
        followingId: Int,
        subscribe: Boolean,
        status: SyncStatus
    ) {
        val delta = if (subscribe) 1 else -1
        if (subscribe) {
            upsertSubscription(SubscriptionEntity(followerId, followingId, status))
        } else {
            if (status == SyncStatus.SYNCED) {
                deleteSubscription(followerId, followingId)
            } else {
                upsertSubscription(SubscriptionEntity(followerId, followingId, status))
            }
        }
        updateAuthorsCount(followerId, delta)
        updateSubsCount(followingId, delta)
    }
}
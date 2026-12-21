package com.paintedmap.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

enum class SyncStatus {
    SYNCED,
    PENDING_ADD,
    PENDING_DELETE,
    FAILED
}

@Entity(tableName = "users")
data class UserEntity(
    @PrimaryKey val id: Int,
    val nickname: String,
    val name: String,
    val subsCount: Int?,
    val authorsCount: Int?,
    val regionsCount: Int?,
    val lastUpdatedAt: Long = 0L
)

@Entity(
    tableName = "subscriptions",
    primaryKeys = ["followerId", "followingId"],
    foreignKeys = [
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["id"],
            childColumns = ["followerId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["id"],
            childColumns = ["followingId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["followerId"]),
        Index(value = ["followingId"])
    ]
)
data class SubscriptionEntity(
    val followerId: Int,
    val followingId: Int,
    val syncStatus: SyncStatus = SyncStatus.SYNCED
)

@Entity(
    tableName = "visited_regions",
    primaryKeys = ["userId", "regionId"],
    foreignKeys = [
        ForeignKey(
            entity = UserEntity::class,
            parentColumns = ["id"],
            childColumns = ["userId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["userId"])
    ]
)
data class VisitedRegionEntity(
    val userId: Int,
    val regionId: String,
    val photoPath: String? = null,
    val syncStatus: SyncStatus = SyncStatus.SYNCED
)

data class UserWithRegions(
    @Embedded val user: UserEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "userId"
    )
    val regions: List<VisitedRegionEntity>
)
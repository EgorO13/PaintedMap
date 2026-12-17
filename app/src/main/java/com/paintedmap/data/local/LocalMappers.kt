package com.paintedmap.data.local

import com.paintedmap.data.remote.dto.UserDTO
import com.paintedmap.domain.model.User

fun UserDTO.toEntity(now: Long = System.currentTimeMillis()): UserEntity = UserEntity(
    id = id,
    nickname = nickname,
    name = name,
    subsCount = subsCount,
    authorsCount = authorsCount,
    regionsCount = regionsCount,
    lastUpdatedAt = now
)

fun UserEntity.toDomain(): User = User(
    userId = id,
    userNickName = nickname,
    userName = name,
    userSubsCount = subsCount ?: 0,
    userAuthorsCount = authorsCount ?: 0,
    userRegionsCount = regionsCount ?: 0
)
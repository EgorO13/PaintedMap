package com.paintedmap.domain.model

data class CachedData<T>(
    val data: T,
    val isStale: Boolean,
    val isOffline: Boolean
)
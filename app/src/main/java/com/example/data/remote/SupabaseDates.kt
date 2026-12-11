package com.example.data.remote

@OptIn(kotlin.time.ExperimentalTime::class)
internal fun String.serverEpochMs(): Long = kotlin.time.Instant.parse(this).toEpochMilliseconds()

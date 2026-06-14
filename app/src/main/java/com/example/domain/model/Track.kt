package com.example.domain.model

data class Track(
    val id: String,
    val title: String,
    val addedBy: String,
    val durationSeconds: Int,
    val thumbnailUrl: String? = null,
    val isSMB: Boolean = false,
    val sourcePath: String? = null
)

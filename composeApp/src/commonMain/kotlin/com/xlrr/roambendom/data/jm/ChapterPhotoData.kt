package com.xlrr.roambendom.data.jm

import kotlinx.serialization.Serializable

@Serializable
data class ChapterPhotoData(
    val id: Int,
    val images: List<String>,
)

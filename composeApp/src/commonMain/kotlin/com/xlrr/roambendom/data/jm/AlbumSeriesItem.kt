package com.xlrr.roambendom.data.jm

import kotlinx.serialization.Serializable

@Serializable
data class AlbumSeriesItem(
    val id: String, // int
    val name: String,
    val sort: String,
)

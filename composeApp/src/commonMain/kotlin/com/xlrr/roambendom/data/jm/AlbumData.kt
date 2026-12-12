package com.xlrr.roambendom.data.jm

import kotlinx.serialization.Serializable

@Serializable
data class AlbumData(
    val id: Int,
    val name: String,
    val series: List<AlbumSeriesItem>,
)

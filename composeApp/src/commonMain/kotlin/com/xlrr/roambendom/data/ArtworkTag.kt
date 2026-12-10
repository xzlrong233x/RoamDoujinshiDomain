package com.xlrr.roambendom.data

import com.xlrr.roambendom.data.nh.NHGalleryTagType
import com.xlrr.roambendom.data.pixiv.search.Tag

data class ArtworkTag(
    val tag: String,
    val subTag: String? = null,
    val count: Int = 0,
    val type: NHGalleryTagType? = null,
) {
    companion object {
        fun of(pTag: Tag): ArtworkTag {
            return ArtworkTag(
                pTag.name,
                pTag.translatedName
            )
        }
    }
}

package com.xlrr.roambendom.data.pixiv

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class SelfAccountData(
    @SerialName("profile_image_urls")
    val profileImageUrls: ProfileImageUrls = ProfileImageUrls(),
    val id: String = "",
    val name: String = "",
    val account: String = "",
    @SerialName("mail_address")
    val mailAddress: String = "",
    @SerialName("is_premium")
    val isPremium: Boolean = false,
    @SerialName("x_restrict")
    val xRestrict: Int = 0,
    @SerialName("is_mail_authorized")
    val isMailAuthorized: Boolean = false
)

@Serializable
data class ProfileImageUrls(
    @SerialName("px_16x16")
    val px16x16: String = "",
    @SerialName("px_50x50")
    val px50x50: String = "",
    @SerialName("px_170x170")
    val px170x170: String = ""
)
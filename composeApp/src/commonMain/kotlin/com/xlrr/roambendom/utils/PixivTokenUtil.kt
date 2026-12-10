package com.xlrr.roambendom.utils

import com.xlrr.roambendom.config.ConfigUtil
import com.xlrr.roambendom.data.pixiv.SelfAccountData
import com.xlrr.roambendom.network.NetHelper
import com.xlrr.roambendom.network.PIXIVApiHelper
import io.ktor.client.request.*
import io.ktor.http.*
import kotlinx.serialization.json.decodeFromJsonElement
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

object PixivTokenUtil {
    val map: HashMap<String, String> = hashMapOf()
    fun reload() {
        ConfigUtil.pixivToken.value.let {
            if (it.isNotEmpty()) {
                val s = decryptSP(it)
                s.split("|").let { l ->
                    map["a"] = l.getOrNull(0) ?: ""
                    map["b"] = l.getOrNull(1) ?: ""
                    map["c"] = l.getOrNull(2) ?: ""
                }
            }
        }
    }

    private var codeVerifier: String = ""
    private var codeChallenge: String =""
    var accessToken = ""
        private set
    private var passTime: Instant = Clock.System.now()
    private var currentUser: SelfAccountData? = null

    fun genCodeChallenge() : String {
        codeVerifier = CryptUtil.generateCodeVerifier()
        codeChallenge = CryptUtil.generateCodeChallenge(codeVerifier)
        return codeChallenge
    }

    suspend fun awaitCurrentUserOnline(): SelfAccountData? {
        verifyToken(ConfigUtil.getPRToken())
        return currentUser
    }

    suspend fun handleCode(code: String) {
        if (codeVerifier.isEmpty() || codeChallenge.isEmpty()) return
        val r = PIXIVApiHelper.requestTokenWithCode(code, codeVerifier)
        accessToken = r.getAsString("access_token")
        passTime = Clock.System.now() + 3600.seconds
        ConfigUtil.setPRToken(r.getAsString("refresh_token"))
        currentUser = r["user"]?.let { NetHelper.json.decodeFromJsonElement<SelfAccountData>(it) }
        codeVerifier = ""
        codeChallenge = ""
    }

    suspend fun verifyToken(rToken: String) : Boolean {
        if (accessToken == "" || Clock.System.now() >= passTime) {
            val r = PIXIVApiHelper.requestTokenWithToken(rToken)
            val at = r.getAsString("access_token")
            if (at.isEmpty()) {
                return false
            }
            currentUser = r["user"]?.let { NetHelper.json.decodeFromJsonElement<SelfAccountData>(it) }
            accessToken = at
            passTime = Clock.System.now() + r.getAsInt("expires_in").seconds
        }
        return true
    }

    fun HttpRequestBuilder.pixivToken() : Boolean {
        if (accessToken == "" || Clock.System.now() >= passTime) {
            return false
        }
        header("Authorization", "Bearer $accessToken")
        return true
    }

    fun genPixivLoginUrl() : String {
        return URLBuilder(URLProtocol.HTTPS, "app-api.pixiv.net", pathSegments = listOf("web","v1","login"), parameters = Parameters.build {
            append("code_challenge", codeChallenge)
            append("code_challenge_method", "S256")
            append("client", "pixiv-android")
        }).buildString()
    }
}
package com.xlrr.roambendom.network

import com.xlrr.roambendom.data.jm.AlbumData
import com.xlrr.roambendom.data.jm.ChapterPhotoData
import com.xlrr.roambendom.utils.getAsInt
import com.xlrr.roambendom.utils.getAsString
import io.ktor.client.call.*
import io.ktor.client.plugins.cookies.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * 算法实现取自[JMComic-Crawler-Python](https://github.com/hect0x7/JMComic-Crawler-Python)
 */
object JMApiHelper {
    const val APP_TOKEN_SECRET = "185Hcomic3PAPP7R"
    const val API_DOMAIN_SERVER_SECRET = "diosfjckwpqpdfjkvnqQjsik"
    const val APP_DATA_SECRET = "185Hcomic3PAPP7R"
    val API_URL_DOMAIN_SERVER_LIST = listOf(
        "https://rup4a04-c01.tos-ap-southeast-1.bytepluses.com/newsvr-2025.txt",
        "https://rup4a04-c02.tos-cn-hongkong.bytepluses.com/newsvr-2025.txt",
        "https://rup4a04-c03.tos-cn-beijing.bytepluses.com.cn/newsvr-2025.txt",
    )
    private var domains = listOf<String>()
    private val imageHosts = arrayListOf(
        "cdn-msp.jmdanjonproxy.vip", "cdn-msp2.jmdanjonproxy.vip",
        "cdn-msp.jmdanjonproxy.xyz", "cdn-msp12.jmdanjonproxy.xyz",
        "cdn-msp.jmapiproxy3.cc", "cdn-msp2.jmapiproxy3.cc",
        "cdn-msp.jmapiproxy1.cc", "cdn-msp.jmapiproxy2.cc",
    )
    var jmVersion: String = "2.1.14"
        private set
    private fun md5(str: String): String {
        val md = MessageDigest.getInstance("MD5")
        return md.digest(str.toByteArray()).toHexString()
    }
    private fun decodeResp(data: String, ts: Instant?, secret: String = APP_DATA_SECRET): String {
        val dt = Base64.decode(data)
        val ins = Cipher.getInstance("AES/ECB/PKCS5Padding")
        val k = md5("${ts?.epochSeconds ?: ""}$secret").toByteArray()
        ins.init(Cipher.DECRYPT_MODE, SecretKeySpec(k, "AES"))
        return ins.doFinal(dt).decodeToString()

    }
    private suspend fun updateDomains() {
        for (fl in API_URL_DOMAIN_SERVER_LIST) {
            val resp = NetHelper.client.get(fl)
            if (resp.status != HttpStatusCode.OK) continue
            val encrypted = resp.bodyAsBytes().let {
                it.copyOfRange(it.indexOfFirst {b -> b.toInt() > 0 }, it.size)
            }.decodeToString()
            val de = decodeResp(encrypted, null, API_DOMAIN_SERVER_SECRET)
            val res = NetHelper.json.runCatching {
                decodeFromString<JsonObject>(de)
            }
            if (res.isSuccess) {
                domains = res.getOrThrow()["Server"]!!.jsonArray.map { it.jsonPrimitive.content }
                break
            } else continue
        }
        if (domains.isNotEmpty()) return
        throw Exception("get api server fail")
    }
    private fun HttpRequestBuilder.jmHeader(t: Long) {
        header("token", md5("$t$APP_TOKEN_SECRET"))
        header("tokenparam", "$t,$jmVersion")
    }
    private suspend inline fun <reified T> api(
        vararg path: String,
        params: HttpRequestBuilder.() -> Unit = {}
    ) : Result<T> = runCatching {
        if (domains.isEmpty()) {
            updateDomains()
        }
        var url = ""
        for (domain in domains) {
            val t = Clock.System.now()
            url = "https://$domain/${path.joinToString("/")}"
            val resp = NetHelper.client.get(url) {
                jmHeader(t.epochSeconds)
                params()
            }
            if (resp.status != HttpStatusCode.OK) continue
            val rsu = runCatching {
                resp.body<JsonObject>()
            }
            if (rsu.isFailure) continue
            if (rsu.getOrThrow().getAsInt("code") != 200) continue
            val rr = runCatching {
                NetHelper.json.decodeFromString<T>(decodeResp(rsu.getOrThrow().getAsString("data"), t))
            }
            return@runCatching rr.getOrThrow()
        }
        throw Exception("all domains(${domains.size}) can't get $url")
    }
    suspend fun setting() {
        val data = api<JsonObject>("setting").getOrNull()
        val ver = data?.getAsString("jm3_version")
        if (ver != null && ver > jmVersion) {
            jmVersion = ver
        }
        val img = data?.getAsString("img_host")
        if (!img.isNullOrEmpty()) {
            imageHosts.add(0, img.toHttpUrl().host)
        }
    }
    suspend fun ensureCookies() {
        if (!domains.any { NetHelper.client.cookies("https://$it").isNotEmpty() }) {
            setting()
        }
    }

    suspend fun album(id: String): Result<AlbumData> {
        ensureCookies()
        return api<AlbumData>("album") {
            parameter("id", id)
        }
    }

    suspend fun chapter(id: String): Result<ChapterPhotoData> {
        ensureCookies()
        return api<ChapterPhotoData>("chapter") {
            parameter("id", id)
        }
    }

    fun makeImageUrl(chapterId: String,fn:String) = "https://${imageHosts[0]}/media/photos/${chapterId}/${fn}?v=${Clock.System.now().epochSeconds}"

    /** 封面直链，不参与乱序切割 */
    fun albumCoverUrl(id: String) = "https://${imageHosts[0]}/media/albums/$id.jpg"

    suspend fun albumNameAndThumb(id: String): Result<Pair<String, String>> = runCatching {
        val info = album(id).getOrThrow()
        return@runCatching Pair(info.name, albumCoverUrl(id))
    }
}
package com.xlrr.roambendom.network

import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Size
import coil3.toBitmap
import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Document
import com.fleeksoft.ksoup.nodes.Element
import com.fleeksoft.ksoup.nodes.Node
import com.fleeksoft.ksoup.nodes.TextNode
import com.xlrr.roambendom.data.TaggedLabel
import com.xlrr.roambendom.utils.calcSimilarityBetween
import io.ktor.client.*
import io.ktor.client.engine.okhttp.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.plugins.cookies.AcceptAllCookiesStorage
import io.ktor.client.plugins.cookies.HttpCookies
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.security.KeyStore
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

fun HttpRequestBuilder.defaultHeader() {
    header("user-agent","Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/144.0.0.0 Safari/537.36 Edg/144.0.0.0")
}

fun defaultImageRequest(url: String, context: PlatformContext, crossfade: Boolean = false, originalSize: Boolean = true) : ImageRequest {
    return Regex("https://[it]\\d.nhentai.net")
        .replace(url, "").let {
            ImageRequest.Builder(context)
                .diskCacheKey(it)
                .memoryCacheKey(it)
                .data(url)
                .crossfade(crossfade)
                .run {
                    if (originalSize) size(Size.ORIGINAL) else this
                }
                .run {
                    if (url.contains("pximg") || url.contains("pixiv")) {
                        httpHeaders(PIXIVApiHelper.pixivCoilHeader)
                    }
                    else this
                }
                .build()
        }
}

object NetHelper {
    fun getTrustManagers(): Array<out TrustManager?>? {
        val trustManagerFactory = TrustManagerFactory.getInstance(
            TrustManagerFactory.getDefaultAlgorithm())
        trustManagerFactory.init(null as KeyStore?)
        val mgs = trustManagerFactory.trustManagers
        return mgs
    }

    val json = Json {
        encodeDefaults = true
        isLenient = true
        allowSpecialFloatingPointValues = true
        allowStructuredMapKeys = true
        prettyPrint = false
        useArrayPolymorphism = false
        ignoreUnknownKeys = true
    }

    private fun createClient(): HttpClient = HttpClient(OkHttp) {
        install(ContentNegotiation) {
            json(json)
        }
        install(HttpCookies) {
            storage = AcceptAllCookiesStorage()
        }
        engine {
            config {
                val ssls = RBDSocketFactory(SSLSocketFactory.getDefault() as SSLSocketFactory)
                val mgs = getTrustManagers()
                if (mgs?.isNotEmpty() == true && mgs[0] is X509TrustManager) {
                    sslSocketFactory(
                        ssls ,
                        mgs[0] as X509TrustManager
                    )
                }
                dns(RBDDns)
            }
        }
    }

    val client = createClient()

    lateinit var imageClient: OkHttpClient
        private set

    fun createImageClient(context: PlatformContext): OkHttpClient {
        val ssls = RBDSocketFactory(SSLSocketFactory.getDefault() as SSLSocketFactory)
        val mgs = getTrustManagers()
        val cl = OkHttpClient.Builder()
            .dns(RBDDns).apply {
                if (mgs?.isNotEmpty() == true && mgs[0] is X509TrustManager) {
                    sslSocketFactory(
                        ssls ,
                        mgs[0] as X509TrustManager
                    )
                }
                addInterceptor(ImageOkHttpInterceptor(platformContext = context))
            }.build()
        imageClient = cl
        return cl
    }

    suspend fun getWebDocument(url: String, block : HttpRequestBuilder.() -> Unit = {}) : Document? {
        val res = client.get(url, block)
        if (res.status != HttpStatusCode.OK) {
            return null
        }
        return Ksoup.parse(res.bodyAsText(), url)
    }

    /**
     * 返回一个单一嵌套元素下第一个有一个以外子节点的节点
     */
    private fun digElement(e: Element): Node {
        var tmp: Node = e
        while (tmp is Element && tmp.childNodes.size == 1 && tmp.childNodes[0] is Element) {
            tmp = tmp.childNode(0)
        }
        return tmp
    }

    fun handleHTMLString(str: String) : List<TaggedLabel> {
        val res = Ksoup.parseBodyFragment(str).body()
        val arr = ArrayList<TaggedLabel>()
        res.childNodes.forEach {
            var nd = it
            if (it is Element) nd = digElement(it)
            if (nd is TextNode) {
                arr.add(TaggedLabel.PlainText(nd.text()))
            } else if (nd is Element) {
                when (nd.tagName()) {
                    "a" -> {
                        arr.add(TaggedLabel.Link(nd.attr("href"), nd.text()))
                    }
                    "br" -> arr.add(TaggedLabel.LineBreaker)
                }
            }
        }
        return arr
    }

    /**
     * 计算网络图间的相似度
     */
    suspend fun calcSimilarity(targetUrl: String, oriUrl: String, context: PlatformContext): Float {
        val loader = SingletonImageLoader.get(context)
        val target = loader.execute(defaultImageRequest(targetUrl, context)).image ?: return 0f
        val ori = loader.execute(defaultImageRequest(oriUrl, context)).image ?: return 0f
        return calcSimilarityBetween(target, ori)
    }
}

data class UrlWithSize(
    val url: String,
    val w: Int,
    val h: Int,
    val oriUrl: String
) {
    companion object {
        val EMPTY = UrlWithSize("", 0, 0, "")

        fun parse(str: String) : UrlWithSize {
            return Regex("(.+?)\\[w(\\d+)h(\\d+)]\\{(.*?)\\}").find(str)?.let {
                UrlWithSize(
                    it.groups[1]?.value.toString(),
                    it.groups[2]?.value?.toIntOrNull() ?: 0,
                    it.groups[3]?.value?.toIntOrNull() ?: 0,
                    it.groups[4]?.value.toString()
                )
            } ?: EMPTY
        }
    }
}
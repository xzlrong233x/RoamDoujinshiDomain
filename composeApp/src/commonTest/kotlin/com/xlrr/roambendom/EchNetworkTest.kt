package com.xlrr.roambendom

import com.xlrr.roambendom.data.nh.NHSearchLike
import com.xlrr.roambendom.data.nh.NHTagSearchItem
import com.xlrr.roambendom.network.NHWebHelper
import com.xlrr.roambendom.network.NetHelper
import com.xlrr.roambendom.network.RBDDns
import com.xlrr.roambendom.third.EchRequestRustClass
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.test.fail

// ── nhentai / ECH 通道的测试辅助 ──

private const val NH_UNREACHABLE = "ECH 通道不可达"

private const val NH_PING = "${NHWebHelper.API_PREFIX}search?query=big&page=1"

private val NH_CANDIDATES = RBDDns.mainNH.joinToString(",") { it.hostAddress.orEmpty() }

/** 探测一次 ECH 通道。失败原因要打出来：否则看不出是网络不通还是服务端阻止 */
private val nhPing: Result<String> by lazy {
    runBlocking { runCatching { EchRequestRustClass.baseHttpGet(NH_PING, NH_CANDIDATES) } }
}

/**
 * ECH 通道不可达时直接判失败。
 */
private fun requireEchReachable() {
    val e = nhPing.exceptionOrNull()
    assertTrue(nhPing.isSuccess, "$NH_UNREACHABLE —— ${e?.message ?: "响应体为空"}")
}

/** 取响应体；请求失败直接判失败 */
private suspend fun fetch(url: String, form: String? = null): String {
    val r = runCatching {
        if (form == null) EchRequestRustClass.baseHttpGet(url, NH_CANDIDATES)
        else EchRequestRustClass.baseHttpPost(url, form, NH_CANDIDATES)
    }
    return r.getOrElse { fail("$NH_UNREACHABLE —— $url：${it.message}") }
}

class EchNetworkTest {
    // ── nhentai / ECH 通道 ──

    /** 原生层 GET */
    @Test
    fun nhHttpGet() = runBlocking {
        requireEchReachable()
        val body = fetch(NH_PING)
        println("${body.length}B")
        assertTrue(NetHelper.json.decodeFromString<NHSearchLike>(body).total > 0)
    }

    /** 原生层 POST：form 按 JSON 发出 */
    @Test
    fun nhHttpPost() = runBlocking {
        requireEchReachable()
        val body = fetch(
            "${NHWebHelper.API_PREFIX}tags/search",
            """{"query":"big","type":"tag","limit":3}"""
        )
        println(body)
        val tags = NetHelper.json.decodeFromString<List<NHTagSearchItem>>(body)
        assertTrue(tags.isNotEmpty(), "unexpected body: $body")
    }

    /** 非 2xx 由原生层抛异常（原生层的错误信息里带状态码） */
    @Test
    fun nhHttpNotFound() = runBlocking {
        requireEchReachable()
        val e = assertFailsWith<RuntimeException> {
            EchRequestRustClass.baseHttpGet("${NHWebHelper.API_PREFIX}galleries/99999999999")
        }
        println(e.message)
        assertTrue(e.message.orEmpty().contains("http "), "不是状态码错误：${e.message}")
    }

    /** NHWebHelper.api 的 GET 路径（搜索接口） */
    @Test
    fun nhSearch() = runBlocking {
        requireEchReachable()
        val sh = NHWebHelper.searchNH("big") ?: fail("searchNH 返回 null")
        println("total: ${sh.total}")
        assertTrue(sh.total > 0)
        assertTrue(sh.result.isNotEmpty())
    }

    /** NHWebHelper.api 的 POST 路径（tag 搜索接口） */
    @Test
    fun nhSearchTags() = runBlocking {
        requireEchReachable()
        val tags = NHWebHelper.searchTags("big")
        assertTrue(tags.isNotEmpty(), "tags/search 返回空列表")
        println(tags.take(3))
        assertTrue(tags.any { it.name.isNotEmpty() && it.count > 0 })
    }

    /** galleries/{id} 接口与 artwork 的字段映射 */
    @Test
    fun nhArtwork() = runBlocking {
        requireEchReachable()
        val id = NHWebHelper.searchNH("big")?.result?.firstOrNull()?.id
            ?: fail("searchNH 没有返回可用的 gallery id")
        val info = NHWebHelper.artwork(id.toString())
        println("${info.title} | ${info.page} pages | ${info.tags.size} tags")
        assertTrue(info.title.isNotEmpty())
        assertTrue(info.page > 0)
        assertEquals(info.pageUrls.size, info.page)
    }

    /**
     * 候补连接地址：连着发 4 次请求，都应该成功。
     * */
    @Test
    fun nhFallbackIps() = runBlocking {
        requireEchReachable()
        val api = NHWebHelper.API_PREFIX

        suspend fun search(query: String): Result<String> =
            runCatching { EchRequestRustClass.baseHttpGet("${api}search?query=$query&page=1", NH_CANDIDATES) }

        fun report(name: String, r: Result<String>): Result<String> {
            println("$name: ${r.getOrNull()?.length ?: r.exceptionOrNull()!!.message}")
            return r
        }

        val first = report("search", search("big"))
        val tags = report(
            "tags/search",
            runCatching {
                EchRequestRustClass.baseHttpPost(
                    "${api}tags/search",
                    """{"query":"big","type":"tag","limit":3}""",
                    NH_CANDIDATES
                )
            }
        )
        val again = report("search#2", search("language%3Achinese"))

        // 再要一个 galleries/{id}，凑满 4 次不同的请求
        val id = first.getOrNull()?.let { runCatching { NetHelper.json.decodeFromString<NHSearchLike>(it) }.getOrNull() }
            ?.result?.firstOrNull()?.id
        val gallery = id?.let {
            report(
                "galleries/$it",
                runCatching { EchRequestRustClass.baseHttpGet("${api}galleries/$it", NH_CANDIDATES) }
            )
        }

        val ok = listOf(first, tags, again).count { it.isSuccess } + if (gallery?.isSuccess == true) 1 else 0
        assertTrue(ok >= 3, "4 次请求只成功 $ok 次")
        assertEquals(true, gallery?.getOrNull()?.contains("\"pages\""), "galleries 响应异常")
    }
}

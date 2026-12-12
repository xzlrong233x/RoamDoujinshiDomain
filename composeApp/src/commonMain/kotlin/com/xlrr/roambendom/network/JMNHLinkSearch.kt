package com.xlrr.roambendom.network

import coil3.PlatformContext
import com.xlrr.roambendom.data.*
import com.xlrr.roambendom.data.nh.*
import com.xlrr.roambendom.utils.STCharHelper
import com.xlrr.roambendom.utils.calcSimilarityBetween
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.*
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.time.Duration.Companion.milliseconds

object JMNHLinkSearch {
    const val EXTRA_CONTEXT = "platformContext"

    private const val POOL_PAGES = 2
    private const val POOL_MAX = 150
    private const val IMG_MAX = 96
    private const val RESULT_MAX = 25
    private const val CONCURRENCY = 8
    private const val QUERY_MAX = 8
    private const val ZERO_MAX = 3
    private const val T_IMAGE = 0.6f
    private const val T_TITLE = 0.7f
    private const val W_RANK_IMAGE = 0.7f
    private const val W_RANK_TITLE = 0.3f
    private const val SRC_SIDE = 48
    private const val GRID = 32
    private const val W_STRUCT = 0.7f
    private const val W_COLOR = 0.3f

    // 标题里的分隔符
    private val SEP = Regex("[\\s〜～—–\\-|/・!！?？~、。，．「」『』《》…]+")
    private val KANA = Regex("[ぁ-ゟァ-ヿー]")

    /** 按分隔符切段；相邻的纯拉丁词合并回一句，英文标题里的空格不算分隔 */
    private fun segments(core: String): List<String> {
        val out = ArrayList<String>()
        for (t in core.split(SEP)) {
            if (t.length < 2) continue
            val last = out.lastOrNull()
            if (last != null && last.all { it.code < 0x2E80 } && t.all { it.code < 0x2E80 }) {
                out[out.size - 1] = "$last $t"
            } else out.add(t)
        }
        return out
    }

    /** seg 里满足 keep 的连续片段，长度不够的丢掉 */
    private fun runs(seg: String, keep: (Char) -> Boolean): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        for (c in seg) {
            if (keep(c)) sb.append(c)
            else {
                if (sb.length >= 4) out.add(sb.toString())
                sb.clear()
            }
        }
        if (sb.length >= 4) out.add(sb.toString())
        return out
    }

    /**
     * 把标题拆成一批查询，按“越可能原样出现在 n 站标题里、越具体”从高到低排。
     *
     * 带假名的片段是日文原题，n 站日文标题用的是新字体，所以先给新字体写法、原样兜底，
     * 另取假名串和简繁写法相同的子串；纯汉字片段是中文标题，n 站多半是简体，简繁和新字体都试。
     */
    internal fun plan(name: String): List<String> {
        // 括号里多是汉化组、展会、版本一类的注记，原作标题在括号外
        val core = buildString {
            var depth = 0
            for (c in name) {
                when (c) {
                    '(', '[', '【', '（' -> depth++
                    ')', ']', '】', '）' -> if (depth > 0) depth--
                    '"' -> {}
                    else -> if (depth == 0) append(c)
                }
            }
        }.trim().replace(Regex("\\s+"), " ").ifEmpty { name.trim() }
        val scored = ArrayList<Pair<Int, String>>()
        val seen = HashSet<String>()
        fun add(q: String) {
            if (q.length < 2 || !seen.add(q)) return
            val base = when (val len = q.length) {
                in 0..3 -> len                    // 太短，噪声大
                in 4..16 -> len + 6               // 甜区
                else -> max(2, 16 - (len - 16))   // 太长，多半对不上原题
            }
            scored.add((base + if (KANA.containsMatchIn(q)) 2 else 0) to q)
        }
        for (seg in segments(core)) {
            if (KANA.containsMatchIn(seg)) {
                add(STCharHelper.to(seg, STCharHelper.Script.SHINJITAI))
                add(seg)
            } else STCharHelper.variants(seg).forEach { add(it) }
            runs(seg) { STCharHelper.isShared(it) }.forEach { add(it) }
            runs(seg) { KANA.containsMatchIn(it.toString()) }.forEach { add(it) }
        }
        return scored.sortedByDescending { it.first }.map { it.second }.take(QUERY_MAX)
    }

    /**
     * 两张位图的相似度（0~1），入参是 ARGB 像素数组与尺寸。
     *
     * 先各自缩到长边 [SRC_SIDE]，再按对方的宽高比枚举“整体拉伸 + 三种裁切”，
     * 取结构相关与颜色直方图交集的最大值。
     */
    internal fun pixelSimilarity(a: IntArray, aw: Int, ah: Int, b: IntArray, bw: Int, bh: Int): Float {
        if (aw <= 0 || ah <= 0 || bw <= 0 || bh <= 0) return 0f
        val ka = SRC_SIDE.toFloat() / max(aw, ah)
        val atw = max(1, (aw * ka).toInt())
        val ath = max(1, (ah * ka).toInt())
        val kb = SRC_SIDE.toFloat() / max(bw, bh)
        val btw = max(1, (bw * kb).toInt())
        val bth = max(1, (bh * kb).toInt())
        val sa = sample(a, aw, ah, 0, 0, aw, ah, atw, ath)
        val sb = sample(b, bw, bh, 0, 0, bw, bh, btw, bth)
        var best = 0f
        for (va in views(sa, atw, ath, btw.toFloat() / bth)) {
            for (vb in views(sb, btw, bth, atw.toFloat() / ath)) {
                best = max(best, score(va, vb))
            }
        }
        return best
    }

    /** 把 (x0,y0,vw,vh) 这块按面积平均重采样成 tw×th 的 ARGB 数组 */
    private fun sample(px: IntArray, w: Int, h: Int, x0: Int, y0: Int, vw: Int, vh: Int, tw: Int, th: Int): IntArray {
        val out = IntArray(tw * th)
        for (ty in 0 until th) {
            val sy0 = y0 + ty * vh / th
            val sy1 = max(sy0 + 1, y0 + (ty + 1) * vh / th)
            for (tx in 0 until tw) {
                val sx0 = x0 + tx * vw / tw
                val sx1 = max(sx0 + 1, x0 + (tx + 1) * vw / tw)
                var r = 0
                var g = 0
                var bl = 0
                var n = 0
                var y = sy0
                while (y < sy1) {
                    var i = y * w + sx0
                    var x = sx0
                    while (x < sx1) {
                        val c = px[i++]
                        r += (c shr 16) and 0xFF
                        g += (c shr 8) and 0xFF
                        bl += c and 0xFF
                        n++
                        x++
                    }
                    y++
                }
                out[ty * tw + tx] = (0xFF shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (bl / n)
            }
        }
        return out
    }

    private fun views(src: IntArray, w: Int, h: Int, aspect: Float): List<IntArray> {
        val out = ArrayList<IntArray>(4)
        out.add(sample(src, w, h, 0, 0, w, h, GRID, GRID))
        val cur = w.toFloat() / h
        if (abs(cur - aspect) > 0.08f) {
            if (cur > aspect) {
                val vw = (h * aspect).toInt().coerceIn(1, w)
                for (x in intArrayOf(0, (w - vw) / 2, w - vw)) out.add(sample(src, w, h, x, 0, vw, h, GRID, GRID))
            } else {
                val vh = (w / aspect).toInt().coerceIn(1, h)
                for (y in intArrayOf(0, (h - vh) / 2, h - vh)) out.add(sample(src, w, h, 0, y, w, vh, GRID, GRID))
            }
        }
        return out
    }

    private fun score(a: IntArray, b: IntArray): Float {
        val n = GRID * GRID
        val la = FloatArray(n)
        val lb = FloatArray(n)
        val ha = IntArray(64)
        val hb = IntArray(64)
        var sa = 0f
        var sb = 0f
        for (i in 0 until n) {
            val ca = a[i]
            val cb = b[i]
            la[i] = (((ca shr 16) and 0xFF) * 77 + ((ca shr 8) and 0xFF) * 150 + (ca and 0xFF) * 29) / 256f
            lb[i] = (((cb shr 16) and 0xFF) * 77 + ((cb shr 8) and 0xFF) * 150 + (cb and 0xFF) * 29) / 256f
            sa += la[i]
            sb += lb[i]
            ha[(((ca shr 16) and 0xFF) / 64) * 16 + (((ca shr 8) and 0xFF) / 64) * 4 + ((ca and 0xFF) / 64)]++
            hb[(((cb shr 16) and 0xFF) / 64) * 16 + (((cb shr 8) and 0xFF) / 64) * 4 + ((cb and 0xFF) / 64)]++
        }
        val ma = sa / n
        val mb = sb / n
        var num = 0f
        var da = 0f
        var db = 0f
        for (i in 0 until n) {
            val x = la[i] - ma
            val y = lb[i] - mb
            num += x * y
            da += x * x
            db += y * y
        }
        val ncc = if (da > 0f && db > 0f) num / sqrt(da * db) else 0f
        var inter = 0
        for (i in 0 until 64) inter += min(ha[i], hb[i])
        return ncc.coerceIn(0f, 1f) * W_STRUCT + inter.toFloat() / n * W_COLOR
    }

    /**
     * 在 nhentai 上检索与 JM 号对应的作品：把标题切成片段、预测哪种写法最可能原样出现在 n 站标题里，
     * 按可能性从高到低发查询；每批新候选都比一遍封面图，一旦出现强匹配就停手。
     *
     * 攒够 [ZERO_MAX] 个“n 站一个结果都没有”的查询，就认定这个作品不在 n 站，剩下的查询不再发。
     *
     * @param context 给了就走 Coil 的图片管线，不给就拉字节流比对
     */
    suspend fun searchJMLike(jid: String, context: PlatformContext? = null): SearchResult {
        // JM 接口偶尔整片域名都不通，重试几次再放弃
        var albumName: String? = null
        repeat(3) { attempt ->
            if (albumName == null) {
                albumName = JMApiHelper.album(jid).getOrNull()?.name
                if (albumName == null) delay((2000L * (attempt + 1)).milliseconds)
            }
        }
        val name = albumName ?: return SearchResult(0, listOf(), jid, -114514) // TEMP：使用特殊码临时传递状态信息
        val cover = JMApiHelper.albumCoverUrl(jid)
        STCharHelper.load()
        val queries = plan(name)

        // 标题按全名的字符集 Jaccard 算（统一转成简体再比），括号里的汉化组、作者往往是区分版本的关键
        fun chars(s: String): Set<Char> =
            STCharHelper.to(s, STCharHelper.Script.SIMPLIFIED).lowercase().filter { it.isLetterOrDigit() }.toSet()
        fun jaccard(a: Set<Char>, b: Set<Char>): Float {
            if (a.isEmpty() || b.isEmpty()) return 0f
            val inter = a.count { it in b }
            return inter.toFloat() / (a.size + b.size - inter)
        }
        val gName = chars(name)
        fun titleScore(item: NHSearchLikeResultItem): Float =
            maxOf(jaccard(gName, chars(item.englishTitle)), jaccard(gName, chars(item.japaneseTitle ?: "")))

        // 图片偶尔拉不到，重试几次再放弃
        suspend fun bytes(url: String): ByteArray? {
            repeat(3) { attempt ->
                val resp = runCatching { NetHelper.client.get(url) }.getOrNull()
                if (resp != null && resp.status.isSuccess()) return resp.bodyAsBytes()
                delay((1000L * (attempt + 1)).milliseconds)
            }
            return null
        }

        val coverBytes = if (context == null) bytes(cover) else null
        val sem = Semaphore(CONCURRENCY)

        // NH 接口约 10 次/分钟，失败（多为 429）后等一会儿再试
        suspend fun fetch(q: String, page: Int): NHSearchLike? {
            repeat(3) { attempt ->
                val r = NHWebHelper.searchNH(q, page)
                if (r != null) return r
                delay((8000L * (attempt + 1)).milliseconds)
            }
            return null
        }

        val pool = LinkedHashMap<Int, NHSearchLikeResultItem>()
        val scored = ArrayList<Triple<NHSearchLikeResultItem, Float, Float>>()

        /** 把查询结果并进候选池，返回这次查询的命中总数；请求失败返回 -1 */
        suspend fun collect(q: String, pages: Int): Int {
            var total = -1
            for (page in 1..pages) {
                val r = fetch(q, page) ?: break
                if (page == 1) total = r.total
                r.result.forEach { pool.putIfAbsent(it.id, it) }
                // 结果太多说明这个片段太泛，再翻页也捞不到
                if (page >= r.numPages || r.total > POOL_MAX) break
            }
            return total
        }

        val hit = { scored.any { it.third >= T_IMAGE } }

        suspend fun scoreFresh() {
            // 标题分高的先比图，图片配额不够时先保住像的
            val fresh = pool.values
                .filter { item -> scored.none { it.first.id == item.id } }
                .map { it to titleScore(it) }
                .sortedByDescending { it.second }
                .take((IMG_MAX - scored.size).coerceAtLeast(0))
            if (fresh.isEmpty()) return
            scored += coroutineScope {
                fresh.map { (item, ts) ->
                    async {
                        val thumb = NHWebHelper.toS(item).thumb
                        val img = sem.withPermit {
                            runCatching {
                                when {
                                    context != null -> NetHelper.calcSimilarity(cover, thumb, context)
                                    coverBytes == null -> 0f
                                    else -> bytes(thumb)?.let { calcSimilarityBetween(coverBytes, it) } ?: 0f
                                }
                            }.getOrDefault(0f)
                        }
                        Triple(item, ts, img)
                    }
                }.awaitAll()
            }
        }

        var empty = 0
        for (q in queries) {
            if (pool.size >= POOL_MAX || hit() || empty >= ZERO_MAX) break
            if (collect(q, POOL_PAGES) == 0) empty++
            scoreFresh()
        }

        val items = scored
            .filter { (_, ts, img) -> img >= T_IMAGE || ts >= T_TITLE }
            .sortedByDescending { (_, ts, img) -> img * W_RANK_IMAGE + ts * W_RANK_TITLE }
            .take(RESULT_MAX)
            .map { (item, _, _) -> NHWebHelper.toS(item) }
        return SearchResult(items.size, items, jid, -1)
    }
}

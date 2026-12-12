package com.xlrr.roambendom.utils

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import roambendom.composeapp.generated.resources.Res

/**
 * 简繁对照表在 composeResources/files/ts_chars.txt，日文新字体对照表在同目录的 jp_shinjitai.txt。
 *
 * 简体繁体及变体处理工具类
 *
 * [OpenCC](https://github.com/BYVoid/OpenCC)
 */
object STCharHelper {
    private const val TABLE = "files/ts_chars.txt"
    private const val TABLE_JP = "files/jp_shinjitai.txt"

    enum class Script { SIMPLIFIED, TRADITIONAL, NEUTRAL, SHINJITAI }

    private val lock = Mutex()
    private var ready = false
    private var t2s: Map<Char, Char> = emptyMap()
    private var s2t: Map<Char, Char> = emptyMap()
    private var t2j: Map<Char, Char> = emptyMap()
    private var reTrad: Regex? = null
    private var reSimp: Regex? = null

    suspend fun load() {
        if (ready) return
        lock.withLock {
            if (ready) return
            runCatching { Res.readBytes(TABLE).decodeToString() }.getOrNull()?.let { text ->
                val pairs = ArrayList<Pair<Char, Char>>(3072)
                for (line in text.lineSequence()) {
                    if (line.length >= 2 && line[0] != '#') pairs.add(line[0] to line[1])
                }
                val trad = pairs.mapTo(HashSet()) { it.first }
                val simp = pairs.mapTo(HashSet()) { it.second }
                t2s = buildMap { for ((t, s) in pairs) if (t !in simp) putIfAbsent(t, s) }
                s2t = buildMap { for ((t, s) in pairs) if (s !in trad) putIfAbsent(s, t) }
                reTrad = charClass(t2s.keys)
                reSimp = charClass(s2t.keys)
            }
            runCatching { Res.readBytes(TABLE_JP).decodeToString() }.getOrNull()?.let { text ->
                t2j = buildMap {
                    for (line in text.lineSequence()) {
                        if (line.length >= 2 && line[0] != '#') putIfAbsent(line[0], line[1])
                    }
                }
            }
            ready = true
        }
    }

    /**
     * 正则过一遍两边独有的字。
     *
     * 只要有繁体独有的字就算繁体——“大部分繁体、小部分简体”的标题照样按繁体处理；
     * 简体独有的字有一批是两边通用的，反查才冒出来，所以只在没有繁体字时才认为是简体。
     */
    fun detect(s: String): Script {
        val t = reTrad?.findAll(s)?.count() ?: 0
        val p = reSimp?.findAll(s)?.count() ?: 0
        return when {
            t > 0 -> Script.TRADITIONAL
            p > 0 -> Script.SIMPLIFIED
            else -> Script.NEUTRAL
        }
    }

    /** 转成指定写法；本来就是那个写法就不动 */
    fun to(s: String, target: Script): String {
        if (detect(s) == target) return s
        val map = when (target) {
            Script.SIMPLIFIED -> t2s
            Script.TRADITIONAL -> s2t
            Script.SHINJITAI -> t2j
            else -> return s
        }
        val sb = StringBuilder(s.length)
        var changed = false
        for (c in s) {
            val m = map[c]
            if (m != null) {
                sb.append(m)
                changed = true
            } else sb.append(c)
        }
        return if (changed) sb.toString() else s
    }

    /**
     * 检索用的几种写法，按命中的可能性排序。
     *
     * n 站的中文标题以简体居多，所以繁体先给简体；简体先给原样，再补一个反查的繁体。
     */
    fun variants(s: String): List<String> {
        val out = LinkedHashSet<String>()
        when (detect(s)) {
            Script.TRADITIONAL -> {
                out.add(to(s, Script.SIMPLIFIED))
                out.add(s)
                out.add(to(s, Script.SHINJITAI))
            }
            Script.SIMPLIFIED -> {
                out.add(s)
                out.add(to(s, Script.TRADITIONAL))
            }
            else -> out.add(s)
        }
        return out.toList()
    }

    /** 这个字在简繁两边写法是否相同 */
    fun isShared(c: Char): Boolean = c !in t2s && c !in s2t

    private fun charClass(chars: Set<Char>): Regex =
        Regex(chars.joinToString("", "[", "]") { if (it in "\\]^-[") "\\$it" else "$it" })
}

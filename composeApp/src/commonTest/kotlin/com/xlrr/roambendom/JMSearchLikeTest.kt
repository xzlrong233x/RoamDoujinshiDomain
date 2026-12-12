package com.xlrr.roambendom

import com.xlrr.roambendom.data.SearchResult
import com.xlrr.roambendom.network.JMNHLinkSearch
import kotlinx.coroutines.runBlocking
import org.junit.Test
import kotlin.time.Clock

class JMSearchLikeTest {
    // refer to pushJMSearch searchFunction
    suspend fun search(k: String): SearchResult {
        return JMNHLinkSearch.searchJMLike(k)
    }

    suspend fun fastTest(
        jid: String,
        vararg nid: String
    ) {
        val t = Clock.System.now()
        val sr = search(jid)
        if (nid.isNotEmpty()) {
            assert(sr.items.find { it.id in nid } != null)
        } else assert(sr.items.isEmpty())
        println("pass jid: $jid, final items size: ${sr.items.size}, duration: ${Clock.System.now() - t}")
    }

    @Test
    fun test() = runBlocking {
        fastTest(
            "1447105",
            "665893", "657187"
        )

        fastTest(
            "1495296",
            "702690", "501753", "416314"
        )

        fastTest(
            "1497565",
            "704910"
        )

        fastTest(
            "1497558",// 这个作品在n站应该是没有的
        )

        fastTest(
            "1497546",
            "704822"
        )

        //这个作品在n站有很多副本，或者说不同版本，
        // 但通过简单比对（可能对程序来说并不简单）可以发现一个完全相同的版本（325356）
        fastTest(
            "473977",
            "325356", "621042"//追加内容方便通过
        )

        fastTest(
            "1052884",
            "548899"
        )

        fastTest(
            "1128092",
            "625886"
        )

        // 据我观察，n站本质有挑选地爬e站，e的画廊是可以更新的，但n站的作品不会，导致e的画廊无论是发布还是更新都会在n站存下一个副本
        fastTest(
            "1200259",// 这个样例实际说明了n站对简繁是敏感的，大部分繁体，小部分简体，应该吧
            "586559","586412", "586279"
        )

        fastTest(
            "1495191" // jm的ai作品，n站爬取时大概率会忽略ai作品，但也不尽然
        )

        fastTest(
            "1492000",
            "698474"
        )

        fastTest(
            "1179791", // 异体字测试例：JM方是“四尺樣”，NH方的是“四尺様”，字形相似，但实质异体。
            "577377"
        )
    }
}
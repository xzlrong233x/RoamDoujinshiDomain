package com.xlrr.roambendom.utils

import com.xlrr.roambendom.data.CSources
import com.xlrr.roambendom.data.SearchItemData
import com.xlrr.roambendom.data.SearchResult
import com.xlrr.roambendom.model.detail.PIXIVDetailModel
import com.xlrr.roambendom.model.detail.asDetail
import com.xlrr.roambendom.model.search.SearchParameterModel
import com.xlrr.roambendom.nav.Navigator
import com.xlrr.roambendom.nav.Routes
import com.xlrr.roambendom.network.JMNHLinkSearch
import com.xlrr.roambendom.network.PIXIVApiHelper
import coil3.PlatformContext
import com.xlrr.roambendom.data.MessageData
import com.xlrr.roambendom.manager.MessageManager
import roambendom.composeapp.generated.resources.Res
import roambendom.composeapp.generated.resources.author_artworks
import roambendom.composeapp.generated.resources.error_info
import roambendom.composeapp.generated.resources.jm_disallow_guest_work
import roambendom.composeapp.generated.resources.recommend_with_author
import roambendom.composeapp.generated.resources.search_jm_like
import roambendom.composeapp.generated.resources.signal_recommend_label
import kotlin.text.ifEmpty

fun Navigator.pushAuthorSearch(userId: String, userName: String) {
    push(Routes.Root.FixedSearch(
        SearchParameterModel(userId).config {
            searchFunction = { k, p, e ->
                if (p >= 0) {
                    PIXIVApiHelper.userIllusts(k, "", p)
                } else {
                    SearchResult(-1, listOf(), k, p)
                }
            }
        }
    ) { Res.string.author_artworks.orResource(userName.ifEmpty { userId }) })
}

fun Navigator.pushRecommend(detail: PIXIVDetailModel) {
    push(Routes.Root.FixedSearch(
        detail.recommendModel
    ) {
        detail.content?.title?.let {
            Res.string.recommend_with_author.orResource(it)
        } ?: Res.string.signal_recommend_label.orResource()
    })
}

/**
 * 尝试在n站中检索与JM号对应的作品有较高相似度的作品
 *
 * 目前是通过标题、图片比对，但考虑到图片加载有所消耗，会有限调用。
 *
 * TODO：为功能单独创造一个页面，用于显示搜索状态
 */
fun Navigator.pushJMSearch(jid: String) {
    push(Routes.Root.FixedSearch(
        SearchParameterModel(jid).config {
            searchFunction = {k, p, e ->
                if (p == 0) {
                    val rs = JMNHLinkSearch.searchJMLike(k, e[JMNHLinkSearch.EXTRA_CONTEXT] as? PlatformContext)
                    if (rs.page == -114514) {
                        MessageManager.addMessage(MessageData(
                            Res.string.error_info.orResource(rs.page),
                            Res.string.jm_disallow_guest_work.orResource(k)
                        )) //TEMP：权益之计
                    }
                    rs
                }
                else SearchResult(-1, listOf(), k, p)
            }
        }
    ) {Res.string.search_jm_like.orResource(jid)})
}

fun Navigator.pushDetail(id: String, source: CSources) {
    if (id.toIntOrNull() == null) return
    push(Routes.Root.Detail(
        SearchItemData(id, source).asDetail()
    ))
}
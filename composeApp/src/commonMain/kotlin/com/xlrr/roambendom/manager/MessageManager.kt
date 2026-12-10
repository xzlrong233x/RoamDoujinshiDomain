@file:OptIn(kotlin.concurrent.atomics.ExperimentalAtomicApi::class)

package com.xlrr.roambendom.manager

import androidx.compose.runtime.mutableStateListOf
import com.xlrr.roambendom.data.MessageData
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.time.Clock

/**
 * 消息队列中的一条消息。
 *
 * [id] 只用于给 LazyColumn 提供稳定 key 以及精确移除，业务层不可见。
 * [createdAt] 是入队时刻（epoch millis），供 UI 按“墙钟已流逝时间”计算剩余展示时长，
 * 避免条目被 LazyColumn 回收 / 页面重建后重新计时。
 */
class MessageEntry(val id: Long, val data: MessageData, val createdAt: Long)

object MessageManager {
    private const val MAX_MESSAGES = 8

    /** 单调自增 id；addMessage 可能在后台线程（下载完成）与 UI 线程同时被调用，故用原子量。 */
    private val nextId = AtomicLong(0L)

    val entries: List<MessageEntry>
        field = mutableStateListOf<MessageEntry>()

    fun addMessage(message: MessageData) {
        val entry = MessageEntry(
            nextId.incrementAndFetch(),
            message,
            Clock.System.now().toEpochMilliseconds()
        )
        entries.add(0, entry)
        while (entries.size > MAX_MESSAGES) {
            entries.removeAt(entries.lastIndex)
        }
    }

    fun remove(id: Long) {
        entries.removeAll { it.id == id }
    }
}

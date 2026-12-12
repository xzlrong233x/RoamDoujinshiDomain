package com.xlrr.roambendom.utils

import android.graphics.BitmapFactory
import coil3.Image
import coil3.toBitmap
import com.xlrr.roambendom.network.JMNHLinkSearch

private fun android.graphics.Bitmap.argb(): IntArray {
    // Coil 解出来的是 HARDWARE 位图，不支持 getPixels，先拷一份软件位图
    val bmp = if (config == android.graphics.Bitmap.Config.HARDWARE) {
        copy(android.graphics.Bitmap.Config.ARGB_8888, false) ?: this
    } else this
    val out = IntArray(bmp.width * bmp.height)
    bmp.getPixels(out, 0, bmp.width, 0, 0, bmp.width, bmp.height)
    return out
}

actual fun calcSimilarityBetween(target: Image, ori: Image): Float = runCatching {
    val a = target.toBitmap()
    val b = ori.toBitmap()
    JMNHLinkSearch.pixelSimilarity(a.argb(), a.width, a.height, b.argb(), b.width, b.height)
}.getOrDefault(0f)

actual fun calcSimilarityBetween(target: ByteArray, ori: ByteArray): Float = runCatching {
    val a = BitmapFactory.decodeByteArray(target, 0, target.size) ?: return 0f
    val b = BitmapFactory.decodeByteArray(ori, 0, ori.size) ?: return 0f
    JMNHLinkSearch.pixelSimilarity(a.argb(), a.width, a.height, b.argb(), b.width, b.height)
}.getOrDefault(0f)

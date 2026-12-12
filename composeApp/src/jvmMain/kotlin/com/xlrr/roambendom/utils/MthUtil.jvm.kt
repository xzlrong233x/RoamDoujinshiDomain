package com.xlrr.roambendom.utils

import coil3.Image
import coil3.toBitmap
import com.xlrr.roambendom.network.JMNHLinkSearch
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Image as SkiaImage

private fun Bitmap.argb(): IntArray {
    val w = width
    val h = height
    val raw = readPixels(ImageInfo(w, h, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL), w * 4, 0, 0)
        ?: return IntArray(0)
    val out = IntArray(w * h)
    var o = 0
    for (i in out.indices) {
        out[i] = (0xFF shl 24) or ((raw[o].toInt() and 0xFF) shl 16) or
                ((raw[o + 1].toInt() and 0xFF) shl 8) or (raw[o + 2].toInt() and 0xFF)
        o += 4
    }
    return out
}

actual fun calcSimilarityBetween(target: Image, ori: Image): Float = runCatching {
    val a = target.toBitmap()
    val b = ori.toBitmap()
    JMNHLinkSearch.pixelSimilarity(a.argb(), a.width, a.height, b.argb(), b.width, b.height)
}.getOrDefault(0f)

actual fun calcSimilarityBetween(target: ByteArray, ori: ByteArray): Float = runCatching {
    val a = Bitmap.makeFromImage(SkiaImage.makeFromEncoded(target))
    val b = Bitmap.makeFromImage(SkiaImage.makeFromEncoded(ori))
    JMNHLinkSearch.pixelSimilarity(a.argb(), a.width, a.height, b.argb(), b.width, b.height)
}.getOrDefault(0f)

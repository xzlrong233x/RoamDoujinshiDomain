package com.xlrr.roambendom

import android.content.ClipData
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.toClipEntry
import coil3.ComponentRegistry
import coil3.gif.AnimatedImageDecoder
import com.xlrr.roambendom.gif.MultiImagePlayer
import com.xlrr.roambendom.ugoira.UgoiraDecoder

class AndroidPlatform : Platform {
    override val name: String = "Android ${Build.VERSION.SDK_INT}"
}

actual fun getPlatform(): Platform = AndroidPlatform()
actual fun getFormatVersionString(): String = "Android;v$VERSION"
actual fun ComponentRegistry.Builder.addGifLoader() {
    add(AnimatedImageDecoder.Factory())
    add(UgoiraDecoder.Factory())
}

actual fun DrawScope.drawSpecial(img: MultiImagePlayer<*>) {
    img.generalDraw {
        if (it is Bitmap) {
            drawImage(it.asImageBitmap())
        }
    }
}

// i dont want to deal it
actual fun clipEntryOf(oj: Any): ClipEntry? {
    return ClipData.newPlainText("newText", oj.toString()).toClipEntry()
}
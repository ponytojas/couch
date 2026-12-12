package dev.ponytojas.couch.img

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/**
 * Loads [src] at [w] x [h] physical pixels. The load coroutine is cancelled when the caller leaves
 * the composition, so off-screen cards never keep decoding or downloading.
 */
@Composable
fun rememberImage(src: ImageSrc?, w: Int, h: Int, backdrop: Boolean = true): ImageBitmap? {
    var bmp by
        remember(src, w, h) {
            mutableStateOf(src?.let { ImageLoader.peek(it, w, h)?.asImageBitmap() })
        }
    LaunchedEffect(src, w, h) {
        if (bmp == null && src != null) bmp = ImageLoader.load(src, w, h, backdrop)?.asImageBitmap()
    }
    return bmp
}

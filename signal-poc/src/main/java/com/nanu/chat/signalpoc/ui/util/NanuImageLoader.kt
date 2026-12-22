package com.nanu.chat.signalpoc.ui.util

import android.content.Context
import android.os.Build
import coil.ImageLoader
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder

/**
 * One shared Coil loader for the whole app.
 *
 * The stock loader only understands still images, so animated GIFs and the
 * animated WebP files WhatsApp uses for stickers would render as a frozen
 * first frame. Registering the animated decoders here fixes both, and sharing
 * a single instance keeps the memory and disk caches warm between the GIF
 * picker, the sticker picker and the message list.
 */
object NanuImageLoader {

    @Volatile
    private var instance: ImageLoader? = null

    fun get(context: Context): ImageLoader {
        instance?.let { return it }
        return synchronized(this) {
            instance ?: build(context.applicationContext).also { instance = it }
        }
    }

    private fun build(context: Context): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                // ImageDecoder handles animated WebP (stickers) and GIF on 28+;
                // the legacy GifDecoder covers GIFs on older releases.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    add(ImageDecoderDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
            }
            .crossfade(120)
            .build()
}

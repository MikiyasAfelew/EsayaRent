package com.renteasy.app.data.image

import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.util.Base64
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.request.Options
import coil.size.pxOrElse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Legacy compatibility Coil [Fetcher] for existing `data:image/<type>;base64,<data>` URIs
 * already stored in Firestore.
 *
 * New uploads go through Supabase Storage via the Worker and return `https://` URLs.
 * This fetcher runs decoding off the main thread and downsamples based on the target size
 * so existing Base64 images remain readable without freezing the UI.
 */
class Base64Fetcher(
    private val data: String,
    private val options: Options
) : Fetcher {

    override suspend fun fetch(): FetchResult = withContext(Dispatchers.Default) {
        val commaIndex = data.indexOf(',')
        val base64Payload = if (commaIndex >= 0) data.substring(commaIndex + 1) else data

        val bytes = Base64.decode(base64Payload, Base64.DEFAULT)

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)

        val reqWidth = options.size.width.pxOrElse { DEFAULT_MAX_DIMENSION }
        val reqHeight = options.size.height.pxOrElse { DEFAULT_MAX_DIMENSION }
        val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, reqWidth, reqHeight)

        val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOptions)
            ?: error("Failed to decode Base64 image payload")

        DrawableResult(
            drawable = BitmapDrawable(options.context.resources, bitmap),
            isSampled = sampleSize > 1,
            dataSource = DataSource.DISK
        )
    }

    private fun calculateInSampleSize(
        width: Int,
        height: Int,
        reqWidth: Int,
        reqHeight: Int
    ): Int {
        var inSampleSize = 1
        if (width > reqWidth || height > reqHeight) {
            val halfWidth = width / 2
            val halfHeight = height / 2
            while ((halfWidth / inSampleSize) >= reqWidth &&
                (halfHeight / inSampleSize) >= reqHeight
            ) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }

    class Factory : Fetcher.Factory<String> {
        override fun create(data: String, options: Options, imageLoader: ImageLoader): Fetcher? {
            if (!data.startsWith("data:image/")) return null
            return Base64Fetcher(data, options)
        }
    }

    /**
     * Coil's built-in StringMapper converts `String` -> `Uri` before fetchers run,
     * so registering a [Uri] factory is required to catch `data:image/...` URIs.
     */
    class UriFactory : Fetcher.Factory<Uri> {
        override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
            if (!data.scheme.equals("data", ignoreCase = true)) return null
            val raw = data.toString()
            if (!raw.startsWith("data:image/", ignoreCase = true)) return null
            return Base64Fetcher(raw, options)
        }
    }

    private companion object {
        const val DEFAULT_MAX_DIMENSION = 1024
    }
}

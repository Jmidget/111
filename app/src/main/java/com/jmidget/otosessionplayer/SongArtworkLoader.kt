package com.jmidget.otosessionplayer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.core.graphics.drawable.toDrawable
import coil.ImageLoader
import coil.decode.DataSource
import coil.disk.DiskCache
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.memory.MemoryCache
import coil.request.Options
import coil.size.pxOrElse
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap

data class TrackArtRequest(
    val songUri: Uri,
    val fallbackAlbumArtUri: Uri,
    val cacheKey: String = songUri.toString()
)

class EmbeddedTrackArtFetcher(
    private val context: Context,
    private val data: TrackArtRequest,
    private val options: Options
) : Fetcher {

    companion object {
        // Limit concurrent MediaMetadataRetriever file opens to 3 so fast scrolling never stalls I/O
        private val ioSemaphore = Semaphore(3)
        // Remember tracks that have no embedded picture so we never re-open their file again
        private val noEmbeddedArtCache = ConcurrentHashMap<String, Boolean>()
    }

    private fun decodeSampledBitmap(bytes: ByteArray, reqWidth: Int, reqHeight: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var inSampleSize = 1
        if (bounds.outHeight > reqHeight || bounds.outWidth > reqWidth) {
            val halfH = bounds.outHeight / 2
            val halfW = bounds.outWidth / 2
            while ((halfH / inSampleSize) >= reqHeight && (halfW / inSampleSize) >= reqWidth) {
                inSampleSize *= 2
            }
        }
        val decodeOpts = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            inPreferredConfig = Bitmap.Config.RGB_565 // Uses 50% less RAM & uploads 2x faster to GPU
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
    }

    override suspend fun fetch(): FetchResult? {
        val targetW = options.size.width.pxOrElse { 256 }.coerceAtMost(512)
        val targetH = options.size.height.pxOrElse { 256 }.coerceAtMost(512)
        val uriKey = data.songUri.toString()

        // 1. Extract embedded track art only if not already known to be absent
        if (noEmbeddedArtCache[uriKey] != true) {
            val embeddedBytes = ioSemaphore.withPermit {
                try {
                    val mmr = MediaMetadataRetriever()
                    mmr.setDataSource(context, data.songUri)
                    val pic = mmr.embeddedPicture
                    mmr.release()
                    pic
                } catch (_: Throwable) {
                    null
                }
            }

            if (embeddedBytes != null && embeddedBytes.isNotEmpty()) {
                val bmp = decodeSampledBitmap(embeddedBytes, targetW, targetH)
                if (bmp != null) {
                    return DrawableResult(
                        drawable = bmp.toDrawable(context.resources),
                        isSampled = true,
                        dataSource = DataSource.DISK
                    )
                }
            } else {
                noEmbeddedArtCache[uriKey] = true
            }
        }

        // 2. Fallback to MediaStore album art URI with downsampling
        return ioSemaphore.withPermit {
            try {
                context.contentResolver.openInputStream(data.fallbackAlbumArtUri)?.use { stream ->
                    val raw = stream.readBytes()
                    val bmp = decodeSampledBitmap(raw, targetW, targetH)
                    if (bmp != null) {
                        DrawableResult(
                            drawable = bmp.toDrawable(context.resources),
                            isSampled = true,
                            dataSource = DataSource.DISK
                        )
                    } else null
                }
            } catch (_: Throwable) {
                null
            }
        }
    }

    class Factory(private val context: Context) : Fetcher.Factory<TrackArtRequest> {
        override fun create(data: TrackArtRequest, options: Options, imageLoader: ImageLoader): Fetcher {
            return EmbeddedTrackArtFetcher(context, data, options)
        }
    }
}

fun buildOtoImageLoader(context: Context): ImageLoader {
    return ImageLoader.Builder(context)
        .components {
            add(EmbeddedTrackArtFetcher.Factory(context))
        }
        .memoryCache {
            MemoryCache.Builder(context)
                .maxSizePercent(0.25)
                .build()
        }
        .diskCache {
            DiskCache.Builder()
                .directory(context.cacheDir.resolve("image_cache"))
                .maxSizeBytes(64L * 1024 * 1024)
                .build()
        }
        .crossfade(false) // Eliminates crossfade flashing on fast list & mosaic scrolling
        .build()
}

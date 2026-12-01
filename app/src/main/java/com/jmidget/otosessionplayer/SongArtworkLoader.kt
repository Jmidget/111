package com.jmidget.otosessionplayer

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.core.graphics.drawable.toDrawable
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.request.Options

data class TrackArtRequest(
    val songUri: Uri,
    val fallbackAlbumArtUri: Uri
)

class EmbeddedTrackArtFetcher(
    private val context: Context,
    private val data: TrackArtRequest
) : Fetcher {
    override suspend fun fetch(): FetchResult? {
        // 1. Try extracting the exact embedded artwork from this specific audio file
        val embeddedBytes = try {
            val mmr = MediaMetadataRetriever()
            mmr.setDataSource(context, data.songUri)
            val pic = mmr.embeddedPicture
            mmr.release()
            pic
        } catch (_: Throwable) {
            null
        }

        if (embeddedBytes != null && embeddedBytes.isNotEmpty()) {
            val bmp = BitmapFactory.decodeByteArray(embeddedBytes, 0, embeddedBytes.size)
            if (bmp != null) {
                return DrawableResult(
                    drawable = bmp.toDrawable(context.resources),
                    isSampled = false,
                    dataSource = DataSource.DISK
                )
            }
        }

        // 2. Fallback to MediaStore album art URI if the track has no embedded cover
        return try {
            context.contentResolver.openInputStream(data.fallbackAlbumArtUri)?.use { stream ->
                val bmp = BitmapFactory.decodeStream(stream)
                if (bmp != null) {
                    DrawableResult(
                        drawable = bmp.toDrawable(context.resources),
                        isSampled = false,
                        dataSource = DataSource.DISK
                    )
                } else null
            }
        } catch (_: Throwable) {
            null
        }
    }

    class Factory(private val context: Context) : Fetcher.Factory<TrackArtRequest> {
        override fun create(data: TrackArtRequest, options: Options, imageLoader: ImageLoader): Fetcher {
            return EmbeddedTrackArtFetcher(context, data)
        }
    }
}

fun buildOtoImageLoader(context: Context): ImageLoader {
    return ImageLoader.Builder(context)
        .components {
            add(EmbeddedTrackArtFetcher.Factory(context))
        }
        .crossfade(true)
        .build()
}

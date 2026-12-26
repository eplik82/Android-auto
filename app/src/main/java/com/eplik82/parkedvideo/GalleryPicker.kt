package com.eplik82.parkedvideo

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns

/**
 * Videote valimine telefoni galeriist süsteemi valijaga. Kogu galerii luba
 * pole vaja: rakendus saab püsiva lugemisõiguse ainult valitud failidele.
 */
object GalleryPicker {
    private const val MAX_VIDEOS = 50

    /** Android 13+ galeriivalija; [documents] või vanem Android: failivalija. */
    fun intent(documents: Boolean = false): Intent =
        if (!documents && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Intent(MediaStore.ACTION_PICK_IMAGES)
                .setType("video/*")
                .putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, minOf(MAX_VIDEOS, MediaStore.getPickImagesMaxLimit()))
                .putExtra(Intent.EXTRA_LOCAL_ONLY, true)
        } else {
            Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("video/*")
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                .putExtra(Intent.EXTRA_LOCAL_ONLY, true)
        }

    fun uris(result: Intent?): List<Uri> {
        val clip = result?.clipData
        val uris = if (clip != null) (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri } else listOfNotNull(result?.data)
        return uris.distinct().take(MAX_VIDEOS)
    }

    /**
     * Võtab failidele püsiva lugemisõiguse (muidu kaoks see telefoni
     * taaskäivitusel) ja loeb nime, kuupäeva ja pikkuse. Aeglane – mitte pealõimes.
     */
    fun import(context: Context, uris: List<Uri>): List<GalleryVideo> =
        uris.filter { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }.isSuccess
        }.mapIndexed { index, uri -> describe(context, uri, index + 1) }

    /** Loobub õigustest failidele, mida loendis enam pole. */
    fun releaseExcept(context: Context, videos: List<GalleryVideo>) {
        val keep = videos.mapTo(HashSet()) { it.uri }
        context.contentResolver.persistedUriPermissions.filter { it.uri.toString() !in keep }.forEach {
            runCatching {
                context.contentResolver.releasePersistableUriPermission(it.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }

    private fun describe(context: Context, uri: Uri, number: Int): GalleryVideo {
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()
        var date: String? = null
        var duration: Long? = null
        val retriever = MediaMetadataRetriever()
        runCatching {
            retriever.setDataSource(context, uri)
            date = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)
            duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        }
        runCatching { retriever.release() }
        return GalleryVideo(
            uri.toString(),
            GalleryVideos.title(name, context.getString(R.string.gallery_video_number, number)),
            GalleryVideos.detail(date, duration),
        )
    }
}

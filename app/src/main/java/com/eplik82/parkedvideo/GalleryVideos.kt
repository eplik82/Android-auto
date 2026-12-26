package com.eplik82.parkedvideo

import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Telefoni galeriist valitud video: content-URI, nimi ja lisainfo (kuupäev · pikkus). */
data class GalleryVideo(val uri: String, val title: String, val detail: String)

/** Galerii videote loendi salvestuskuju ja kuvatavad tekstid (ilma Androidi klassideta, testitav). */
object GalleryVideos {
    private const val FIELD = '\t'
    private const val RECORD = '\n'
    private val METADATA_DATE = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss.SSSX", Locale.ROOT)
    private val SHOWN_DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", Locale.ROOT)

    fun encode(videos: List<GalleryVideo>): String =
        videos.joinToString(RECORD.toString()) { v -> listOf(v.uri, v.title, v.detail).joinToString(FIELD.toString(), transform = ::clean) }

    fun decode(text: String?): List<GalleryVideo> =
        text.orEmpty().split(RECORD).mapNotNull { line ->
            val parts = line.split(FIELD)
            if (parts.size == 3 && parts[0].isNotEmpty()) GalleryVideo(parts[0], parts[1], parts[2]) else null
        }

    /** Failinimi ilma laiendita. Galeriivalija annab sageli ainult numbri – siis kasutatakse [fallback]-i. */
    fun title(displayName: String?, fallback: String): String {
        val name = displayName?.substringBeforeLast('.')?.trim().orEmpty()
        return if (name.isEmpty() || name.all(Char::isDigit)) fallback else name
    }

    /** „25.12.2026 14:30 · 2:05“; puuduvad osad jäetakse ära. */
    fun detail(metadataDate: String?, durationMillis: Long?, zone: ZoneId = ZoneId.systemDefault()): String =
        listOfNotNull(parseDate(metadataDate, zone)?.format(SHOWN_DATE), durationMillis?.takeIf { it > 0 }?.let(::duration))
            .joinToString(" · ")

    fun duration(millis: Long): String {
        val seconds = millis.coerceAtLeast(0) / 1000
        return if (seconds >= 3600) "%d:%02d:%02d".format(Locale.ROOT, seconds / 3600, seconds / 60 % 60, seconds % 60)
        else "%d:%02d".format(Locale.ROOT, seconds / 60, seconds % 60)
    }

    /** Suurim suurus (laius, kõrgus), mis mahub kasti nii, et kuvasuhe säilib. */
    fun fit(videoWidth: Int, videoHeight: Int, boxWidth: Int, boxHeight: Int): Pair<Int, Int> {
        if (videoWidth <= 0 || videoHeight <= 0) return boxWidth to boxHeight
        return if (videoWidth.toLong() * boxHeight > boxWidth.toLong() * videoHeight) {
            boxWidth to (boxWidth.toLong() * videoHeight / videoWidth).toInt()
        } else {
            (boxHeight.toLong() * videoWidth / videoHeight).toInt() to boxHeight
        }
    }

    /** Kuupäevata failides on metaandmetes sageli 1904 või 1970 – neid ei näidata. */
    private fun parseDate(text: String?, zone: ZoneId): LocalDateTime? =
        runCatching { OffsetDateTime.parse(text.orEmpty(), METADATA_DATE).atZoneSameInstant(zone).toLocalDateTime() }
            .getOrNull()?.takeIf { it.year > 1970 }

    private fun clean(text: String) = text.replace(FIELD, ' ').replace(RECORD, ' ')
}

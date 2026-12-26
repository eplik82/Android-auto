package com.eplik82.parkedvideo

import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class GalleryVideosTest {
    @Test
    fun listSurvivesEncoding() {
        val videos = listOf(
            GalleryVideo("content://media/1", "Jõulud", "25.12.2026 14:30 · 2:05"),
            GalleryVideo("content://media/2", "Video 2", ""),
        )
        assertEquals(videos, GalleryVideos.decode(GalleryVideos.encode(videos)))
    }

    @Test
    fun separatorsInTitleDoNotBreakTheList() {
        val encoded = GalleryVideos.encode(listOf(GalleryVideo("content://a", "a\tb\nc", "")))
        assertEquals(listOf(GalleryVideo("content://a", "a b c", "")), GalleryVideos.decode(encoded))
    }

    @Test
    fun emptyOrBrokenListIsEmpty() {
        assertEquals(emptyList<GalleryVideo>(), GalleryVideos.decode(null))
        assertEquals(emptyList<GalleryVideo>(), GalleryVideos.decode(GalleryVideos.encode(emptyList())))
        assertEquals(emptyList<GalleryVideo>(), GalleryVideos.decode("prügi\nveel"))
    }

    @Test
    fun numericPickerNamesUseFallback() {
        assertEquals("Video 3", GalleryVideos.title("1000012345.mp4", "Video 3"))
        assertEquals("Video 3", GalleryVideos.title(null, "Video 3"))
        assertEquals("20261225_143000", GalleryVideos.title("20261225_143000.mp4", "Video 3"))
    }

    @Test
    fun detailShowsLocalDateAndDuration() {
        val zone = ZoneId.of("Europe/Tallinn")
        assertEquals("25.12.2026 14:30 · 2:05", GalleryVideos.detail("20261225T123000.000Z", 125_000, zone))
        assertEquals("1:01:01", GalleryVideos.detail("19040101T000000.000Z", 3_661_000, zone))
        assertEquals("", GalleryVideos.detail(null, null, zone))
    }

    @Test
    fun videoFitsBoxKeepingAspectRatio() {
        assertEquals(1280 to 720, GalleryVideos.fit(1920, 1080, 1816, 720))
        assertEquals(405 to 720, GalleryVideos.fit(1080, 1920, 1816, 720))
        assertEquals(1000 to 250, GalleryVideos.fit(4000, 1000, 1000, 720))
        assertEquals(1816 to 720, GalleryVideos.fit(0, 0, 1816, 720))
    }
}

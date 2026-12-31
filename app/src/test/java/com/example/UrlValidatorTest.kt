package com.example

import com.example.data.MediaCategory
import com.example.data.UrlValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlValidatorTest {

    @Test
    fun `extracts and normalizes valid https link`() {
        val result = UrlValidator.extractFirstHttpUrl("Check this https://example.com/video/clip.mp4 right now")
        assertEquals("https://example.com/video/clip.mp4", result)
    }

    @Test
    fun `blocks non-http schemes and private hosts`() {
        assertNull(UrlValidator.normalizeUrl("javascript:alert(1)"))
        assertNull(UrlValidator.normalizeUrl("file:///etc/passwd"))
        assertNull(UrlValidator.normalizeUrl("https://localhost/video.mp4"))
        assertNull(UrlValidator.normalizeUrl("https://127.0.0.1/video.mp4"))
        assertNull(UrlValidator.normalizeUrl("https://169.254.169.254/latest/meta-data"))
        assertNull(UrlValidator.normalizeUrl("https://192.168.1.5/test.mp4"))
        assertFalse(UrlValidator.isSafeWebUrl("content://media/external/video/1"))
    }

    @Test
    fun `classifies direct media urls correctly`() {
        assertTrue(UrlValidator.isDirectMediaUrl("https://cdn.example.org/movie.mp4?token=abc"))
        assertTrue(UrlValidator.isDirectMediaUrl("https://cdn.example.org/song.mp3"))
        assertFalse(UrlValidator.isDirectMediaUrl("https://example.org/watch/123"))

        assertEquals(MediaCategory.VIDEO, UrlValidator.categorize("video/mp4", "https://example.org/a.mp4"))
        assertEquals(MediaCategory.AUDIO, UrlValidator.categorize("audio/mpeg", "https://example.org/a.mp3"))
        assertEquals(MediaCategory.IMAGE, UrlValidator.categorize("image/jpeg", "https://example.org/a.jpg"))
    }

    @Test
    fun `sanitizes unsafe filename characters and path separators`() {
        val clean = UrlValidator.sanitizeFileName("../../evil:name*?.mp4", "video/mp4", "https://example.org/video.mp4")
        assertFalse(clean.contains("/"))
        assertFalse(clean.contains(".."))
        assertFalse(clean.contains("*"))
        assertTrue(clean.endsWith(".mp4"))
    }

    @Test
    fun `resolves relative media links against base url`() {
        val resolved = UrlValidator.resolveRelative("https://archive.org/details/sample/", "../download/clip.mp4")
        assertNotNull(resolved)
        assertEquals("https://archive.org/details/download/clip.mp4", resolved)
    }

    @Test
    fun `detects social platforms and direct media urls`() {
        assertEquals(com.example.data.SocialPlatform.YOUTUBE, UrlValidator.detectPlatform("https://www.youtube.com/watch?v=abc"))
        assertEquals(com.example.data.SocialPlatform.YOUTUBE, UrlValidator.detectPlatform("https://youtu.be/abc123"))
        assertEquals(com.example.data.SocialPlatform.YOUTUBE_SHORTS, UrlValidator.detectPlatform("https://youtube.com/shorts/xyz789"))
        assertEquals(com.example.data.SocialPlatform.TIKTOK, UrlValidator.detectPlatform("https://vm.tiktok.com/ZM123/"))
        assertEquals(com.example.data.SocialPlatform.INSTAGRAM, UrlValidator.detectPlatform("https://www.instagram.com/reel/abc/"))
        assertEquals(com.example.data.SocialPlatform.FACEBOOK, UrlValidator.detectPlatform("https://fb.watch/xyz/"))
        assertEquals(com.example.data.SocialPlatform.DIRECT_MEDIA, UrlValidator.detectPlatform("https://cdn.example.com/demo.mp4"))
    }
}

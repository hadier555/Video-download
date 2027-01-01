package com.example

import com.example.data.DownloadRepository
import com.example.data.MediaCategory
import com.example.data.SocialPlatform
import com.example.data.UrlValidator
import com.example.data.detectors.AudioDetector
import com.example.data.detectors.DetectedMediaType
import com.example.data.detectors.DirectMediaDetector
import com.example.data.detectors.ImageDetector
import com.example.data.detectors.MediaDetectionEngine
import com.example.data.detectors.UnsupportedWebsiteDetector
import com.example.data.detectors.VideoDetector
import com.example.data.detectors.YouTubeDetector
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MediaDetectorsTest {

    private fun fakeClient(handler: (okhttp3.Request) -> Response): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor { chain -> handler(chain.request()) }
            .build()

    // Scenario 1: Direct MP4 URL
    @Test
    fun `direct MP4 URL returns downloadable video result`() = runTest {
        val url = "https://cdn.example.org/videos/sample_clip.mp4"
        val client = fakeClient { req ->
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .header("Content-Type", "video/mp4")
                .header("Content-Length", "15728640")
                .header("Accept-Ranges", "bytes")
                .header("Content-Disposition", "attachment; filename=\"Sample Clip.mp4\"")
                .body("".toResponseBody("video/mp4".toMediaType()))
                .build()
        }
        val engine = MediaDetectionEngine(
            client = client,
            directMediaDetector = DirectMediaDetector(client),
            hostSafetyCheck = { true }
        )
        val result = engine.inspect(url).getOrThrow()
        assertTrue(result.isDownloadEligible)
        assertTrue(result.isPlaybackAvailable)
        assertEquals(DetectedMediaType.VIDEO, result.mediaType)
        assertEquals("Sample Clip", result.metadata.title)
        assertEquals(15728640L, result.metadata.contentLengthBytes)
        assertTrue(result.metadata.supportsRangeRequests)
        assertEquals("MP4", result.items.first().formatLabel)
    }

    // Scenario 2: Direct MP3 URL
    @Test
    fun `direct MP3 URL returns downloadable audio result`() = runTest {
        val url = "https://cdn.example.org/audio/track.mp3"
        val client = fakeClient { req ->
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .header("Content-Type", "audio/mpeg")
                .header("Content-Length", "4200000")
                .body("".toResponseBody("audio/mpeg".toMediaType()))
                .build()
        }
        val engine = MediaDetectionEngine(
            client = client,
            directMediaDetector = DirectMediaDetector(client),
            hostSafetyCheck = { true }
        )
        val result = engine.inspect(url).getOrThrow()
        assertTrue(result.isDownloadEligible)
        assertEquals(DetectedMediaType.AUDIO, result.mediaType)
        assertEquals("MP3", result.items.first().formatLabel)
        assertEquals(MediaCategory.AUDIO, result.items.first().category)
    }

    // Scenario 3: Direct image URL
    @Test
    fun `direct image URL returns downloadable image result`() = runTest {
        val url = "https://cdn.example.org/images/poster.webp"
        val client = fakeClient { req ->
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .header("Content-Type", "image/webp")
                .header("Content-Length", "245000")
                .body("".toResponseBody("image/webp".toMediaType()))
                .build()
        }
        val engine = MediaDetectionEngine(
            client = client,
            directMediaDetector = DirectMediaDetector(client),
            hostSafetyCheck = { true }
        )
        val result = engine.inspect(url).getOrThrow()
        assertTrue(result.isDownloadEligible)
        assertEquals(DetectedMediaType.IMAGE, result.mediaType)
        assertEquals("WEBP", result.items.first().formatLabel)
    }

    // Scenario 4: Valid YouTube URL
    @Test
    fun `valid YouTube URLs extract IDs and disallow direct download with official message`() = runTest {
        val watchId = YouTubeDetector.extractVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        val shortId = YouTubeDetector.extractVideoId("https://youtu.be/dQw4w9WgXcQ?t=42")
        val shortsId = YouTubeDetector.extractVideoId("https://www.youtube.com/shorts/abc123DEF45")
        val embedId = YouTubeDetector.extractVideoId("https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ")
        assertEquals("dQw4w9WgXcQ", watchId)
        assertEquals("dQw4w9WgXcQ", shortId)
        assertEquals("abc123DEF45", shortsId)
        assertEquals("dQw4w9WgXcQ", embedId)

        val oEmbedJson = """{"title":"Official Demo","author_name":"Demo Channel","thumbnail_url":"https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg"}"""
        val client = fakeClient { req ->
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .header("Content-Type", "application/json")
                .body(oEmbedJson.toResponseBody("application/json".toMediaType()))
                .build()
        }
        val detector = YouTubeDetector(client = client, apiKeyProvider = { "" })
        val result = detector.detect("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        assertFalse(result.isDownloadEligible)
        assertTrue(result.isPlaybackAvailable)
        assertNull(result.errorInfo)
        assertNotNull(result.youtubeInfo)
        assertEquals("Official Demo", result.youtubeInfo?.title)
        assertEquals("Demo Channel", result.youtubeInfo?.channelName)
        assertEquals(YouTubeDetector.OFFICIAL_MESSAGE, result.explanationMessage)
        assertTrue(result.items.isEmpty())
    }

    // Scenario 5: Invalid YouTube URL
    @Test
    fun `invalid YouTube URL reports error and disables playback and download`() {
        val detector = YouTubeDetector(apiKeyProvider = { "" })
        val result = detector.detect("https://www.youtube.com/watch?v=short")
        assertFalse(result.isDownloadEligible)
        assertFalse(result.isPlaybackAvailable)
        assertNotNull(result.errorInfo)
        assertEquals("INVALID_YOUTUBE_ID", result.errorInfo?.code)
        assertNull(result.youtubeInfo)
    }

    // Scenario 6: Unsupported website
    @Test
    fun `unsupported restricted social website returns no download button`() {
        val detector = UnsupportedWebsiteDetector(client = fakeClient { req ->
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .header("Content-Type", "text/html")
                .body("<html><head><title>Reel Page</title></head></html>".toResponseBody("text/html".toMediaType()))
                .build()
        })
        val result = detector.buildRestrictedPlatformResult(
            "https://www.instagram.com/reel/abc123/",
            SocialPlatform.INSTAGRAM
        )
        assertFalse(result.isDownloadEligible)
        assertTrue(result.items.isEmpty())
        assertEquals("Instagram Reel / Post", result.platformName)
    }

    // Scenario 7: Expired media URL (HTTP 404 / 410)
    @Test
    fun `expired media URL reports explicit HTTP 410 error`() {
        val client = fakeClient { req ->
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(410)
                .message("Gone")
                .body("".toResponseBody(null))
                .build()
        }
        val outcome = DirectMediaDetector(client).inspect("https://cdn.example.org/expired.mp4")
        assertTrue(outcome is DirectMediaDetector.ProbeOutcome.Error)
        val err = (outcome as DirectMediaDetector.ProbeOutcome.Error).result.errorInfo
        assertNotNull(err)
        assertTrue(err!!.isExpiredOrMissing)
        assertEquals("HTTP_410", err.code)
    }

    // Scenario 8: Interrupted network
    @Test
    fun `interrupted network probe surfaces clear network error`() {
        val client = fakeClient { throw IOException("Connection reset by peer") }
        val outcome = DirectMediaDetector(client).inspect("https://cdn.example.org/video.mp4")
        assertTrue(outcome is DirectMediaDetector.ProbeOutcome.Error)
        val err = (outcome as DirectMediaDetector.ProbeOutcome.Error).result.errorInfo
        assertTrue(err!!.isNetworkError)
        assertEquals("NETWORK_ERROR", err.code)
    }

    // Scenario 9 & 10: Large downloadable file + Range/Resume fallback when HEAD is 405
    @Test
    fun `HEAD 405 falls back to Range GET and parses Content-Range total size`() {
        val client = fakeClient { req ->
            if (req.method == "HEAD") {
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(405)
                    .message("Method Not Allowed")
                    .body("".toResponseBody(null))
                    .build()
            } else {
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(206)
                    .message("Partial Content")
                    .header("Content-Type", "video/mp4")
                    .header("Content-Range", "bytes 0-0/524288000")
                    .header("Accept-Ranges", "bytes")
                    .body("x".toResponseBody("video/mp4".toMediaType()))
                    .build()
            }
        }
        val outcome = DirectMediaDetector(client).inspect("https://cdn.example.org/large_movie.mp4")
        assertTrue(outcome is DirectMediaDetector.ProbeOutcome.DirectMedia)
        val res = (outcome as DirectMediaDetector.ProbeOutcome.DirectMedia).result
        assertEquals(524288000L, res.metadata.contentLengthBytes)
        assertTrue(res.metadata.supportsRangeRequests)
    }

    // Scenario 11: Insufficient storage validation
    @Test
    fun `storage check blocks downloads exceeding available space with buffer`() {
        assertFalse(DownloadRepository.hasEnoughStorage(requiredBytes = 500_000_000L, availableBytes = 100_000_000L))
        assertFalse(DownloadRepository.hasEnoughStorage(requiredBytes = 100_000_000L, availableBytes = 105_000_000L))
        assertTrue(DownloadRepository.hasEnoughStorage(requiredBytes = 100_000_000L, availableBytes = 200_000_000L))
    }

    // Bug-fix checks: MIME-first filename extension, RFC 5987 Content-Disposition, speed/ETA, format detectors
    @Test
    fun `fixes wrong extension on script URLs and decodes RFC 5987 Content-Disposition`() {
        val fileName = UrlValidator.sanitizeFileName(
            title = "download.php",
            mimeType = "video/mp4",
            url = "https://example.org/download.php?id=99"
        )
        assertEquals("download.mp4", fileName)

        val decoded = UrlValidator.parseContentDispositionFilename(
            "attachment; filename*=UTF-8''My%20Holiday%20Clip.mp4"
        )
        assertEquals("My Holiday Clip", decoded)

        val (speed, eta) = DownloadRepository.calculateSpeedAndEta(
            previousBytes = 0L,
            previousTimestampMs = 0L,
            currentBytes = 2_000_000L,
            currentTimestampMs = 1_000L,
            totalBytes = 10_000_000L
        )
        assertEquals(2_000_000L, speed)
        assertEquals(4L, eta)

        assertTrue(VideoDetector().matches("video/webm", "https://x.com/a.webm"))
        assertTrue(VideoDetector().matches("video/quicktime", "https://x.com/a.mov"))
        assertTrue(AudioDetector().matches("audio/ogg", "https://x.com/a.ogg"))
        assertTrue(AudioDetector().matches("audio/wav", "https://x.com/a.wav"))
        assertTrue(ImageDetector().matches("image/png", "https://x.com/a.png"))
        assertTrue(ImageDetector().matches("image/gif", "https://x.com/a.gif"))
    }

    @Test
    fun `empty zero-byte response reports EMPTY_RESPONSE error`() {
        val client = fakeClient { req ->
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .header("Content-Type", "video/mp4")
                .header("Content-Length", "0")
                .body("".toResponseBody("video/mp4".toMediaType()))
                .build()
        }
        val outcome = DirectMediaDetector(client).inspect("https://cdn.example.org/empty.mp4")
        assertTrue(outcome is DirectMediaDetector.ProbeOutcome.Error)
        val err = (outcome as DirectMediaDetector.ProbeOutcome.Error).result.errorInfo
        assertEquals("EMPTY_RESPONSE", err?.code)
    }

    @Test
    fun `YouTube Data API v3 response parses title channel duration and views without download eligibility`() {
        val apiJson = """
            {
              "items": [{
                "snippet": {
                  "title": "API v3 Video",
                  "channelTitle": "Official Creator",
                  "thumbnails": {
                    "high": { "url": "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg" }
                  }
                },
                "contentDetails": { "duration": "PT3M33S" },
                "statistics": { "viewCount": "1500000" }
              }]
            }
        """.trimIndent()
        val client = fakeClient { req ->
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .header("Content-Type", "application/json")
                .body(apiJson.toResponseBody("application/json".toMediaType()))
                .build()
        }
        val detector = YouTubeDetector(client = client, apiKeyProvider = { "test-key" })
        val result = detector.detect("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        assertFalse(result.isDownloadEligible)
        assertTrue(result.isPlaybackAvailable)
        assertEquals("API v3 Video", result.youtubeInfo?.title)
        assertEquals("Official Creator", result.youtubeInfo?.channelName)
        assertEquals("3:33", result.youtubeInfo?.durationLabel)
        assertEquals("1.5M views", result.youtubeInfo?.viewCountLabel)
        assertEquals("YouTube Data API v3", result.youtubeInfo?.dataSource)
    }
}

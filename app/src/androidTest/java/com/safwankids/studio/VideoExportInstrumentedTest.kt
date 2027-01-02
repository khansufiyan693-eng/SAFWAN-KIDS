package com.safwankids.studio

import android.content.Intent
import android.media.MediaExtractor
import android.net.Uri
import android.os.SystemClock
import java.io.File
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import android.webkit.WebView
import org.json.JSONObject
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class VideoExportInstrumentedTest {
    @Test
    fun testLongVideoRendersFinalizesAndAppearsInGallery() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = InstrumentationRegistry.getInstrumentation().startActivitySync(intent) as MainActivity
        var savedUri: Uri? = null
        try {
            val field = MainActivity::class.java.getDeclaredField("web")
            field.isAccessible = true
            val web = field.get(activity) as WebView

            val pageDeadline = SystemClock.elapsedRealtime() + 30_000L
            var ready = false
            while (SystemClock.elapsedRealtime() < pageDeadline) {
                val state = evaluate(web, "document.readyState")
                if (state == "\"complete\"") {
                    ready = true
                    break
                }
                Thread.sleep(250)
            }
            assertTrue("WebView did not finish loading the app.", ready)
            assertEquals("Multimodal Gemini bridge is not exposed to the WebView.", "\"function\"",
                evaluate(web, "typeof window.AndroidTTS.generateStoryWithImage"))
            assertEquals("Story-aware video bridge is not exposed to the WebView.", "\"function\"",
                evaluate(web, "typeof window.AndroidTTS.createStoryVideo"))
            assertEquals("Separate audio editor bridge is not exposed to the WebView.", "\"function\"",
                evaluate(web, "typeof window.AndroidTTS.editVideoAudio"))

            // Exercise the browser-side image selection callback and local project persistence.
            val testImage = "data:image/jpeg;base64,AA=="
            evaluate(web, "window.onReferenceImageSelected({dataUrl:'$testImage',name:'ci-image.jpg'}); 'ok'")
            assertTrue("Reference image was not persisted in the WebView project storage.",
                evaluate(web, "localStorage.getItem('sk_reference_image')").contains(testImage))
            evaluate(web, "window.removeReferenceImage(); 'ok'")
            assertEquals("Reference image removal did not clear project storage.", "null",
                evaluate(web, "localStorage.getItem('sk_reference_image')"))

            val story = "A child walks into a sunny garden and waves.\\n\\nA friendly bird flies down and greets the child."
            val storyJson = """{"cast":[{"name":"Milo","role":"child"}],"scenes":[{"visual":"A sunny garden with trees and flowers","characters":["Milo"]},{"visual":"A friendly bird lands beside Milo","characters":["Milo","Bird"]}]}"""
            val voiceJson = """[{"text":"Hello! Welcome to our happy garden story."}]"""
            val js = """
                window.__ciVideoResult = 'RUNNING';
                window.alert = function() {};
                const __appReady = window.onVideoReady;
                const __appError = window.onVideoError;
                window.onVideoReady = function(uri) { if (__appReady) __appReady(uri); window.__ciVideoResult = 'READY|' + uri; };
                window.onVideoError = function(message) { if (__appError) __appError(message); window.__ciVideoResult = 'ERROR|' + message; };
                window.AndroidTTS.createStoryVideo(
                    'SAFWAN CI MP4 test',
                    ${JSONObject.quote(story)},
                    ${JSONObject.quote(voiceJson)},
                    5,
                    '9:16',
                    'CI Test',
                    'en',
                    '480p',
                    ${JSONObject.quote(storyJson)}
                );
            """.trimIndent()
            evaluate(web, js)

            val renderDeadline = SystemClock.elapsedRealtime() + 180_000L
            var outcome = "RUNNING"
            while (SystemClock.elapsedRealtime() < renderDeadline) {
                outcome = evaluate(web, "window.__ciVideoResult || 'RUNNING'").trim('"')
                if (outcome.startsWith("READY|") || outcome.startsWith("ERROR|")) break
                Thread.sleep(1000)
            }
            assertTrue("Video export did not finish within 180 seconds. Last state: $outcome", outcome.startsWith("READY|"))
            val uri = Uri.parse(outcome.removePrefix("READY|"))
            savedUri = uri
            assertTrue("Add-audio action was not shown after the silent MP4 was saved.",
                evaluate(web, "!!document.getElementById('editAudioAction')") == "true")
            assertEquals("content", uri.scheme)
            assertEquals("video/mp4", context.contentResolver.getType(uri))

            val cursor = context.contentResolver.query(uri, arrayOf("_size"), null, null, null)
            assertNotNull("Gallery entry was not queryable.", cursor)
            cursor!!.use {
                assertTrue("Gallery entry is empty.", it.moveToFirst() && it.getLong(0) > 4096L)
            }

            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(context, uri, null)
                var videoTrack = -1
                var durationUs = 0L
                var videoFormat: android.media.MediaFormat? = null
                for (index in 0 until extractor.trackCount) {
                    val format = extractor.getTrackFormat(index)
                    if (format.getString("mime")?.startsWith("video/") == true) {
                        videoTrack = index
                        videoFormat = format
                        durationUs = if (format.containsKey("duration")) format.getLong("duration") else 0L
                        break
                    }
                }
                assertTrue("Saved MP4 has no readable video track.", videoTrack >= 0)
                extractor.selectTrack(videoTrack)
                if (durationUs <= 0L) {
                    var firstSampleUs = -1L
                    var lastSampleUs = -1L
                    while (true) {
                        val sampleTimeUs = extractor.sampleTime
                        if (sampleTimeUs >= 0L) {
                            if (firstSampleUs < 0L) firstSampleUs = sampleTimeUs
                            lastSampleUs = sampleTimeUs
                        }
                        if (!extractor.advance()) break
                    }
                    val frameRate = if (videoFormat?.containsKey("frame-rate") == true) videoFormat.getInteger("frame-rate").coerceAtLeast(1) else 15
                    if (firstSampleUs >= 0L && lastSampleUs >= firstSampleUs) durationUs = lastSampleUs - firstSampleUs + 1_000_000L / frameRate
                }
                assertTrue("Saved MP4 has no valid duration.", durationUs >= 4_000_000L)
                extractor.seekTo(0L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                val sample = ByteBuffer.allocate(1024 * 1024)
                assertTrue("Saved MP4 contains no readable video samples.", extractor.readSampleData(sample, 0) > 0)
            } finally {
                extractor.release()
            }

            val finalMedia = MediaExtractor()
            try {
                finalMedia.setDataSource(context, uri, null)
                var hasVideo = false
                var hasAudio = false
                for (index in 0 until finalMedia.trackCount) {
                    val format = finalMedia.getTrackFormat(index)
                    val mime = format.getString("mime").orEmpty()
                    if (mime.startsWith("video/")) hasVideo = true
                    if (mime.startsWith("audio/")) hasAudio = true
                }
                assertTrue("Final story MP4 lost its video track.", hasVideo)
                assertFalse("Video render must stay silent; add the separately generated soundtrack in the audio editor.", hasAudio)
            } finally {
                finalMedia.release()
            }
        } finally {
            savedUri?.let { context.contentResolver.delete(it, null, null) }
            InstrumentationRegistry.getInstrumentation().runOnMainSync { activity.finish() }
        }
    }


    private fun evaluate(web: WebView, javascript: String): String {
        val value = AtomicReference<String>()
        val latch = CountDownLatch(1)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            web.evaluateJavascript(javascript) {
                value.set(it ?: "null")
                latch.countDown()
            }
        }
        assertTrue("Timed out waiting for WebView JavaScript.", latch.await(10, TimeUnit.SECONDS))
        return value.get()
    }
}

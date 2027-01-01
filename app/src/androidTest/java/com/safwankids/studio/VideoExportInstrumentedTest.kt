package com.safwankids.studio

import android.content.Intent
import android.media.MediaExtractor
import android.net.Uri
import android.os.SystemClock
import android.test.InstrumentationTestCase
import android.webkit.WebView
import org.json.JSONObject
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class VideoExportInstrumentedTest : InstrumentationTestCase() {
    fun testLongVideoRendersFinalizesAndAppearsInGallery() {
        val context = instrumentation.targetContext
        val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = instrumentation.startActivitySync(intent) as MainActivity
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

            val story = "A child walks into a sunny garden and waves.\n\nA friendly bird flies down and greets the child.\n\nThey help a small flower grow and smile together."
            val js = """
                window.__ciVideoResult = 'RUNNING';
                window.onVideoReady = function(uri) { window.__ciVideoResult = 'READY|' + uri; };
                window.onVideoError = function(message) { window.__ciVideoResult = 'ERROR|' + message; };
                window.AndroidTTS.createVideo(
                    'SAFWAN CI MP4 test',
                    ${JSONObject.quote(story)},
                    '',
                    30,
                    '9:16',
                    'Long Video',
                    'ur',
                    '720p'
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
                for (index in 0 until extractor.trackCount) {
                    val format = extractor.getTrackFormat(index)
                    if (format.getString("mime")?.startsWith("video/") == true) {
                        videoTrack = index
                        durationUs = if (format.containsKey("duration")) format.getLong("duration") else 0L
                        break
                    }
                }
                assertTrue("Saved MP4 has no readable video track.", videoTrack >= 0)
                assertTrue("Saved MP4 has no valid duration.", durationUs >= 25_000_000L)
                extractor.selectTrack(videoTrack)
                val sample = ByteBuffer.allocate(1024 * 1024)
                assertTrue("Saved MP4 contains no readable video samples.", extractor.readSampleData(sample, 0) > 0)
            } finally {
                extractor.release()
            }
        } finally {
            savedUri?.let { context.contentResolver.delete(it, null, null) }
            instrumentation.runOnMainSync { activity.finish() }
        }
    }

    private fun evaluate(web: WebView, javascript: String): String {
        val value = AtomicReference<String>()
        val latch = CountDownLatch(1)
        instrumentation.runOnMainSync {
            web.evaluateJavascript(javascript) {
                value.set(it ?: "null")
                latch.countDown()
            }
        }
        assertTrue("Timed out waiting for WebView JavaScript.", latch.await(10, TimeUnit.SECONDS))
        return value.get()
    }
}

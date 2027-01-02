package com.safwankids.studio

import android.content.Intent
import android.media.MediaExtractor
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import java.lang.reflect.InvocationTargetException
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
        val activity = getInstrumentation().startActivitySync(intent) as MainActivity
        var savedUri: Uri? = null
        var editedUri: Uri? = null
        val wav = java.io.File(context.cacheDir, "ci_voice.wav")
        val aac = java.io.File(context.cacheDir, "ci_voice.m4a")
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

            // Exercise the browser-side image selection callback and local project persistence.
            val testImage = "data:image/jpeg;base64,AA=="
            evaluate(web, "window.onReferenceImageSelected({dataUrl:'$testImage',name:'ci-image.jpg'}); 'ok'")
            assertTrue("Reference image was not persisted in the WebView project storage.",
                evaluate(web, "localStorage.getItem('sk_reference_image')").contains(testImage))
            evaluate(web, "window.removeReferenceImage(); 'ok'")
            assertEquals("Reference image removal did not clear project storage.", "null",
                evaluate(web, "localStorage.getItem('sk_reference_image')"))

            val story = "A child walks into a sunny garden and waves.\n\nA friendly bird flies down and greets the child.\n\nThey help a small flower grow and smile together."
            val js = """
                window.__ciVideoResult = 'RUNNING';
                window.onVideoReady = function(uri) { window.__ciVideoResult = 'READY|' + uri; };
                window.onVideoError = function(message) { window.__ciVideoResult = 'ERROR|' + message; };
                window.AndroidTTS.createVideo(
                    'SAFWAN CI MP4 test',
                    ${JSONObject.quote(story)},
                    '',
                    5,
                    '9:16',
                    'CI Test',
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
                assertTrue("Saved MP4 has no valid duration.", durationUs >= 4_000_000L)
                extractor.selectTrack(videoTrack)
                val sample = ByteBuffer.allocate(1024 * 1024)
                assertTrue("Saved MP4 contains no readable video samples.", extractor.readSampleData(sample, 0) > 0)
            } finally {
                extractor.release()
            }

            createTestWav(wav)
            val encode = MainActivity::class.java.getDeclaredMethod("encodeWavToAac", java.io.File::class.java, java.io.File::class.java)
            encode.isAccessible = true
            encode.invoke(activity, wav, aac)
            assertTrue("AAC encoder did not create audio.", aac.exists() && aac.length() > 1024L)

            val mux = MainActivity::class.java.getDeclaredMethod("muxAudioIntoVideo", Uri::class.java, Uri::class.java)
            mux.isAccessible = true
            editedUri = Uri.parse(mux.invoke(activity, uri, Uri.fromFile(aac)) as String)
            assertEquals("video/mp4", context.contentResolver.getType(editedUri!!))
            val combined = MediaExtractor()
            try {
                combined.setDataSource(context, editedUri, null)
                var hasVideo = false
                var hasAudio = false
                var videoDuration = 0L
                var audioDuration = 0L
                for (index in 0 until combined.trackCount) {
                    val format = combined.getTrackFormat(index)
                    val mime = format.getString("mime").orEmpty()
                    if (mime.startsWith("video/")) { hasVideo = true; videoDuration = if (format.containsKey("duration")) format.getLong("duration") else 0L }
                    if (mime.startsWith("audio/")) { hasAudio = true; audioDuration = if (format.containsKey("duration")) format.getLong("duration") else 0L }
                }
                assertTrue("Final MP4 lost its video track during muxing.", hasVideo)
                assertTrue("Final MP4 does not contain the narration audio track.", hasAudio)
                assertTrue("Narration was truncated to the shorter video track.", audioDuration > videoDuration)
            } finally {
                combined.release()
            }
        } finally {
            editedUri?.let { context.contentResolver.delete(it, null, null) }
            savedUri?.let { context.contentResolver.delete(it, null, null) }
            wav.delete()
            aac.delete()
            getInstrumentation().runOnMainSync { activity.finish() }
        }
    }

    @Test
    fun testOnDeviceTtsForUrduHindiAndEnglishOrClearUnsupportedState() {
        val context = getInstrumentation().targetContext
        val activity = getInstrumentation().startActivitySync(
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ) as MainActivity
        val synthesize = MainActivity::class.java.getDeclaredMethod(
            "synthesizeVoiceToWav", String::class.java, String::class.java, java.io.File::class.java
        ).apply { isAccessible = true }
        val encode = MainActivity::class.java.getDeclaredMethod(
            "encodeWavToAac", java.io.File::class.java, java.io.File::class.java
        ).apply { isAccessible = true }
        try {
            for ((language, sample) in listOf(
                "ur" to "السلام علیکم، آج ہم ایک خوبصورت کہانی سنیں گے۔",
                "hi" to "नमस्ते, आज हम एक सुंदर कहानी सुनेंगे।",
                "en" to "Hello, today we will enjoy a lovely story."
            )) {
                val wav = java.io.File(context.cacheDir, "tts_$language.wav")
                val aac = java.io.File(context.cacheDir, "tts_$language.m4a")
                try {
                    try {
                        synthesize.invoke(activity, sample, language, wav)
                        assertTrue("$language TTS returned without a valid WAV file.", wav.exists() && wav.length() > 44L)
                        val header = wav.readBytes()
                        assertEquals("RIFF", String(header, 0, 4, Charsets.US_ASCII))
                        assertEquals("WAVE", String(header, 8, 4, Charsets.US_ASCII))
                        encode.invoke(activity, wav, aac)
                        assertTrue("$language WAV could not be encoded to AAC.", aac.exists() && aac.length() > 512L)
                        Log.i("SAFWAN_TTS_TEST", "$language local TTS generated WAV and AAC successfully.")
                    } catch (e: InvocationTargetException) {
                        val reason = e.cause?.message.orEmpty()
                        assertTrue("$language TTS failed without a useful diagnostic.", reason.isNotBlank())
                        assertFalse("$language TTS left a corrupt partial WAV.", wav.exists())
                        Log.w("SAFWAN_TTS_TEST", "$language voice unavailable on this emulator: $reason")
                    }
                } finally {
                    wav.delete()
                    aac.delete()
                }
            }
        } finally {
            getInstrumentation().runOnMainSync { activity.finish() }
        }
    }

    private fun createTestWav(file: java.io.File) {
        val pcm = ByteArray(24000 * 2 * 10)
        file.outputStream().use { out ->
            fun le16(value: Int) { out.write(value and 255); out.write((value shr 8) and 255) }
            fun le32(value: Int) { out.write(value and 255); out.write((value shr 8) and 255); out.write((value shr 16) and 255); out.write((value shr 24) and 255) }
            out.write("RIFF".toByteArray(Charsets.US_ASCII)); le32(36 + pcm.size)
            out.write("WAVEfmt ".toByteArray(Charsets.US_ASCII)); le32(16)
            le16(1); le16(1); le32(24000); le32(48000); le16(2); le16(16)
            out.write("data".toByteArray(Charsets.US_ASCII)); le32(pcm.size); out.write(pcm)
        }
    }

    private fun evaluate(web: WebView, javascript: String): String {
        val value = AtomicReference<String>()
        val latch = CountDownLatch(1)
        getInstrumentation().runOnMainSync {
            web.evaluateJavascript(javascript) {
                value.set(it ?: "null")
                latch.countDown()
            }
        }
        assertTrue("Timed out waiting for WebView JavaScript.", latch.await(10, TimeUnit.SECONDS))
        return value.get()
    }
}

package com.safwankids.studio

import android.app.Activity
import android.widget.Toast
import android.os.Bundle
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.JavascriptInterface
import android.media.MediaCodecInfo
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import android.view.ViewGroup
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import org.json.JSONObject
import java.io.BufferedReader
import android.media.MediaRecorder
import android.media.MediaExtractor
import android.media.MediaCodec
import android.media.MediaMuxer
import android.media.MediaPlayer
import android.media.MediaFormat
import java.nio.ByteBuffer
import android.graphics.BitmapFactory
import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import android.util.Base64
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.text.StaticLayout
import android.text.TextPaint
import android.text.Layout
import android.text.TextDirectionHeuristics
import android.os.Environment
import android.provider.MediaStore
import android.content.ContentValues
import android.media.MediaScannerConnection
import java.io.File
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.min

class MainActivity : Activity() {
    private data class VideoSceneVisual(val description: String, val characters: List<String>)
    private lateinit var web: WebView
    private val videoBusy = AtomicBoolean(false)
    private var pendingBackupJson: String? = null
    private val settings by lazy { getSharedPreferences("safwan_settings", MODE_PRIVATE) }
    private val requestExportBackup = 7101
    private val requestImportBackup = 7102
    private val requestEditAudio = 7103
    private val requestReferenceImage = 7104
    private var pendingVideoForAudio: Uri? = null
    private var speechPlayer: MediaPlayer? = null

    private fun jsCallback(name: String, payload: String) {
        runOnUiThread {
            if (::web.isInitialized) web.evaluateJavascript("window.$name && window.$name($payload)", null)
        }
    }

    private fun requestGemini(prompt: String, imageDataUrl: String? = null) {
        val key = settings.getString("gemini_api_key", null)
        if (key.isNullOrBlank()) {
            jsCallback("onGeminiError", JSONObject.quote("پہلے چینل/سیٹنگز میں Gemini API key محفوظ کریں۔"))
            return
        }
        thread(name = "SafwanGemini") {
            var connection: HttpURLConnection? = null
            try {
                val url = URL("https://generativelanguage.googleapis.com/v1beta/interactions")
                connection = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 20000
                    readTimeout = 180000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("x-goog-api-key", key)
                }
                val inputValue: Any = if (!imageDataUrl.isNullOrBlank() && imageDataUrl.contains(",")) {
                    val encodedImage = imageDataUrl.substringAfter(",", "")
                    if (encodedImage.isBlank() || encodedImage.length > 1_000_000) {
                        throw IllegalArgumentException("تصویر بہت بڑی ہے؛ چھوٹی تصویر منتخب کریں۔")
                    }
                    org.json.JSONArray()
                        .put(JSONObject().put("type", "image").put("mime_type", "image/jpeg").put("data", encodedImage))
                        .put(JSONObject().put("type", "text").put("text", prompt))
                } else prompt
                val body = JSONObject()
                    .put("model", "gemini-3.5-flash-lite")
                    .put("input", inputValue)
                    .put("store", false)
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val raw = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                if (code !in 200..299) {
                    val message = try { JSONObject(raw).optJSONObject("error")?.optString("message") } catch (_: Exception) { null }
                    throw IllegalStateException(message?.takeIf { it.isNotBlank() } ?: "Gemini request failed (HTTP $code).")
                }
                val response = JSONObject(raw)
                var outputText = response.optString("output_text", "")
                val steps = response.optJSONArray("steps")
                if (outputText.isBlank() && steps != null) {
                    val collected = StringBuilder()
                    for (i in 0 until steps.length()) {
                        val step = steps.optJSONObject(i) ?: continue
                        if (step.optString("type") != "model_output") continue
                        val content = step.optJSONArray("content") ?: continue
                        for (j in 0 until content.length()) {
                            val item = content.optJSONObject(j) ?: continue
                            if (item.optString("type") == "text") collected.append(item.optString("text"))
                        }
                    }
                    outputText = collected.toString()
                }
                if (outputText.isBlank()) throw IllegalStateException("AI نے خالی جواب دیا۔ دوبارہ کوشش کریں۔")
                jsCallback("onGeminiStory", JSONObject.quote(outputText))
            } catch (e: Exception) {
                jsCallback("onGeminiError", JSONObject.quote(e.message ?: "AI story generation failed."))
            } finally { connection?.disconnect() }
        }
    }

    @Synchronized
    private fun publisherClientToken(base: String, pairingSecret: String): String {
        val saved = settings.getString("publisher_client_token", "").orEmpty()
        if (saved.isNotBlank()) return saved
        var clientId = settings.getString("publisher_client_id", "").orEmpty()
        if (clientId.isBlank()) {
            clientId = java.util.UUID.randomUUID().toString()
            settings.edit().putString("publisher_client_id", clientId).apply()
        }
        val connection = (URL(base + "/api/pair").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20000
            readTimeout = 30000
            doOutput = true
            setRequestProperty("Authorization", "Bearer " + pairingSecret)
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            connection.outputStream.use {
                it.write(JSONObject().put("client_id", clientId).toString().toByteArray(Charsets.UTF_8))
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val raw = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val result = try { JSONObject(raw) } catch (_: Exception) { JSONObject().put("error", raw.ifBlank { "HTTP $code" }) }
            if (code !in 200..299) throw IllegalStateException(result.optString("error", "Publisher pairing failed (HTTP $code)"))
            val token = result.optString("client_token")
            if (token.isBlank()) throw IllegalStateException("Publisher نے محفوظ device token واپس نہیں کیا۔")
            settings.edit().putString("publisher_client_token", token).apply()
            return token
        } finally { connection.disconnect() }
    }

    private fun publisherRequest(path: String, method: String, body: JSONObject? = null): JSONObject {
        val base = settings.getString("publisher_url", "").orEmpty().trim().trimEnd('/')
        val secret = settings.getString("publisher_secret", "").orEmpty()
        if (base.isBlank() || secret.isBlank()) throw IllegalStateException("پہلے Publisher Worker URL اور Pairing Secret محفوظ کریں۔")
        val clientToken = publisherClientToken(base, secret)
        val conn = (URL(base + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 20000
            readTimeout = 180000
            setRequestProperty("Authorization", "Bearer " + clientToken)
            if (body != null) { doOutput = true; setRequestProperty("Content-Type", "application/json; charset=utf-8") }
        }
        try {
            if (body != null) conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val raw = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val result = try { JSONObject(raw) } catch (_: Exception) { JSONObject().put("error", raw.ifBlank { "HTTP $code" }) }
            if (code !in 200..299) throw IllegalStateException(result.optString("error", "Publisher HTTP $code"))
            return result
        } finally { conn.disconnect() }
    }

    private fun publishVideoFile(uriText: String, platform: String, title: String, description: String) {
        thread(name = "SafwanPublisher") {
            var conn: HttpURLConnection? = null
            try {
                val base = settings.getString("publisher_url", "").orEmpty().trim().trimEnd('/')
                val secret = settings.getString("publisher_secret", "").orEmpty()
                if (base.isBlank() || secret.isBlank()) throw IllegalStateException("پہلے Publisher کی سیٹنگز محفوظ کریں۔")
                val clientToken = publisherClientToken(base, secret)
                val uri = Uri.parse(uriText)
                val fileInfo: Pair<Long, java.io.InputStream> = when (uri.scheme) {
                    "content" -> {
                        val length = contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
                        val stream = contentResolver.openInputStream(uri) ?: throw IllegalStateException("ویڈیو فائل نہیں کھل سکی۔")
                        Pair(length, stream)
                    }
                    "file" -> {
                        val file = File(uri.path ?: throw IllegalStateException("ویڈیو فائل کا راستہ نہیں ملا۔"))
                        Pair(file.length(), FileInputStream(file))
                    }
                    null -> {
                        val file = File(uriText)
                        Pair(file.length(), FileInputStream(file))
                    }
                    else -> throw IllegalStateException("ویڈیو فائل کا فارمیٹ سپورٹ نہیں ہوتا۔")
                }
                val size = fileInfo.first
                val input = fileInfo.second
                if (size <= 0L || size > 50L * 1024L * 1024L) {
                    input.close()
                    throw IllegalStateException("MP4 فائل خالی ہے یا 50 MB سے بڑی ہے۔")
                }
                val endpoint = base + "/api/publish?platform=" + platform +
                    "&title=" + Uri.encode(title.ifBlank { "SAFWAN KIDS" }.take(100)) +
                    "&description=" + Uri.encode(description.take(5000))
                conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 30000
                    readTimeout = 600000
                    doOutput = true
                    setFixedLengthStreamingMode(size)
                    setRequestProperty("Authorization", "Bearer " + clientToken)
                    setRequestProperty("Content-Type", "video/mp4")
                    setRequestProperty("X-Video-Size", size.toString())
                }
                conn.outputStream.use { out ->
                    input.use { src -> val buffer = ByteArray(64 * 1024); while (true) { val n = src.read(buffer); if (n < 0) break; out.write(buffer, 0, n) } }
                }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val raw = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                val result = try { JSONObject(raw) } catch (_: Exception) { JSONObject().put("error", raw.ifBlank { "HTTP $code" }) }
                if (code !in 200..299 || !result.optBoolean("ok", false)) throw IllegalStateException(result.optString("error", "Upload failed (HTTP $code)"))
                jsCallback("onPublisherResult", result.toString())
            } catch (e: Exception) { jsCallback("onPublisherError", JSONObject.quote(e.message ?: "Upload failed")) }
            finally { conn?.disconnect() }
        }
    }

    private val voiceBridge = object {
        @JavascriptInterface
        fun loadPublisherSettings() {
            val data = JSONObject()
                .put("url", settings.getString("publisher_url", ""))
                .put("lastVideoUri", settings.getString("last_video_uri", ""))
                .put("configured", !settings.getString("publisher_secret", "").isNullOrBlank())
            jsCallback("onPublisherSettingsLoaded", data.toString())
        }
        @JavascriptInterface
        fun savePublisherSettings(baseUrl: String, pairingSecret: String) {
            val clean = baseUrl.trim().trimEnd('/')
            if (!clean.startsWith("https://") || pairingSecret.isBlank()) {
                jsCallback("onPublisherError", JSONObject.quote("Worker کا HTTPS URL اور Pairing Secret درج کریں۔"))
                return
            }
            settings.edit().putString("publisher_url", clean).putString("publisher_secret", pairingSecret.trim()).remove("publisher_client_token").apply()
            jsCallback("onPublisherConfigured", "true")
        }
        @JavascriptInterface
        fun publisherConnect(platform: String) {
            thread(name = "SafwanPublisherOAuth") {
                try {
                    val result = publisherRequest("/oauth/start", "POST", JSONObject().put("platform", platform))
                    val link = result.optString("url")
                    if (!link.startsWith("https://")) throw IllegalStateException("OAuth link موصول نہیں ہوا۔")
                    runOnUiThread { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) }
                    jsCallback("onPublisherConnectStarted", JSONObject.quote(platform))
                } catch (e: Exception) { jsCallback("onPublisherError", JSONObject.quote(e.message ?: "Connect failed")) }
            }
        }
        @JavascriptInterface
        fun publisherRefresh() {
            thread(name = "SafwanPublisherStatus") {
                try {
                    jsCallback("onPublisherStatus", publisherRequest("/api/status", "GET").toString())
                    jsCallback("onPublisherHistory", publisherRequest("/api/history", "GET").toString())
                } catch (e: Exception) { jsCallback("onPublisherError", JSONObject.quote(e.message ?: "Status failed")) }
            }
        }
        @JavascriptInterface
        fun publishVideo(uri: String, platform: String, title: String, description: String) {
            if (platform !in listOf("youtube", "facebook", "instagram")) {
                jsCallback("onPublisherError", JSONObject.quote("غلط پلیٹ فارم منتخب ہوا۔"))
                return
            }
            publishVideoFile(uri, platform, title, description)
        }
        @JavascriptInterface
        fun saveGeminiKey(key: String) { settings.edit().putString("gemini_api_key", key.trim()).apply() }
        @JavascriptInterface
        fun hasGeminiKey(): Boolean = !settings.getString("gemini_api_key", null).isNullOrBlank()
        @JavascriptInterface
        fun generateStory(prompt: String) { requestGemini(prompt) }
        @JavascriptInterface
        fun generateStoryWithImage(prompt: String, imageDataUrl: String) { requestGemini(prompt, imageDataUrl) }
        @JavascriptInterface
        fun pickReferenceImage() {
            runOnUiThread {
                try {
                    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "image/*"
                    }
                    startActivityForResult(intent, requestReferenceImage)
                } catch (e: Exception) {
                    jsCallback("onReferenceImageError", JSONObject.quote(e.message ?: "تصویر منتخب نہیں ہو سکی۔"))
                }
            }
        }
        @JavascriptInterface
        fun speak(text: String, language: String) {
            if (text.isBlank()) return
            thread(name = "SafwanCloudVoicePreview") {
                val file = File(cacheDir, "safwan_voice_preview.wav")
                try {
                    synthesizeVoiceToWav(text, language, file)
                    val player = MediaPlayer()
                    player.setDataSource(file.absolutePath)
                    player.setOnCompletionListener { it.release(); file.delete(); if (speechPlayer === it) speechPlayer = null }
                    player.setOnErrorListener { mp, _, _ -> mp.release(); file.delete(); if (speechPlayer === mp) speechPlayer = null; true }
                    player.prepare()
                    runOnUiThread {
                        try {
                            speechPlayer?.release()
                            speechPlayer = player
                            player.start()
                        } catch (e: Exception) {
                            player.release()
                            file.delete()
                            Toast.makeText(this@MainActivity, e.message ?: "آواز نہیں چل سکی۔", Toast.LENGTH_LONG).show()
                        }
                    }
                } catch (e: Exception) {
                    file.delete()
                    runOnUiThread { Toast.makeText(this@MainActivity, e.message ?: "AI آواز تیار نہیں ہوئی۔", Toast.LENGTH_LONG).show() }
                }
            }
        }
        @JavascriptInterface
        fun stop() { runOnUiThread { speechPlayer?.release(); speechPlayer = null } }
        @JavascriptInterface
        fun copy(text: String) {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("SAFWAN KIDS", text))
        }
        @JavascriptInterface
        fun exportBackup(json: String) {
            runOnUiThread {
                try {
                    pendingBackupJson = json
                    val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "application/json"
                        putExtra(Intent.EXTRA_TITLE, "SAFWAN-KIDS-backup.json")
                    }
                    startActivityForResult(intent, requestExportBackup)
                } catch (e: Exception) {
                    jsCallback("onBackupError", JSONObject.quote(e.message ?: "Could not open save dialog."))
                }
            }
        }
        @JavascriptInterface
        fun importBackup() {
            runOnUiThread {
                try {
                    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "application/json"
                    }
                    startActivityForResult(intent, requestImportBackup)
                } catch (e: Exception) {
                    jsCallback("onBackupError", JSONObject.quote(e.message ?: "Could not open file picker."))
                }
            }
        }
        @JavascriptInterface
        fun editVideoAudio(videoUri: String) {
            runOnUiThread {
                try {
                    pendingVideoForAudio = Uri.parse(videoUri)
                    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "audio/*"
                    }
                    startActivityForResult(intent, requestEditAudio)
                } catch (e: Exception) {
                    jsCallback("onAudioEditError", JSONObject.quote(e.message ?: "Could not open audio picker."))
                }
            }
        }

        @JavascriptInterface
        fun createVideo(title: String, script: String, voiceText: String, durationSeconds: Int, aspectRatio: String, kind: String, language: String) {
            createVideoInternal(title, script, voiceText, durationSeconds, aspectRatio, kind, language, "720p", "{}")
        }

        @JavascriptInterface
        fun createVideo(title: String, script: String, voiceText: String, durationSeconds: Int, aspectRatio: String, kind: String, language: String, quality: String) {
            createVideoInternal(title, script, voiceText, durationSeconds, aspectRatio, kind, language, quality, "{}")
        }

        @JavascriptInterface
        fun createStoryVideo(title: String, script: String, voiceText: String, durationSeconds: Int, aspectRatio: String, kind: String, language: String, quality: String, storyJson: String) {
            createVideoInternal(title, script, voiceText, durationSeconds, aspectRatio, kind, language, quality, storyJson)
        }

        private fun createVideoInternal(title: String, script: String, voiceText: String, durationSeconds: Int, aspectRatio: String, kind: String, language: String, quality: String, storyJson: String) {
            if (!videoBusy.compareAndSet(false, true)) {
                jsCallback("onVideoError", JSONObject.quote("A video is already being created."))
                return
            }
            thread(name = "SafwanVideoRender") {
                var videoStage = "preparing video"
                try {
                    val safeTitle = title.ifBlank { "SAFWAN KIDS Story" }.take(90)
                    val scenes = script.split(Regex("\\n\\s*\\n")).map { it.trim() }.filter { it.isNotBlank() }.take(30)
                    if (scenes.isEmpty()) throw IllegalArgumentException("Create a script first.")
                    val story = try { JSONObject(storyJson) } catch (_: Exception) { JSONObject() }
                    val cast = mutableListOf<String>()
                    val castArray = story.optJSONArray("cast")
                    if (castArray != null) for (i in 0 until castArray.length()) {
                        val character = castArray.optJSONObject(i) ?: continue
                        val name = character.optString("name").trim()
                        if (name.isNotEmpty() && !cast.contains(name)) cast.add(name)
                    }
                    val visualScenes = mutableListOf<VideoSceneVisual>()
                    val sceneArray = story.optJSONArray("scenes")
                    if (sceneArray != null) for (i in 0 until sceneArray.length()) {
                        val scene = sceneArray.optJSONObject(i) ?: continue
                        val visible = mutableListOf<String>()
                        val names = scene.optJSONArray("characters")
                        if (names != null) for (j in 0 until names.length()) {
                            val name = names.optString(j).trim()
                            if (name.isNotEmpty() && !visible.contains(name)) visible.add(name)
                        }
                        visualScenes.add(VideoSceneVisual(scene.optString("visual"), visible))
                    }
                    val dir = File(getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: cacheDir, "SAFWAN-KIDS")
                    if (!dir.exists()) dir.mkdirs()
                    val temp = File(dir, "safwan_\${System.currentTimeMillis()}.mp4")
                    val isCiTest = kind.equals("CI Test", true)
                    val isShort = kind.equals("Short Video", true) || kind.equals("Shorts", true)
                    val safeDuration = if (isCiTest) durationSeconds.coerceIn(5, 10) else if (isShort) durationSeconds.coerceIn(30, 60) else durationSeconds.coerceIn(30, 600)
                    val safeAspect = if (isShort) "9:16" else aspectRatio
                    videoStage = "rendering story-specific scenes"
                    renderMp4(temp, safeTitle, scenes, safeDuration, safeAspect, quality, cast, visualScenes)
                    jsCallback("onVideoProgress", "98")
                    // Video rendering is intentionally silent. Audio is a separate asset
                    // that the user can import, sync and combine through editVideoAudio().
                    videoStage = "saving silent MP4 to Gallery"
                    val savedUri = copyToGallery(temp, safeTitle)
                    temp.delete()
                    jsCallback("onVideoProgress", "100")
                    settings.edit().putString("last_video_uri", savedUri).apply()
                    jsCallback("onVideoReady", JSONObject.quote(savedUri))
                } catch (e: Exception) {
                    val detail = "$videoStage: \${e.message ?: e.javaClass.simpleName}"
                    jsCallback("onVideoError", JSONObject.quote(detail))
                } finally {
                    videoBusy.set(false)
                }
            }
        }
    }

    private fun renderMp4(file: File, title: String, scenes: List<String>, targetSeconds: Int, aspectRatio: String, quality: String, cast: List<String>, visualScenes: List<VideoSceneVisual>) {
        var encoder: MediaCodec? = null
        var inputSurface: android.view.Surface? = null
        var engine: Story3DEngine? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var videoTrack = -1
        var outputEos = false
        val info = MediaCodec.BufferInfo()
        try {
            val base = when {
                quality.equals("1080p", true) -> 1080
                quality.equals("480p", true) -> 480
                else -> 720
            }
            val videoSize = when (aspectRatio) {
                "16:9" -> when (base) { 1080 -> Pair(1920, 1080); 480 -> Pair(854, 480); else -> Pair(1280, 720) }
                "1:1" -> Pair(base, base)
                else -> when (base) { 1080 -> Pair(1080, 1920); 480 -> Pair(480, 854); else -> Pair(720, 1280) }
            }
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, videoSize.first, videoSize.second).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, when (base) { 1080 -> 8_000_000; 480 -> 1_800_000; else -> 4_000_000 })
                setInteger(MediaFormat.KEY_FRAME_RATE, 15)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            inputSurface = encoder.createInputSurface()
            muxer = MediaMuxer(file.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            encoder.start()
            engine = Story3DEngine(inputSurface, videoSize.first, videoSize.second, cast)
            engine.start()

            fun drainEncoder(endOfStream: Boolean) {
                var idleAfterEos = 0
                while (true) {
                    val outputIndex = encoder!!.dequeueOutputBuffer(info, if (endOfStream) 10_000L else 0L)
                    when {
                        outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) return
                            idleAfterEos++
                            if (idleAfterEos >= 4) throw IllegalStateException("Video encoder timed out while finalizing the MP4.")
                        }
                        outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (muxerStarted) throw IllegalStateException("Video encoder changed output format more than once.")
                            videoTrack = muxer!!.addTrack(encoder!!.outputFormat)
                            muxer!!.start()
                            muxerStarted = true
                        }
                        outputIndex == MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED -> Unit
                        outputIndex >= 0 -> {
                            val output = encoder!!.getOutputBuffer(outputIndex)
                                ?: throw IllegalStateException("Video encoder returned an empty output buffer.")
                            if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                            if (info.size > 0) {
                                if (!muxerStarted || videoTrack < 0) throw IllegalStateException("Video encoder produced frames before its output format was ready.")
                                output.position(info.offset)
                                output.limit(info.offset + info.size)
                                muxer!!.writeSampleData(videoTrack, output, info)
                            }
                            val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                            encoder!!.releaseOutputBuffer(outputIndex, false)
                            if (eos) {
                                outputEos = true
                                return
                            }
                        }
                    }
                }
            }

            val total = scenes.size + 1
            val openingFrames = 30
            val availableFrames = (targetSeconds - 2).coerceAtLeast(1) * 15
            val baseSceneFrames = availableFrames / scenes.size
            val extraSceneFrames = availableFrames % scenes.size
            val frameMs = 1000L / 15L
            var elapsedFrames = 0
            var presentationFrame = 0
            for (index in 0 until total) {
                val frames = if (index == 0) openingFrames else baseSceneFrames + if (index - 1 < extraSceneFrames) 1 else 0
                for (frame in 0 until frames) {
                    val sceneData = visualScenes.getOrNull(index - 1)
                    val sceneText = if (index == 0) "SAFWAN KIDS opening" else sceneData?.description?.ifBlank { scenes.getOrNull(index - 1).orEmpty() } ?: scenes.getOrNull(index - 1).orEmpty()
                    val visibleCharacters = if (index == 0) emptyList() else sceneData?.characters?.takeIf { it.isNotEmpty() } ?: cast
                    engine!!.draw(presentationFrame, index, presentationFrame, sceneText, visibleCharacters)
                    presentationFrame++
                    if (frame % 15 == 0) {
                        val completedFrames = elapsedFrames + frame
                        val percent = (completedFrames * 95 / (targetSeconds.coerceAtLeast(1) * 15)).coerceIn(1, 95)
                        jsCallback("onVideoProgress", "$percent")
                    }
                    drainEncoder(false)
                    Thread.sleep(frameMs)
                }
                elapsedFrames += frames
            }
            jsCallback("onVideoProgress", "96")
            encoder!!.signalEndOfInputStream()
            try { engine!!.stop() } finally { engine = null }
            val deadline = System.currentTimeMillis() + 40_000L
            while (!outputEos && System.currentTimeMillis() < deadline) drainEncoder(true)
            if (!outputEos) throw IllegalStateException("Video encoder did not signal end of stream.")
            if (!muxerStarted || videoTrack < 0) throw IllegalStateException("Video encoder did not produce a valid video track.")
            muxer!!.stop()
            muxerStarted = false
            jsCallback("onVideoProgress", "97")
            if (!file.exists() || file.length() < 4096L) {
                throw IllegalStateException("MP4 finalization produced an empty or incomplete file.")
            }
            val checkExtractor = MediaExtractor()
            try {
                checkExtractor.setDataSource(file.absolutePath)
                var hasVideoTrack = false
                var durationUs = 0L
                for (track in 0 until checkExtractor.trackCount) {
                    val trackFormat = checkExtractor.getTrackFormat(track)
                    if (trackFormat.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true) {
                        hasVideoTrack = true
                        durationUs = if (trackFormat.containsKey(MediaFormat.KEY_DURATION)) trackFormat.getLong(MediaFormat.KEY_DURATION) else 0L
                        if (durationUs <= 0L) {
                            checkExtractor.selectTrack(track)
                            var firstSampleUs = -1L
                            var lastSampleUs = -1L
                            while (true) {
                                val sampleTimeUs = checkExtractor.sampleTime
                                if (sampleTimeUs >= 0L) {
                                    if (firstSampleUs < 0L) firstSampleUs = sampleTimeUs
                                    lastSampleUs = sampleTimeUs
                                }
                                if (!checkExtractor.advance()) break
                            }
                            if (firstSampleUs >= 0L && lastSampleUs >= firstSampleUs) {
                                val frameRate = if (trackFormat.containsKey(MediaFormat.KEY_FRAME_RATE)) trackFormat.getInteger(MediaFormat.KEY_FRAME_RATE).coerceAtLeast(1) else 15
                                durationUs = lastSampleUs - firstSampleUs + 1_000_000L / frameRate
                            }
                        }
                        break
                    }
                }
                if (!hasVideoTrack || durationUs <= 0L) {
                    throw IllegalStateException("Final MP4 has no valid video track or duration.")
                }
            } finally {
                checkExtractor.release()
            }
            jsCallback("onVideoProgress", "97")
        } finally {
            try { engine?.stop() } catch (_: Exception) {}
            try { encoder?.stop() } catch (_: Exception) {}
            try { encoder?.release() } catch (_: Exception) {}
            try { inputSurface?.release() } catch (_: Exception) {}
            try { if (muxerStarted) muxer?.stop() } catch (_: Exception) {}
            try { muxer?.release() } catch (_: Exception) {}
        }
    }

    private fun synthesizeVoiceToWav(text: String, language: String, file: File) {
        // SAFWAN KIDS is configured for a no-billing workflow. Use the phone's
        // installed TTS engine only; do not call Cloud Text-to-Speech implicitly.
        try {
            synthesizeLocalVoiceToWav(text, language, file)
        } catch (localError: Exception) {
            file.delete()
            throw IllegalStateException(
                "فون کی مقامی آواز تیار نہیں ہو سکی۔ فون کی Text-to-Speech settings میں منتخب زبان کا وائس ڈیٹا انسٹال کریں۔ تفصیل: ${localError.message ?: "Android TTS unavailable"}",
                localError
            )
        }
    }

    private data class LocalWavPcm(val sampleRate: Int, val channels: Int, val bitsPerSample: Int, val pcm: ByteArray)

    private data class LocalVoiceSegment(
        val speaker: String,
        val text: String,
        val gender: String,
        val age: String,
        val style: String,
        val emotion: String
    )

    private fun synthesizeLocalVoiceToWav(text: String, language: String, file: File) {
        val localeCandidates = when (language) {
            "ur" -> listOf(Locale.forLanguageTag("ur-IN"), Locale.forLanguageTag("ur-PK"), Locale("ur"))
            "hi" -> listOf(Locale.forLanguageTag("hi-IN"), Locale("hi"))
            else -> listOf(Locale.forLanguageTag("en-IN"), Locale("en"))
        }
        val segments = mutableListOf<LocalVoiceSegment>()
        try {
            val array = org.json.JSONArray(text)
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val spoken = item.optString("text").trim()
                if (spoken.isNotEmpty()) segments.add(
                    LocalVoiceSegment(
                        item.optString("speaker", "راوی"),
                        spoken,
                        item.optString("voiceGender", ""),
                        item.optString("voiceAge", ""),
                        item.optString("voiceStyle", ""),
                        item.optString("emotion", "")
                    )
                )
            }
        } catch (_: Exception) { }
        if (segments.isEmpty()) segments.add(LocalVoiceSegment("راوی", text.trim(), "female", "adult", "warm storyteller", "gentle"))
        if (segments.all { it.text.isBlank() }) throw IllegalArgumentException("آواز کے لیے متن موجود نہیں۔")

        val initialized = CountDownLatch(1)
        val initStatus = AtomicInteger(Int.MIN_VALUE)
        val engine = TextToSpeech(this@MainActivity, TextToSpeech.OnInitListener { status ->
            initStatus.set(status)
            initialized.countDown()
        })
        val wavParts = mutableListOf<LocalWavPcm>()
        try {
            if (!initialized.await(25, TimeUnit.SECONDS)) throw IllegalStateException("Android کا Text-to-Speech انجن شروع نہیں ہوا۔")
            if (initStatus.get() != TextToSpeech.SUCCESS) throw IllegalStateException("فون میں Text-to-Speech انجن دستیاب نہیں۔")
            val locale = localeCandidates.firstOrNull { engine.isLanguageAvailable(it) >= TextToSpeech.LANG_AVAILABLE }
                ?: throw IllegalStateException("فون کے TTS انجن میں منتخب زبان کا وائس ڈیٹا موجود نہیں۔ فون کی Text-to-Speech settings میں اردو، ہندی یا انگریزی زبان انسٹال کریں۔")
            val languageResult = engine.setLanguage(locale)
            if (languageResult == TextToSpeech.LANG_MISSING_DATA || languageResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                throw IllegalStateException("فون کا TTS انجن " + locale.displayName + " زبان سپورٹ نہیں کرتا۔")
            }

            // Use distinct offline voices where the device actually provides them.
            // Never silently switch to a network voice or a paid cloud provider.
            val offlineVoices = try {
                engine.voices.filter { it.locale.language == locale.language && !it.isNetworkConnectionRequired }
            } catch (_: Exception) { emptyList() }
            val voiceBySpeaker = mutableMapOf<String, String>()
            val usedVoiceNames = mutableSetOf<String>()
            var partIndex = 0
            for (segment in segments) {
                val speaker = segment.speaker.ifBlank { "راوی" }
                val lower = (segment.style + " " + segment.emotion + " " + segment.age).lowercase()
                val male = segment.gender.equals("male", true) || segment.gender.equals("boy", true) ||
                    listOf("male", "boy", "masculine", "deep voice").any { lower.contains(it) }
                val female = segment.gender.equals("female", true) || segment.gender.equals("girl", true)
                val chosenVoiceName = voiceBySpeaker.getOrPut(speaker) {
                    val matching = offlineVoices.filter { voice ->
                        val name = voice.name.lowercase()
                        if (male) listOf("male", "man", "masculine", "boy").any { name.contains(it) }
                        else if (female) listOf("female", "woman", "feminine", "girl").any { name.contains(it) }
                        else false
                    }
                    val pool = matching.ifEmpty { offlineVoices }
                    (pool.firstOrNull { it.name !in usedVoiceNames } ?: pool.firstOrNull())?.name.orEmpty()
                }
                if (chosenVoiceName.isNotBlank()) {
                    val selected = offlineVoices.firstOrNull { it.name == chosenVoiceName }
                    if (selected != null) {
                        try {
                            if (engine.setVoice(selected) == TextToSpeech.SUCCESS) usedVoiceNames.add(selected.name)
                        } catch (_: Exception) { }
                    }
                }
                val speechRate = when {
                    listOf("excited", "energetic", "happy", "joyful", "playful").any { lower.contains(it) } -> 1.04f
                    listOf("calm", "gentle", "sad", "soft", "tender", "soothing").any { lower.contains(it) } -> 0.91f
                    else -> 0.97f
                }
                val pitch = when {
                    listOf("child", "young", "cute", "playful").any { lower.contains(it) } -> 1.10f
                    male -> 0.94f
                    female -> 1.04f
                    else -> 1.0f
                }
                engine.setSpeechRate(speechRate)
                engine.setPitch(pitch)
                for (chunk in splitTtsText(segment.text, 3000)) {
                    val partFile = File(cacheDir, "safwan_local_tts_" + System.currentTimeMillis() + "_" + partIndex++ + ".wav")
                    try {
                        val completed = CountDownLatch(1)
                        val failure = AtomicReference<String?>(null)
                        val utteranceId = "safwan_local_" + partIndex
                        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(id: String?) {}
                            override fun onDone(id: String?) { if (id == utteranceId) completed.countDown() }
                            override fun onError(id: String?) {
                                if (id == utteranceId) {
                                    failure.set("Android TTS آواز بنانے میں ناکام رہا۔")
                                    completed.countDown()
                                }
                            }
                            override fun onError(id: String?, errorCode: Int) {
                                if (id == utteranceId) {
                                    failure.set("Android TTS error code: " + errorCode)
                                    completed.countDown()
                                }
                            }
                        })
                        val result = engine.synthesizeToFile(chunk, Bundle(), partFile, utteranceId)
                        if (result != TextToSpeech.SUCCESS) throw IllegalStateException("فون کا TTS انجن آڈیو فائل نہیں بنا سکا۔")
                        if (!completed.await(100, TimeUnit.SECONDS)) throw IllegalStateException("فون کی آواز تیار ہونے میں وقت ختم ہوگیا۔")
                        failure.get()?.let { throw IllegalStateException(it) }
                        if (!partFile.exists() || partFile.length() < 44L) throw IllegalStateException("فون کے TTS انجن نے خالی WAV فائل بنائی۔")
                        wavParts.add(readLocalPcmWav(partFile))
                    } finally {
                        partFile.delete()
                    }
                }
            }
            val first = wavParts.firstOrNull() ?: throw IllegalStateException("مقامی آواز خالی ہے۔")
            if (wavParts.any { it.sampleRate != first.sampleRate || it.channels != first.channels || it.bitsPerSample != 16 }) {
                throw IllegalStateException("فون کے TTS انجن نے مختلف WAV آڈیو فارمیٹس بنائے؛ ایک ہی فارمیٹ درکار ہے۔")
            }
            file.outputStream().buffered().use { out ->
                val pause = ByteArray((first.sampleRate * first.channels * 2) / 4)
                val total = wavParts.sumOf { it.pcm.size.toLong() } + pause.size.toLong() * (wavParts.size - 1).coerceAtLeast(0)
                if (total <= 0 || total > Int.MAX_VALUE - 44) throw IllegalStateException("مقامی آواز کا سائز درست نہیں۔")
                out.write("RIFF".toByteArray(Charsets.US_ASCII)); writeLe32(out, 36 + total.toInt())
                out.write("WAVEfmt ".toByteArray(Charsets.US_ASCII)); writeLe32(out, 16)
                writeLe16(out, 1); writeLe16(out, first.channels); writeLe32(out, first.sampleRate)
                writeLe32(out, first.sampleRate * first.channels * 2); writeLe16(out, first.channels * 2); writeLe16(out, 16)
                out.write("data".toByteArray(Charsets.US_ASCII)); writeLe32(out, total.toInt())
                wavParts.forEachIndexed { index, part ->
                    out.write(part.pcm)
                    if (index < wavParts.lastIndex) out.write(pause)
                }
            }
        } finally {
            engine.shutdown()
        }
    }

    private fun readLocalPcmWav(file: File): LocalWavPcm {
        val bytes = file.readBytes()
        fun u16(i: Int) = (bytes[i].toInt() and 255) or ((bytes[i + 1].toInt() and 255) shl 8)
        fun u32(i: Int) = (bytes[i].toInt() and 255) or ((bytes[i + 1].toInt() and 255) shl 8) or
            ((bytes[i + 2].toInt() and 255) shl 16) or ((bytes[i + 3].toInt() and 255) shl 24)
        if (bytes.size < 44 || String(bytes, 0, 4, Charsets.US_ASCII) != "RIFF" ||
            String(bytes, 8, 4, Charsets.US_ASCII) != "WAVE") {
            throw IllegalStateException("Android TTS نے درست WAV فائل نہیں بنائی۔")
        }
        var offset = 12
        var channels = 0
        var sampleRate = 0
        var bits = 0
        var format = 0
        var dataStart = -1
        var dataSize = 0
        while (offset + 8 <= bytes.size) {
            val tag = String(bytes, offset, 4, Charsets.US_ASCII)
            val size = u32(offset + 4)
            if (size < 0 || offset + 8L + size > bytes.size) break
            when (tag) {
                "fmt " -> if (size >= 16) {
                    format = u16(offset + 8)
                    channels = u16(offset + 10)
                    sampleRate = u32(offset + 12)
                    bits = u16(offset + 22)
                }
                "data" -> { dataStart = offset + 8; dataSize = size; break }
            }
            offset += 8 + size + (size and 1)
        }
        if (format != 1 || channels !in 1..2 || sampleRate !in 8000..48000 || bits != 16 ||
            dataStart < 0 || dataSize <= 0) {
            throw IllegalStateException("فون کی آواز کا WAV فارمیٹ سپورٹ نہیں ہوتا؛ 16-bit PCM درکار ہے۔")
        }
        return LocalWavPcm(sampleRate, channels, bits, bytes.copyOfRange(dataStart, dataStart + dataSize))
    }

    private fun synthesizeCloudVoiceToWav(text: String, language: String, file: File) {
        val apiKey = settings.getString("gemini_api_key", "").orEmpty().trim()
        if (apiKey.isBlank()) throw IllegalStateException("AI voice کے لیے پہلے اپنی Gemini API key محفوظ کریں۔")
        val locale = when (language) { "hi" -> "hi-IN"; "ur" -> "ur-IN"; else -> "en-IN" }
        data class VoiceSegment(val speaker: String, val text: String, val style: String, val emotion: String, val gender: String)
        val segments = mutableListOf<VoiceSegment>()
        try {
            val array = org.json.JSONArray(text)
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val spoken = item.optString("text").trim()
                if (spoken.isNotEmpty()) segments.add(
                    VoiceSegment(
                        item.optString("speaker", "راوی"),
                        spoken,
                        item.optString("voiceStyle", ""),
                        item.optString("emotion", ""),
                        item.optString("voiceGender", "")
                    )
                )
            }
        } catch (_: Exception) { }
        if (segments.isEmpty()) segments.add(VoiceSegment("راوی", text.trim(), "warm friendly storyteller", "gentle", "female"))
        // Use voices confirmed for Urdu, Hindi and Indian English; never request a voice
        // that is absent from one of the selected language's supported voice lists.
        val femaleVoices = listOf("Aoede", "Autonoe", "Callirrhoe", "Gacrux", "Kore", "Laomedeia", "Leda")
        val maleVoices = listOf("Charon", "Enceladus", "Fenrir", "Iapetus", "Orus", "Puck")
        val assignedVoices = linkedMapOf<String, String>()
        var femaleIndex = 0
        var maleIndex = 0
        val pcm = java.io.ByteArrayOutputStream()
        for (segment in segments) {
            val speaker = segment.speaker
            val lower = (segment.style + " " + segment.emotion).lowercase()
            val gender = when {
                segment.gender.equals("male", true) || segment.gender.equals("boy", true) -> "male"
                segment.gender.equals("female", true) || segment.gender.equals("girl", true) -> "female"
                Regex("\\b(male|boy|masculine|man)\\b").containsMatchIn(lower) || lower.contains("deep voice") -> "male"
                else -> "female"
            }
            val narrator = speaker == "راوی" || speaker.equals("Narrator", true)
            val voiceId = assignedVoices.getOrPut(speaker) {
                when {
                    narrator -> "Aoede"
                    gender == "male" -> maleVoices[(maleIndex++).mod(maleVoices.size)]
                    else -> femaleVoices[(femaleIndex++).mod(femaleVoices.size)]
                }
            }
            val voiceName = "$locale-Chirp3-HD-$voiceId"
            val rate = when {
                listOf("calm", "gentle", "sad", "soft", "tender").any { lower.contains(it) } -> "91%"
                listOf("excited", "energetic", "happy", "joyful", "playful").any { lower.contains(it) } -> "104%"
                listOf("whisper", "secret").any { lower.contains(it) } -> "88%"
                else -> "96%"
            }
            val pitch = when {
                lower.contains("deep") || lower.contains("mature") -> "-1st"
                lower.contains("child") || lower.contains("young") || lower.contains("cute") -> "+3st"
                gender == "female" -> "+2st"
                else -> "+0st"
            }
            val chunks = splitTtsText(segment.text, 4300)
            for (chunk in chunks) {
                var connection: HttpURLConnection? = null
                try {
                    val endpoint = URL("https://texttospeech.googleapis.com/v1/text:synthesize?key=" + Uri.encode(apiKey))
                    connection = (endpoint.openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        connectTimeout = 30000
                        readTimeout = 120000
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    }
                    val ssml = "<speak><prosody rate=\"$rate\" pitch=\"$pitch\">" + xmlEscape(chunk) + "</prosody></speak>"
                    val request = JSONObject()
                        .put("input", JSONObject().put("ssml", ssml))
                        .put("voice", JSONObject().put("languageCode", locale).put("name", voiceName))
                        .put("audioConfig", JSONObject().put("audioEncoding", "LINEAR16").put("sampleRateHertz", 24000))
                    connection.outputStream.use { it.write(request.toString().toByteArray(Charsets.UTF_8)) }
                    val code = connection.responseCode
                    val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                    val raw = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                    if (code !in 200..299) {
                        val message = try { JSONObject(raw).optJSONObject("error")?.optString("message") } catch (_: Exception) { null }
                        throw IllegalStateException(message?.takeIf { it.isNotBlank() } ?: "Google Cloud Text-to-Speech API error (HTTP $code). API enable اور billing/key restrictions چیک کریں۔")
                    }
                    val encoded = JSONObject(raw).optString("audioContent")
                    if (encoded.isBlank()) throw IllegalStateException("AI voice provider نے خالی آڈیو واپس کی۔")
                    val wav = android.util.Base64.decode(encoded, android.util.Base64.DEFAULT)
                    val dataStart = wavDataOffset(wav)
                    val dataLength = wavDataLength(wav, dataStart)
                    if (dataLength <= 0) throw IllegalStateException("AI voice WAV track خالی ہے۔")
                    pcm.write(wav, dataStart, dataLength)
                } finally { connection?.disconnect() }
            }
            // Give each line and speaker a natural conversational pause.
            pcm.write(ByteArray(7200))
        }
        val samples = pcm.toByteArray()
        if (samples.size < 4800) throw IllegalStateException("AI narration audio بہت مختصر یا خالی ہے۔")
        file.outputStream().use { out ->
            val dataSize = samples.size
            out.write("RIFF".toByteArray(Charsets.US_ASCII))
            writeLe32(out, 36 + dataSize)
            out.write("WAVEfmt ".toByteArray(Charsets.US_ASCII))
            writeLe32(out, 16)
            writeLe16(out, 1); writeLe16(out, 1); writeLe32(out, 24000)
            writeLe32(out, 48000); writeLe16(out, 2); writeLe16(out, 16)
            out.write("data".toByteArray(Charsets.US_ASCII)); writeLe32(out, dataSize)
            out.write(samples)
        }
    }

    private fun splitTtsText(text: String, maxBytes: Int): List<String> {
        val sentences = text.replace("\r", "").split(Regex("(?<=[.!?۔؟])\\s+|\\n+")).map { it.trim() }.filter { it.isNotEmpty() }
        val result = mutableListOf<String>()
        var current = StringBuilder()
        for (sentence in sentences) {
            val words = sentence.split(Regex("\\s+"))
            for (word in words) {
                val candidate = if (current.isEmpty()) word else current.toString() + " " + word
                if (candidate.toByteArray(Charsets.UTF_8).size <= maxBytes) {
                    if (current.isNotEmpty()) current.append(' ')
                    current.append(word)
                } else {
                    if (current.isNotEmpty()) { result.add(current.toString()); current = StringBuilder() }
                    if (word.toByteArray(Charsets.UTF_8).size <= maxBytes) current.append(word)
                    else {
                        var part = StringBuilder()
                        for (ch in word) {
                            val test = part.toString() + ch
                            if (test.toByteArray(Charsets.UTF_8).size > maxBytes && part.isNotEmpty()) {
                                result.add(part.toString()); part = StringBuilder()
                            }
                            part.append(ch)
                        }
                        if (part.isNotEmpty()) { result.add(part.toString()); part = StringBuilder() }
                    }
                }
            }
        }
        if (current.isNotEmpty()) result.add(current.toString())
        return result
    }

    private fun xmlEscape(value: String): String = value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")
    private fun wavDataOffset(data: ByteArray): Int {
        var p = 12
        while (p + 8 <= data.size) {
            val tag = String(data, p, 4, Charsets.US_ASCII)
            val size = readLe32(data, p + 4)
            if (tag == "data") return p + 8
            p += 8 + size + (size and 1)
        }
        throw IllegalStateException("Google TTS response WAV data chunk نہیں ملا۔")
    }
    private fun wavDataLength(data: ByteArray, offset: Int): Int {
        val size = readLe32(data, offset - 4)
        return minOf(size, data.size - offset)
    }
    private fun readLe32(data: ByteArray, p: Int): Int =
        (data[p].toInt() and 255) or ((data[p+1].toInt() and 255) shl 8) or ((data[p+2].toInt() and 255) shl 16) or ((data[p+3].toInt() and 255) shl 24)
    private fun writeLe16(out: java.io.OutputStream, v: Int) { out.write(v and 255); out.write((v shr 8) and 255) }
    private fun writeLe32(out: java.io.OutputStream, v: Int) { out.write(v and 255); out.write((v shr 8) and 255); out.write((v shr 16) and 255); out.write((v shr 24) and 255) }

    private fun encodeWavToAac(wav:File,out:File){
        val data=wav.readBytes()
        fun u16(i:Int)=((data[i].toInt() and 255) or ((data[i+1].toInt() and 255) shl 8))
        fun u32(i:Int)=((data[i].toInt() and 255) or ((data[i+1].toInt() and 255) shl 8) or ((data[i+2].toInt() and 255) shl 16) or ((data[i+3].toInt() and 255) shl 24))
        var p=12;var start=-1;var size=0
        while(p+8<=data.size){val tag=String(data,p,4,Charsets.US_ASCII);val n=u32(p+4);if(tag=="data"){start=p+8;size=minOf(n,data.size-start);break};p+=8+n+(n and 1)}
        if(start<0)throw IllegalStateException("Could not read generated WAV audio.")
        val channels=u16(22);val rate=u32(24);if(channels !in 1..2 || u16(34)!=16)throw IllegalStateException("Unsupported TTS audio format.")
        val codec=MediaCodec.createEncoderByType("audio/mp4a-latm");var mux:MediaMuxer?=null;var track=-1;var started=false
        try{
            val fmt=MediaFormat.createAudioFormat("audio/mp4a-latm",rate,channels)
            fmt.setInteger(MediaFormat.KEY_AAC_PROFILE,MediaCodecInfo.CodecProfileLevel.AACObjectLC);fmt.setInteger(MediaFormat.KEY_BIT_RATE,96000);fmt.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE,16384)
            codec.configure(fmt,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);codec.start();mux=MediaMuxer(out.absolutePath,MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val info=MediaCodec.BufferInfo();var offset=start;val end=start+size;var inputDone=false;var outputDone=false
            while(!outputDone){
                if(!inputDone){val ix=codec.dequeueInputBuffer(10000);if(ix>=0){val b=codec.getInputBuffer(ix)!!;b.clear();val n=minOf(b.remaining(),end-offset)
                    if(n>0){b.put(data,offset,n);val pts=(offset-start).toLong()*1000000L/(rate.toLong()*channels*2L);codec.queueInputBuffer(ix,0,n,pts,0);offset+=n}
                    else{codec.queueInputBuffer(ix,0,0,size.toLong()*1000000L/(rate.toLong()*channels*2L),MediaCodec.BUFFER_FLAG_END_OF_STREAM);inputDone=true}}}
                var ox=codec.dequeueOutputBuffer(info,10000)
                while(ox>=0){val b=codec.getOutputBuffer(ox)!!;if(info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG==0&&info.size>0){if(!started)throw IllegalStateException("AAC output format unavailable.");b.position(info.offset);b.limit(info.offset+info.size);mux!!.writeSampleData(track,b,info)}
                    if(info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0)outputDone=true;codec.releaseOutputBuffer(ox,false);ox=codec.dequeueOutputBuffer(info,0)}
                if(ox==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED&&!started){track=mux!!.addTrack(codec.outputFormat);mux.start();started=true}
            }
            if(!started)throw IllegalStateException("AAC encoding did not produce audio.");mux.stop()
        }finally{try{codec.stop()}catch(_:Exception){};codec.release();try{mux?.release()}catch(_:Exception){}}
    }

    private fun muxAudioIntoVideo(videoUri: Uri, audioUri: Uri): String {
        val dir = File(getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: cacheDir, "SAFWAN-KIDS")
        if (!dir.exists()) dir.mkdirs()
        val output = File(dir, "safwan_edited_${System.currentTimeMillis()}.mp4")
        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            videoExtractor.setDataSource(this, videoUri, null)
            audioExtractor.setDataSource(this, audioUri, null)
            var videoTrack = -1
            var audioTrack = -1
            var videoDurationUs = 0L
            var videoFormat: MediaFormat? = null
            for (i in 0 until videoExtractor.trackCount) {
                val format = videoExtractor.getTrackFormat(i)
                if (format.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true) {
                    videoTrack = i
                    videoFormat = format
                    if (format.containsKey(MediaFormat.KEY_DURATION)) videoDurationUs = format.getLong(MediaFormat.KEY_DURATION)
                    break
                }
            }
            for (i in 0 until audioExtractor.trackCount) {
                val format = audioExtractor.getTrackFormat(i)
                if (format.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    audioTrack = i
                    break
                }
            }
            if (videoTrack < 0) throw IllegalStateException("Selected video has no video track.")
            if (audioTrack < 0) throw IllegalStateException("Selected file has no supported audio track.")
            muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            videoExtractor.selectTrack(videoTrack)
            audioExtractor.selectTrack(audioTrack)
            if (videoDurationUs <= 0L) {
                var firstSampleUs = -1L
                var lastSampleUs = -1L
                while (true) {
                    val sampleTimeUs = videoExtractor.sampleTime
                    if (sampleTimeUs >= 0L) {
                        if (firstSampleUs < 0L) firstSampleUs = sampleTimeUs
                        lastSampleUs = sampleTimeUs
                    }
                    if (!videoExtractor.advance()) break
                }
                if (firstSampleUs >= 0L && lastSampleUs >= firstSampleUs) {
                    val frameRate = if (videoFormat?.containsKey(MediaFormat.KEY_FRAME_RATE) == true) videoFormat!!.getInteger(MediaFormat.KEY_FRAME_RATE).coerceAtLeast(1) else 15
                    videoDurationUs = lastSampleUs - firstSampleUs + 1_000_000L / frameRate
                } else {
                    videoDurationUs = Long.MAX_VALUE
                }
            }
            val outVideoTrack = muxer.addTrack(videoExtractor.getTrackFormat(videoTrack))
            val outAudioTrack = muxer.addTrack(audioExtractor.getTrackFormat(audioTrack))
            muxer.start()
            val buffer = ByteBuffer.allocate(1 shl 20)
            val info = MediaCodec.BufferInfo()
            fun copyTrack(extractor: MediaExtractor, outputTrack: Int, durationLimit: Long) {
                extractor.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                while (true) {
                    buffer.clear()
                    info.offset = 0
                    info.size = extractor.readSampleData(buffer, 0)
                    if (info.size < 0) break
                    val time = extractor.sampleTime
                    if (time < 0 || time > durationLimit) break
                    info.presentationTimeUs = time
                    info.flags = extractor.sampleFlags
                    muxer?.writeSampleData(outputTrack, buffer, info)
                    if (!extractor.advance()) break
                }
            }
            copyTrack(videoExtractor, outVideoTrack, Long.MAX_VALUE)
            copyTrack(audioExtractor, outAudioTrack, if (videoDurationUs == Long.MAX_VALUE) Long.MAX_VALUE else (videoDurationUs - 100_000L).coerceAtLeast(0L))
            muxer.stop()
            val uri = copyToGallery(output, "SAFWAN KIDS — Audio Edited")
            return uri
        } finally {
            try { muxer?.release() } catch (_: Exception) {}
            videoExtractor.release()
            audioExtractor.release()
            if (output.exists()) output.delete()
        }
    }

    private fun copyToGallery(source: File, title: String): String {
        if (!source.exists() || source.length() < 4096L) {
            throw IllegalStateException("Final MP4 is missing or incomplete; it was not added to Gallery.")
        }
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, source.name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/SAFWAN KIDS")
                put(MediaStore.Video.Media.TITLE, title)
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not create a Gallery entry for the MP4.")
            try {
                val copied = contentResolver.openOutputStream(uri, "w")?.use { out ->
                    FileInputStream(source).use { input ->
                        val count = input.copyTo(out)
                        out.flush()
                        count
                    }
                } ?: throw IllegalStateException("Could not open the Gallery file for writing.")
                if (copied < 4096L) throw IllegalStateException("Gallery received an incomplete MP4 file.")
                val ready = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                val updated = contentResolver.update(uri, ready, null, null)
                if (updated <= 0) throw IllegalStateException("Android did not finalize the video in Gallery.")
                source.delete()
                return uri.toString()
            } catch (e: Exception) {
                try { contentResolver.delete(uri, null, null) } catch (_: Exception) {}
                throw e
            }
        }
        MediaScannerConnection.scanFile(this, arrayOf(source.absolutePath), arrayOf("video/mp4"), null)
        return source.absolutePath
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        web.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.allowFileAccess = true
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
                val uri = Uri.parse(url)
                if (uri.scheme == "https" || uri.scheme == "http") {
                    startActivity(Intent(Intent.ACTION_VIEW, uri))
                    return true
                }
                return false
            }
        }
        web.webChromeClient = WebChromeClient()
        web.addJavascriptInterface(voiceBridge, "AndroidTTS")
        setContentView(web)
        if (savedInstanceState != null) web.restoreState(savedInstanceState)
        else web.loadUrl("file:///android_asset/index.html")
    }
    private fun importReferenceImage(uri: Uri) {
        thread(name = "SafwanReferenceImage") {
            try {
                val raw = contentResolver.openInputStream(uri)?.use { input ->
                    val output = ByteArrayOutputStream()
                    val buffer = ByteArray(16 * 1024)
                    var total = 0
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > 12 * 1024 * 1024) throw IllegalArgumentException("تصویر 12 MB سے بڑی ہے؛ چھوٹی تصویر منتخب کریں۔")
                        output.write(buffer, 0, count)
                    }
                    output.toByteArray()
                } ?: throw IllegalStateException("تصویر فائل نہیں کھل سکی۔")
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IllegalArgumentException("یہ درست تصویر فائل نہیں ہے۔")
                var sample = 1
                while (bounds.outWidth / sample > 768 || bounds.outHeight / sample > 768) sample *= 2
                val bitmap = BitmapFactory.decodeByteArray(raw, 0, raw.size, BitmapFactory.Options().apply { inSampleSize = sample })
                    ?: throw IllegalStateException("تصویر کھولی نہیں جا سکی۔")
                val scaled = if (bitmap.width > 768 || bitmap.height > 768) {
                    val scale = min(768f / bitmap.width, 768f / bitmap.height)
                    Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1), true)
                } else bitmap
                val compressed = ByteArrayOutputStream()
                var quality = 78
                do {
                    compressed.reset()
                    scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, quality, compressed)
                    quality -= 8
                } while (compressed.size() > 700 * 1024 && quality >= 54)
                if (scaled !== bitmap) scaled.recycle()
                bitmap.recycle()
                if (compressed.size() > 700 * 1024) throw IllegalStateException("تصویر چھوٹی نہیں ہو سکی؛ دوسری تصویر منتخب کریں۔")
                val dataUrl = "data:image/jpeg;base64," + Base64.encodeToString(compressed.toByteArray(), Base64.NO_WRAP)
                val payload = JSONObject().put("dataUrl", dataUrl).put("name", "reference-image.jpg")
                jsCallback("onReferenceImageSelected", payload.toString())
            } catch (e: Exception) {
                jsCallback("onReferenceImageError", JSONObject.quote(e.message ?: "تصویر اپ لوڈ نہیں ہو سکی۔"))
            }
        }
    }

    @Deprecated("Deprecated in Android")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data?.data == null) {
            if (requestCode == requestReferenceImage) {
                jsCallback("onReferenceImageCancelled", "true")
                return
            }
            if (requestCode == requestExportBackup || requestCode == requestImportBackup) {
                pendingBackupJson = null
                jsCallback("onBackupCancelled", "true")
            }
            return
        }
        val uri = data.data!!
        if (requestCode == requestReferenceImage) {
            importReferenceImage(uri)
            return
        }
        if (requestCode == requestEditAudio) {
            val video = pendingVideoForAudio
            pendingVideoForAudio = null
            if (video == null) {
                jsCallback("onAudioEditError", JSONObject.quote("Create a Long Video first."))
                return
            }
            thread(name = "SafwanAudioMux") {
                try {
                    val savedUri = muxAudioIntoVideo(video, uri)
                    settings.edit().putString("last_video_uri", savedUri).apply()
                    jsCallback("onAudioEditReady", JSONObject.quote(savedUri))
                } catch (e: Exception) {
                    jsCallback("onAudioEditError", JSONObject.quote(e.message ?: "Audio editing failed."))
                }
            }
            return
        }
        try {
            when (requestCode) {
                requestExportBackup -> {
                    val content = pendingBackupJson ?: throw IllegalStateException("No backup data is ready.")
                    contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(content) }
                        ?: throw IllegalStateException("Could not write backup file.")
                    pendingBackupJson = null
                    jsCallback("onBackupSaved", "true")
                }
                requestImportBackup -> {
                    val content = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        ?: throw IllegalStateException("Could not read backup file.")
                    jsCallback("onBackupLoaded", JSONObject.quote(content))
                }
            }
        } catch (e: Exception) {
            pendingBackupJson = null
            jsCallback("onBackupError", JSONObject.quote(e.message ?: "Backup operation failed."))
        }
    }

    override fun onDestroy() { try { speechPlayer?.release() } catch (_: Exception) {}; speechPlayer = null; super.onDestroy() }
    override fun onSaveInstanceState(outState: Bundle) { web.saveState(outState); super.onSaveInstanceState(outState) }
    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else super.onBackPressed()
    }
}
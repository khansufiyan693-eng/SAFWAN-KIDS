package com.safwankids.studio

import android.app.Activity
import android.os.Bundle
import android.os.Build
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.JavascriptInterface
import android.speech.tts.TextToSpeech
import java.util.Locale
import android.view.ViewGroup
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.provider.Settings
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.io.BufferedReader
import android.media.MediaRecorder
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
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.min

class MainActivity : Activity() {
    private val currentVersionName = "1.3.4"
    private lateinit var web: WebView
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var systemBackCallback: OnBackInvokedCallback? = null

    private fun handleSystemBack() {
        if (!::web.isInitialized || isFinishing) return
        web.evaluateJavascript("(window.SAFWAN_SYSTEM_BACK ? window.SAFWAN_SYSTEM_BACK() : false)") { result ->
            if (result != "true" && !isFinishing) finish()
        }
    }
    private val videoBusy = AtomicBoolean(false)
    private var pendingBackupJson: String? = null
    private var updateDownloadId: Long = -1L
    private var updateReceiverRegistered = false
    private val updateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
            val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
            if (id != updateDownloadId || id < 0) return
            val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            manager.query(DownloadManager.Query().setFilterById(id)).use { cursor ->
                val ok = cursor.moveToFirst() && cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) == DownloadManager.STATUS_SUCCESSFUL
                jsCallback("onAppUpdateResult", JSONObject().put("ready", ok).put("message", if (ok) "نئی اپڈیٹ ڈاؤن لوڈ ہو گئی ہے۔ اب انسٹال کریں۔" else "اپڈیٹ ڈاؤن لوڈ نہیں ہو سکی۔ دوبارہ کوشش کریں۔").toString())
            }
        }
    }
    private val settings by lazy { getSharedPreferences("safwan_settings", MODE_PRIVATE) }

    private fun geminiSecretKey(): SecretKey {
        val alias = "safwan_gemini_api_key_v1"
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun encryptGeminiKey(value: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, geminiSecretKey())
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
    }

    private fun decryptGeminiKey(value: String): String {
        val raw = Base64.decode(value, Base64.NO_WRAP)
        if (raw.size <= 12) throw IllegalStateException("محفوظ شدہ API key خراب ہے۔")
        val iv = raw.copyOfRange(0, 12)
        val encrypted = raw.copyOfRange(12, raw.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, geminiSecretKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(encrypted), Charsets.UTF_8)
    }

    private fun readGeminiKey(): String? {
        val encrypted = settings.getString("gemini_api_key_enc", null)
        if (!encrypted.isNullOrBlank()) return try { decryptGeminiKey(encrypted) } catch (_: Exception) { null }
        val legacy = settings.getString("gemini_api_key", null)
        if (legacy.isNullOrBlank()) return null
        return try {
            settings.edit().putString("gemini_api_key_enc", encryptGeminiKey(legacy))
                .remove("gemini_api_key").apply()
            legacy
        } catch (_: Exception) {
            legacy
        }
    }
    private val requestExportBackup = 7101
    private val requestImportBackup = 7102

    private fun jsCallback(name: String, payload: String) {
        runOnUiThread {
            if (::web.isInitialized) web.evaluateJavascript("window.$name && window.$name($payload)", null)
        }
    }

    private fun updateResult(message: String, ready: Boolean = false) {
        jsCallback("onAppUpdateResult", JSONObject().put("message", message).put("ready", ready).toString())
    }
    private fun checkForAppUpdate() {
        thread(name = "SafwanUpdateCheck") {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL("https://api.github.com/repos/khansufiyan693-eng/SAFWAN-KIDS/releases/latest").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"; connectTimeout = 15000; readTimeout = 20000
                    setRequestProperty("Accept", "application/vnd.github+json"); setRequestProperty("User-Agent", "SAFWAN-KIDS-Android")
                }
                val code = connection.responseCode
                if (code == 404) throw IllegalStateException("ابھی کوئی نئی ریلیز شائع نہیں ہوئی۔")
                if (code !in 200..299) throw IllegalStateException("اپڈیٹ سرور سے رابطہ نہیں ہو سکا (HTTP $code)۔")
                val release = JSONObject(connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
                val tag = release.optString("tag_name")
                val latest = Regex("\\d+").findAll(tag).mapNotNull { it.value.toIntOrNull() }.toList()
                val current = Regex("\\d+").findAll(currentVersionName).mapNotNull { it.value.toIntOrNull() }.toList()
                fun compare(a: List<Int>, b: List<Int>): Int {
                    for (i in 0 until maxOf(a.size, b.size)) {
                        val av = a.getOrElse(i) { 0 }; val bv = b.getOrElse(i) { 0 }
                        if (av != bv) return av.compareTo(bv)
                    }
                    return 0
                }
                if (tag.isBlank() || compare(latest, current) <= 0) { updateResult("آپ کی ایپ تازہ ترین ورژن " + currentVersionName + " پر ہے۔"); return@thread }
                val assets = release.optJSONArray("assets") ?: throw IllegalStateException("ریلیز میں APK فائل موجود نہیں۔")
                var apkUrl: String? = null
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    if (asset.optString("name").endsWith(".apk", true)) { apkUrl = asset.optString("browser_download_url"); break }
                }
                if (apkUrl.isNullOrBlank()) throw IllegalStateException("ریلیز میں انسٹال کرنے والی APK نہیں ملی۔")
                val request = DownloadManager.Request(Uri.parse(apkUrl)).apply {
                    setTitle("SAFWAN KIDS اپڈیٹ"); setDescription("$tag ڈاؤن لوڈ ہو رہی ہے")
                    setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    setMimeType("application/vnd.android.package-archive")
                    setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "SAFWAN-KIDS-update.apk")
                    setAllowedOverMetered(true); setAllowedOverRoaming(false)
                }
                updateDownloadId = (getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(request)
                settings.edit().putLong("update_download_id", updateDownloadId).apply()
                updateResult("نئی اپڈیٹ $tag دستیاب ہے۔ APK ڈاؤن لوڈ ہو رہی ہے۔")
            } catch (e: Exception) { updateResult(e.message ?: "اپڈیٹ چیک نہیں ہو سکی۔") }
            finally { connection?.disconnect() }
        }
    }
    private fun installDownloadedUpdate() {
        try {
            val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val id = settings.getLong("update_download_id", -1L)
            if (id < 0) { updateResult("پہلے نئی اپڈیٹ ڈاؤن لوڈ کریں۔"); return }
            val uri = manager.getUriForDownloadedFile(id) ?: run { updateResult("اپڈیٹ فائل ابھی تیار نہیں۔"); return }
            if (Build.VERSION.SDK_INT >= 26 && !packageManager.canRequestPackageInstalls()) {
                startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
                updateResult("Android Settings میں Install unknown apps کی اجازت دیں، پھر واپس آکر انسٹال کریں۔", true); return
            }
            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) { updateResult(e.message ?: "اپڈیٹ انسٹال نہیں ہو سکی۔", true) }
    }

    private fun requestGemini(prompt: String) {
        val key = readGeminiKey()
        if (key.isNullOrBlank()) {
            jsCallback("onGeminiError", JSONObject.quote("پہلے چینل/سیٹنگز میں Gemini API key محفوظ کریں۔"))
            return
        }
        thread(name = "SafwanGemini") {
            var connection: HttpURLConnection? = null
            try {
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent")
                connection = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 20000
                    readTimeout = 60000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("x-goog-api-key", key)
                }
                val body = JSONObject().put("contents", org.json.JSONArray().put(
                    JSONObject().put("parts", org.json.JSONArray().put(JSONObject().put("text", prompt)))
                )).put("generationConfig", JSONObject().put("temperature", 0.85).put("maxOutputTokens", 4096))
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val raw = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                if (code !in 200..299) {
                    val message = try { JSONObject(raw).optJSONObject("error")?.optString("message") } catch (_: Exception) { null }
                    throw IllegalStateException(message?.takeIf { it.isNotBlank() } ?: "Gemini request failed (HTTP $code).")
                }
                val response = JSONObject(raw)
                val text = response.optJSONArray("candidates")?.optJSONObject(0)
                    ?.optJSONObject("content")?.optJSONArray("parts")?.optJSONObject(0)?.optString("text")
                    ?: throw IllegalStateException("AI نے خالی جواب دیا۔ دوبارہ کوشش کریں۔")
                jsCallback("onGeminiStory", JSONObject.quote(text))
            } catch (e: Exception) {
                jsCallback("onGeminiError", JSONObject.quote(e.message ?: "AI story generation failed."))
            } finally { connection?.disconnect() }
        }
    }

    private val voiceBridge = object {
        @JavascriptInterface
        fun checkForUpdates() { checkForAppUpdate() }
        @JavascriptInterface
        fun installDownloadedUpdate() { runOnUiThread { installDownloadedUpdate() } }
        @JavascriptInterface
        fun hasDownloadedUpdate(): Boolean {
            val id = settings.getLong("update_download_id", -1L)
            if (id < 0) return false
            val manager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            return try { manager.query(DownloadManager.Query().setFilterById(id)).use { cursor -> cursor.moveToFirst() && cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) == DownloadManager.STATUS_SUCCESSFUL } } catch (_: Exception) { false }
        }
        @JavascriptInterface
        fun saveGeminiKey(key: String): Boolean = try { settings.edit().putString("gemini_api_key_enc", encryptGeminiKey(key.trim())).remove("gemini_api_key").apply(); true } catch (_: Exception) { false }
        @JavascriptInterface
        fun hasGeminiKey(): Boolean = !readGeminiKey().isNullOrBlank()
        @JavascriptInterface
        fun generateStory(prompt: String) { requestGemini(prompt) }
        @JavascriptInterface
        fun speak(text: String, language: String) {
            runOnUiThread {
                if (!ttsReady || text.isBlank()) return@runOnUiThread
                val locale = when (language) {
                    "hi" -> Locale("hi", "IN")
                    "ur" -> Locale("ur", "PK")
                    else -> Locale("en", "IN")
                }
                val result = tts?.setLanguage(locale)
                if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    jsCallback("onTtsError", JSONObject.quote(if (language == "hi") "Hindi voice is not installed on this phone. Install a Hindi text-to-speech voice in Android settings and try again." else "Urdu voice is not installed on this phone. Install an Urdu text-to-speech voice in Android settings and try again."))
                    return@runOnUiThread
                }
                var remaining = text
                var part = 0
                while (remaining.isNotEmpty()) {
                    var end = minOf(3500, remaining.length)
                    if (end < remaining.length) {
                        val boundary = remaining.lastIndexOf(' ', end)
                        if (boundary > 0) end = boundary
                    }
                    val chunk = remaining.substring(0, end).trim()
                    if (chunk.isNotEmpty()) {
                        tts?.speak(chunk, if (part == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "safwan-story-$part")
                        part++
                    }
                    remaining = remaining.substring(end).trimStart()
                }
            }
        }
        @JavascriptInterface
        fun stop() { runOnUiThread { tts?.stop() } }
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
        fun createVideo(title: String, script: String) {
            if (!videoBusy.compareAndSet(false, true)) {
                jsCallback("onVideoError", "\"A video is already being created.\"")
                return
            }
            thread(name = "SafwanVideoRender") {
                try {
                    val safeTitle = title.ifBlank { "SAFWAN KIDS Story" }.take(90)
                    val scenes = script.split(Regex("\\n\\s*\\n")).map { it.trim() }.filter { it.isNotBlank() }.take(12)
                    if (scenes.isEmpty()) throw IllegalArgumentException("Create a script first.")
                    val dir = File(getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: cacheDir, "SAFWAN-KIDS")
                    if (!dir.exists()) dir.mkdirs()
                    val temp = File(dir, "safwan_${System.currentTimeMillis()}.mp4")
                    val videoLanguage = when { script.any { it in '\u0600'..'\u06FF' } -> "ur"; script.any { it in '\u0900'..'\u097F' } -> "hi"; else -> "en" }
                    renderMp4(temp, safeTitle, scenes, videoLanguage)
                    val savedUri = copyToGallery(temp, safeTitle)
                    jsCallback("onVideoReady", "\"${savedUri}\"")
                } catch (e: Exception) {
                    jsCallback("onVideoError", "\"${(e.message ?: "Video creation failed").replace("\\", "\\\\").replace("\"", "\\\"")}\"")
                } finally {
                    videoBusy.set(false)
                }
            }
        }
    }

    private fun renderMp4(file: File, title: String, scenes: List<String>, language: String) {
        val recorder = MediaRecorder()
        var surface: android.view.Surface? = null
        try {
            recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            recorder.setVideoSize(720, 1280)
            recorder.setVideoFrameRate(15)
            recorder.setVideoEncodingBitRate(2_500_000)
            recorder.setOutputFile(file.absolutePath)
            recorder.prepare()
            surface = recorder.surface
            recorder.start()
            val total = scenes.size + 1
            val sceneSeconds = if (title.contains("Long Video", ignoreCase = true)) 12 else 4
            val frameMs = 1000L / 15L
            for (index in 0 until total) {
                val text = if (index == 0) title else scenes[index - 1]
                val duration = if (index == 0) 2 else sceneSeconds
                val frames = duration * 15
                for (frame in 0 until frames) {
                    val canvas = surface.lockCanvas(null)
                    try {
                        drawStoryFrame(canvas, text, index, frame, total, language)
                    } finally {
                        surface.unlockCanvasAndPost(canvas)
                    }
                    if (frame % 15 == 0) {
                        val elapsedSeconds = if (index == 0) frame / 15 else 2 + (index - 1) * sceneSeconds + frame / 15
                        jsCallback("onVideoProgress", "${(elapsedSeconds * 100 / (scenes.size * sceneSeconds + 2))}")
                    }
                    Thread.sleep(frameMs)
                }
            }
            recorder.stop()
        } finally {
            try { recorder.reset() } catch (_: Exception) {}
            recorder.release()
            surface?.release()
        }
    }

    private fun drawStoryFrame(c: Canvas, text: String, scene: Int, frame: Int, total: Int, language: String) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 720f, 1280f, intArrayOf(Color.rgb(31,42,92), Color.rgb(112,55,145), Color.rgb(226,91,151)), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, 720f, 1280f, p)
        p.shader = null
        p.color = Color.argb(45,255,255,255)
        for (i in 0..12) c.drawCircle(((i * 83 + frame * 2) % 760).toFloat(), ((i * 137 + 70) % 1250).toFloat(), 12f + (i % 3) * 8f, p)
        drawCharacter(c, 90f, 330f, Color.rgb(255,190,210), frame)
        drawCharacter(c, 270f, 310f, Color.rgb(112,215,236), frame + 3)
        drawCharacter(c, 450f, 310f, Color.rgb(255,214,112), frame + 6)
        drawCharacter(c, 630f, 330f, Color.rgb(153,224,170), frame + 9)
        p.color = Color.WHITE
        p.textAlign = Paint.Align.CENTER
        p.typeface = Typeface.create("sans-serif-rounded", Typeface.BOLD)
        p.textSize = 35f
        c.drawText("SAFWAN KIDS", 360f, 545f, p)
        p.color = Color.rgb(255,231,164)
        p.textSize = 24f
        c.drawText(if (language == "ur") "منظر ${scene + 1} / ${total}" else if (language == "hi") "दृश्य ${scene + 1} / ${total}" else "Scene ${scene + 1} / ${total}", 360f, 595f, p)
        p.color = Color.WHITE
        p.textSize = 31f
        p.typeface = Typeface.create("sans-serif", Typeface.BOLD)
        drawWrapped(c, text, 360f, 700f, 580f, 43f, p, 7)
        p.color = Color.argb(210,255,255,255)
        p.textSize = 19f
        p.typeface = Typeface.DEFAULT
        c.drawText(if (language == "ur") "ہانیہ • عمار خان • سفوان • زیدان" else if (language == "hi") "हानिया • अम्मार खान • सफवान • ज़ैदान" else "Hania • Ammar Khan • Safwan • Zaidan", 360f, 1190f, p)
    }

    private fun drawCharacter(c: Canvas, x: Float, y: Float, shirt: Int, frame: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val bob = if (frame % 30 < 15) 0f else 7f
        p.color = Color.rgb(255,220,185)
        c.drawCircle(x, y - 55f + bob, 48f, p)
        p.color = Color.rgb(65,42,35)
        c.drawArc(x - 50f, y - 112f + bob, x + 50f, y - 35f + bob, 180f, 180f, true, p)
        p.color = Color.WHITE
        c.drawCircle(x - 16f, y - 60f + bob, 7f, p)
        c.drawCircle(x + 16f, y - 60f + bob, 7f, p)
        p.color = Color.rgb(35,35,45)
        c.drawCircle(x - 16f, y - 60f + bob, 3f, p)
        c.drawCircle(x + 16f, y - 60f + bob, 3f, p)
        p.color = Color.rgb(235,105,120)
        c.drawArc(x - 13f, y - 47f + bob, x + 13f, y - 27f + bob, 0f, 180f, false, p)
        p.color = shirt
        c.drawRoundRect(x - 43f, y + bob, x + 43f, y + 125f + bob, 28f, 28f, p)
        p.color = Color.rgb(255,220,185)
        c.drawCircle(x - 48f, y + 38f + bob, 17f, p)
        c.drawCircle(x + 48f, y + 38f + bob, 17f, p)
    }

    private fun drawWrapped(c: Canvas, value: String, centerX: Float, startY: Float, maxWidth: Float, lineHeight: Float, paint: Paint, maxLines: Int) {
        val textPaint = TextPaint(paint)
        val layout = StaticLayout.Builder.obtain(value, 0, value.length, textPaint, maxWidth.toInt())
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
            .setIncludePad(false)
            .setLineSpacing(lineHeight * 0.08f, 1.0f)
            .setMaxLines(maxLines)
            .build()
        c.save()
        c.translate(centerX - maxWidth / 2f, startY - 28f)
        layout.draw(c)
        c.restore()
    }

    private fun copyToGallery(source: File, title: String): String {
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, source.name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/SAFWAN KIDS")
                put(MediaStore.Video.Media.TITLE, title)
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not save video to Gallery.")
            contentResolver.openOutputStream(uri)?.use { out -> FileInputStream(source).use { it.copyTo(out) } }
                ?: throw IllegalStateException("Could not write video to Gallery.")
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            contentResolver.update(uri, values, null, null)
            source.delete()
            return uri.toString()
        }
        MediaScannerConnection.scanFile(this, arrayOf(source.absolutePath), arrayOf("video/mp4"), null)
        return source.absolutePath
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        updateDownloadId = settings.getLong("update_download_id", -1L)
        val updateFilter = IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(updateReceiver, updateFilter, Context.RECEIVER_NOT_EXPORTED) else registerReceiver(updateReceiver, updateFilter)
        updateReceiverRegistered = true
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
        tts = TextToSpeech(this) { status -> ttsReady = status == TextToSpeech.SUCCESS }
        setContentView(web)
        if (savedInstanceState != null) web.restoreState(savedInstanceState)
        else web.loadUrl("file:///android_asset/index.html")
        if (Build.VERSION.SDK_INT >= 33) {
            systemBackCallback = OnBackInvokedCallback { handleSystemBack() }
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                systemBackCallback!!
            )
        }
    }
    @Deprecated("Deprecated in Android")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data?.data == null) {
            if (requestCode == requestExportBackup || requestCode == requestImportBackup) {
                pendingBackupJson = null
                jsCallback("onBackupCancelled", "true")
            }
            return
        }
        val uri = data.data!!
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

    override fun onDestroy() {
        if (updateReceiverRegistered) { try { unregisterReceiver(updateReceiver) } catch (_: Exception) {} }
        if (Build.VERSION.SDK_INT >= 33) systemBackCallback?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
        tts?.stop(); tts?.shutdown(); super.onDestroy()
    }
    override fun onSaveInstanceState(outState: Bundle) { web.saveState(outState); super.onSaveInstanceState(outState) }
    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        if (Build.VERSION.SDK_INT < 33) handleSystemBack() else super.onBackPressed()
    }
}
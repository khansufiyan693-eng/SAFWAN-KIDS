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
import android.speech.tts.UtteranceProgressListener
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
import javax.crypto.spec.SecretKeySpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.SecretKeyFactory
import java.security.SecureRandom
import java.util.zip.ZipOutputStream
import java.util.zip.ZipInputStream
import java.util.zip.ZipEntry
import java.io.ByteArrayOutputStream
import java.io.ByteArrayInputStream
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.graphics.Bitmap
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
import android.content.ContentUris
import android.media.MediaScannerConnection
import java.io.File
import java.io.FileInputStream
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.CipherOutputStream
import javax.crypto.CipherInputStream
import java.io.DataOutputStream
import java.io.DataInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.min
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.PI
import java.nio.ByteBuffer
import java.nio.ByteOrder

class MainActivity : Activity() {
    private val currentVersionName = "1.4.14"
    private lateinit var web: WebView
    private var tts: TextToSpeech? = null
    @Volatile private var ttsReady = false
    private var systemBackCallback: OnBackInvokedCallback? = null

    private fun handleSystemBack() {
        if (!::web.isInitialized || isFinishing) return
        web.evaluateJavascript("(window.SAFWAN_SYSTEM_BACK ? window.SAFWAN_SYSTEM_BACK() : false)") { result ->
            if (result != "true" && !isFinishing) finish()
        }
    }
    private val videoBusy = AtomicBoolean(false)
    private var pendingBackupJson: String? = null
    private var pendingBackupPassword: String? = null
    private var pendingImportPassword: String? = null
    private var updateDownloadId: Long = -1L
    private val requestInstallUpdate = 1403
    private val requestExportVideo = 7103
    @Volatile private var lastVideoFile: File? = null
    @Volatile private var lastVideoGalleryUri: Uri? = null
    private var pendingVideoExportFile: File? = null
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

    private fun deriveBackupKey(password: String, salt: ByteArray): ByteArray {
        if (password.length < 8) throw IllegalArgumentException("Backup password must contain at least 8 characters.")
        val spec = PBEKeySpec(password.toCharArray(), salt, 180000, 256)
        return try {
            try {
                SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            } catch (_: Exception) {
                val mac = Mac.getInstance("HmacSHA256")
                mac.init(SecretKeySpec(password.toByteArray(Charsets.UTF_8), "HmacSHA256"))
                val block = salt + byteArrayOf(0, 0, 0, 1)
                var u = mac.doFinal(block)
                val result = u.copyOf()
                for (round in 2..180000) {
                    u = mac.doFinal(u)
                    for (i in result.indices) result[i] = (result[i].toInt() xor u[i].toInt()).toByte()
                }
                result
            }
        } finally { spec.clearPassword() }
    }

    private fun encryptBackupSecret(secret: String, password: String): ByteArray {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(deriveBackupKey(password, salt), "AES"), GCMParameterSpec(128, iv))
        val encrypted = cipher.doFinal(secret.toByteArray(Charsets.UTF_8))
        return JSONObject().put("algorithm", "PBKDF2-HMAC-SHA256/AES-256-GCM")
            .put("iterations", 180000)
            .put("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
            .put("ciphertext", Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .toString().toByteArray(Charsets.UTF_8)
    }

    private fun decryptBackupSecret(raw: ByteArray, password: String): String {
        val obj = JSONObject(String(raw, Charsets.UTF_8))
        if (obj.optString("algorithm") != "PBKDF2-HMAC-SHA256/AES-256-GCM" || obj.optInt("iterations") != 180000) {
            throw IllegalStateException("Unsupported encrypted API-key backup format.")
        }
        val salt = Base64.decode(obj.getString("salt"), Base64.NO_WRAP)
        val iv = Base64.decode(obj.getString("iv"), Base64.NO_WRAP)
        val ciphertext = Base64.decode(obj.getString("ciphertext"), Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(deriveBackupKey(password, salt), "AES"), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }

    private fun backupMediaDirectory(): File =
        File(getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: filesDir, "SAFWAN-KIDS")

    private fun addGalleryVideosToBackup(zip: ZipOutputStream) {
        if (Build.VERSION.SDK_INT < 29) return
        val relativePath = Environment.DIRECTORY_MOVIES + "/SAFWAN KIDS/"
        val projection = arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME)
        contentResolver.query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, projection,
            MediaStore.Video.Media.RELATIVE_PATH + " = ?", arrayOf(relativePath),
            MediaStore.Video.Media.DATE_ADDED + " ASC")?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idColumn)
                val name = File(cursor.getString(nameColumn) ?: "video_$id.mp4").name
                val itemUri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                val input = contentResolver.openInputStream(itemUri) ?: continue
                zip.putNextEntry(ZipEntry("gallery/$name"))
                input.use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    private fun restoreGalleryVideo(zip: ZipInputStream, originalName: String) {
        val safeName = File(originalName).name.take(140).ifBlank { "restored_video.mp4" }
        if (Build.VERSION.SDK_INT >= 29) {
            val dot = safeName.lastIndexOf('.')
            val base = if (dot > 0) safeName.substring(0, dot) else safeName
            val ext = if (dot > 0) safeName.substring(dot) else ".mp4"
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, base + "_restored_" + System.currentTimeMillis() + ext)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/SAFWAN KIDS")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val targetUri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not restore a video to Gallery.")
            try {
                contentResolver.openOutputStream(targetUri)?.use { zip.copyTo(it) }
                    ?: throw IllegalStateException("Could not write restored Gallery video.")
                values.clear(); values.put(MediaStore.Video.Media.IS_PENDING, 0)
                contentResolver.update(targetUri, values, null, null)
            } catch (e: Exception) {
                contentResolver.delete(targetUri, null, null)
                throw e
            }
        } else {
            val root = backupMediaDirectory()
            if (!root.exists() && !root.mkdirs()) throw IllegalStateException("Could not prepare restored video folder.")
            val target = File(root, safeName).canonicalFile
            if (!target.path.startsWith(root.canonicalPath + File.separator)) throw IllegalStateException("Restored video path is invalid.")
            FileOutputStream(target).use { zip.copyTo(it) }
            MediaScannerConnection.scanFile(this, arrayOf(target.absolutePath), arrayOf("video/mp4"), null)
        }
    }

    private fun writeZipBackup(uri: Uri, json: String, password: String) {
        val root = backupMediaDirectory()
        val key = readGeminiKey()
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(deriveBackupKey(password, salt), "AES"), GCMParameterSpec(128, iv))
        contentResolver.openOutputStream(uri)?.use { output ->
            val header = DataOutputStream(output)
            header.write("SAFWANBK".toByteArray(Charsets.US_ASCII))
            header.write(salt); header.write(iv); header.flush()
            val encrypted = CipherOutputStream(header, cipher)
            ZipOutputStream(encrypted).use { zip ->
                fun putBytes(name: String, bytes: ByteArray) {
                    zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry()
                }
                putBytes("backup.json", json.toByteArray(Charsets.UTF_8))
                if (!key.isNullOrBlank()) putBytes("secrets/gemini.enc", encryptBackupSecret(key, password))
                if (root.exists()) root.walkTopDown().filter { it.isFile }.forEach { file ->
                    val relative = file.relativeTo(root).invariantSeparatorsPath
                    if (relative.isNotBlank() && !relative.startsWith("../")) {
                        zip.putNextEntry(ZipEntry("media/$relative"))
                        FileInputStream(file).use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                }
                addGalleryVideosToBackup(zip)
            }
        } ?: throw IllegalStateException("Could not create the backup archive.")
    }

    private fun restoreZipBackup(uri: Uri, password: String): Pair<String, String?> {
        var backupJson: String? = null
        var encryptedKey: ByteArray? = null
        var totalBytes = 0L
        var entryCount = 0
        val root = backupMediaDirectory()
        if (!root.exists() && !root.mkdirs()) throw IllegalStateException("Could not prepare media restore folder.")
        val archiveFile = File(cacheDir, "safwan_restore_${System.currentTimeMillis()}.zip")
        try {
            // Fully decrypt and authenticate the archive before extracting any user files.
            contentResolver.openInputStream(uri)?.use { raw ->
                val header = DataInputStream(raw)
                val magic = ByteArray(8); header.readFully(magic)
                if (String(magic, Charsets.US_ASCII) != "SAFWANBK") throw IllegalStateException("This is not a SAFWAN KIDS secure backup.")
                val salt = ByteArray(16); header.readFully(salt)
                val iv = ByteArray(12); header.readFully(iv)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(deriveBackupKey(password, salt), "AES"), GCMParameterSpec(128, iv))
                CipherInputStream(header, cipher).use { decrypted ->
                    FileOutputStream(archiveFile).use { decrypted.copyTo(it) }
                }
            } ?: throw IllegalStateException("Could not read the backup archive.")
            ZipInputStream(FileInputStream(archiveFile)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    entryCount++
                    if (entryCount > 10000) throw IllegalStateException("Backup contains too many files.")
                    val name = entry.name.replace('\\', '/')
                    if (name.startsWith("/") || name.split('/').any { it == ".." }) throw IllegalStateException("Backup contains an unsafe file path.")
                    when {
                        name == "backup.json" -> {
                            val bytes = zip.readBytes(); totalBytes += bytes.size
                            if (bytes.size > 50 * 1024 * 1024) throw IllegalStateException("Backup data file is too large.")
                            backupJson = String(bytes, Charsets.UTF_8)
                        }
                        name == "secrets/gemini.enc" -> {
                            val bytes = zip.readBytes()
                            if (bytes.size > 64 * 1024) throw IllegalStateException("Encrypted API-key file is too large.")
                            encryptedKey = bytes
                        }
                        name.startsWith("media/") && !entry.isDirectory -> {
                            val relative = name.removePrefix("media/")
                            if (relative.isBlank()) throw IllegalStateException("Invalid media filename.")
                            val target = File(root, relative).canonicalFile
                            if (!target.path.startsWith(root.canonicalPath + File.separator)) throw IllegalStateException("Backup media path is invalid.")
                            target.parentFile?.let { if (!it.exists() && !it.mkdirs()) throw IllegalStateException("Could not create media folder.") }
                            FileOutputStream(target).use { out ->
                                val buffer = ByteArray(32768)
                                while (true) {
                                    val count = zip.read(buffer); if (count < 0) break
                                    totalBytes += count
                                    if (totalBytes > 2L * 1024 * 1024 * 1024) throw IllegalStateException("Backup media exceeds the 2 GB restore limit.")
                                    out.write(buffer, 0, count)
                                }
                            }
                            if (target.extension.equals("mp4", true)) MediaScannerConnection.scanFile(this, arrayOf(target.absolutePath), arrayOf("video/mp4"), null)
                        }
                        name.startsWith("gallery/") && !entry.isDirectory -> {
                            val relative = name.removePrefix("gallery/")
                            if (relative.isBlank()) throw IllegalStateException("Invalid Gallery video filename.")
                            restoreGalleryVideo(zip, relative)
                        }
                    }
                    zip.closeEntry()
                }
            }
            val data = backupJson ?: throw IllegalStateException("This archive does not contain SAFWAN KIDS backup data.")
            val restoredKey = encryptedKey?.let { decryptBackupSecret(it, password) }
            return Pair(data, restoredKey)
        } finally {
            if (archiveFile.exists()) archiveFile.delete()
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
            val status = manager.query(DownloadManager.Query().setFilterById(id)).use { cursor ->
                if (!cursor.moveToFirst()) -1 else cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            }
            if (status != DownloadManager.STATUS_SUCCESSFUL) {
                updateResult("اپڈیٹ ڈاؤن لوڈ ابھی مکمل نہیں ہوئی۔ مکمل ہونے کے بعد دوبارہ انسٹال کریں۔", true); return
            }
            val uri = manager.getUriForDownloadedFile(id)
                ?: throw IllegalStateException("ڈاؤن لوڈ شدہ APK فائل دستیاب نہیں۔ دوبارہ اپڈیٹ ڈاؤن لوڈ کریں۔")
            if (Build.VERSION.SDK_INT >= 26 && !packageManager.canRequestPackageInstalls()) {
                startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
                updateResult("Install unknown apps کی اجازت دیں، پھر ایپ میں واپس آکر Install Update دبائیں۔", true)
                return
            }
            val installIntent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                putExtra(Intent.EXTRA_RETURN_RESULT, true)
            }
            startActivityForResult(installIntent, requestInstallUpdate)
        } catch (e: Exception) {
            updateResult(e.message ?: "اپڈیٹ انسٹال نہیں ہو سکی۔", true)
        }
    }

    private fun requestGemini(prompt: String) {
        val key = readGeminiKey()
        if (key.isNullOrBlank()) {
            jsCallback("onGeminiError", JSONObject.quote("پہلے چینل/سیٹنگز میں Gemini API key محفوظ کریں۔"))
            return
        }
        thread(name = "SafwanGemini") {
            var lastError = "AI story generation failed."
            val models = listOf("gemini-3.5-flash-lite", "gemini-3.8-flash")
            var completed = false
            for (model in models) {
                for (attempt in 0..2) {
                    var connection: HttpURLConnection? = null
                    try {
                        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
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
                            val apiMessage = try { JSONObject(raw).optJSONObject("error")?.optString("message") } catch (_: Exception) { null }
                            lastError = apiMessage?.takeIf { it.isNotBlank() } ?: "Gemini request failed (HTTP $code)."
                            val transient = code == 408 || code == 429 || code == 500 || code == 502 || code == 503 || code == 504
                            if (!transient) throw IllegalStateException(lastError)
                            if (attempt == 2) break
                        } else {
                            val response = JSONObject(raw)
                            val generated = response.optJSONArray("candidates")?.optJSONObject(0)
                                ?.optJSONObject("content")?.optJSONArray("parts")?.optJSONObject(0)?.optString("text")
                                ?: throw IllegalStateException("AI نے خالی جواب دیا۔ دوبارہ کوشش کریں۔")
                            if (generated.isBlank()) throw IllegalStateException("AI نے خالی جواب دیا۔ دوبارہ کوشش کریں۔")
                            jsCallback("onGeminiStory", JSONObject.quote(generated))
                            completed = true
                            break
                        }
                    } catch (e: Exception) {
                        lastError = e.message ?: "AI story generation failed."
                        val transient = e is java.net.SocketTimeoutException ||
                            e is java.net.ConnectException ||
                            e is java.io.InterruptedIOException ||
                            e is java.net.UnknownHostException ||
                            lastError.contains("high demand", true) ||
                            lastError.contains("overload", true)
                        if (!transient) {
                            jsCallback("onGeminiError", JSONObject.quote(lastError))
                            return@thread
                        }
                        if (attempt == 2 && model == models.last()) {
                            jsCallback("onGeminiError", JSONObject.quote("Gemini سروس اس وقت مصروف ہے۔ ایپ نے دوبارہ کوشش اور متبادل ماڈل بھی آزمایا، مگر جواب نہیں ملا۔ چند منٹ بعد دوبارہ کوشش کریں۔"))
                            return@thread
                        }
                    } finally {
                        connection?.disconnect()
                    }
                    if (!completed) {
                        try { Thread.sleep(1500L * (1L shl attempt)) } catch (_: InterruptedException) {
                            Thread.currentThread().interrupt()
                            jsCallback("onGeminiError", JSONObject.quote("AI درخواست منسوخ ہو گئی۔ دوبارہ کوشش کریں۔"))
                            return@thread
                        }
                    }
                }
                if (completed) break
            }
            if (!completed) jsCallback("onGeminiError", JSONObject.quote("Gemini کے دونوں ماڈل اس وقت دستیاب نہیں۔ کچھ دیر بعد دوبارہ کوشش کریں۔"))
        }
    }

    private fun extractCharacterDialogue(value: String): List<Pair<String, String>> {
        val linePattern = Regex(
            """^\s*(?:[-*•]\s*)?(?:\*{1,2})?(Hania|Ammar Khan|Safwan|Zaidan|ہانیہ|عمار خان|سفوان|زیدان|हानिया|अम्मार खान|सफवान|ज़ैदान)(?:\*{1,2})?\s*[:：]\s*(.+?)\s*$""",
            setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE)
        )
        return linePattern.findAll(value).mapNotNull { match ->
            val rawSpeaker = match.groupValues[1].trim()
            val speaker = when (rawSpeaker.lowercase()) {
                "ہانیہ", "हानिया" -> "Hania"
                "عمار خان", "अम्मार खान" -> "Ammar Khan"
                "سفوان", "सफवान" -> "Safwan"
                "زیدان", "ज़ैदान" -> "Zaidan"
                else -> rawSpeaker
            }
            val words = cleanNarrationText(match.groupValues[2]).trim()
            if (words.isBlank()) null else speaker to words
        }.toList()
    }

    private fun childPitch(speaker: String): Float = when (speaker.lowercase()) {
        "hania" -> 1.20f
        "ammar khan" -> 1.12f
        "safwan" -> 1.27f
        "zaidan" -> 1.16f
        else -> 1.18f
    }

    private fun cleanNarrationText(value: String): String {
        return value
            .replace(Regex("(?m)^\\s*(?:منظر|दृश्य|Scene)\\s*\\d+\\s*$"), "")
            .replace(Regex("(?m)^\\s*===OPTION\\s+\\d+===\\s*$"), "")
            .replace(Regex("[\\uD800-\\uDBFF][\\uDC00-\\uDFFF]"), " ")
            .replace(Regex("[ \\t]{2,}"), " ")
            .trim()
    }

    private fun configureNarrationVoice(engine: TextToSpeech, language: String): Int {
        val locale = when (language) {
            "hi" -> Locale("hi", "IN")
            "ur" -> Locale("ur", "PK")
            else -> Locale("en", "IN")
        }
        val languageResult = engine.setLanguage(locale)
        if (languageResult == TextToSpeech.LANG_MISSING_DATA || languageResult == TextToSpeech.LANG_NOT_SUPPORTED) return languageResult
        try {
            val candidates = engine.voices.orEmpty().filter { it.locale.language.equals(locale.language, true) }
            val preferred = candidates.sortedWith(
                compareByDescending<android.speech.tts.Voice> { it.locale.country.equals(locale.country, true) }
                    .thenByDescending { !it.isNetworkConnectionRequired }
                    .thenByDescending { it.quality }
                    .thenBy { it.latency }
            ).firstOrNull()
            if (preferred != null) engine.setVoice(preferred)
        } catch (_: Exception) { }
        engine.setSpeechRate(if (language == "ur" || language == "hi") 0.88f else 0.94f)
        engine.setPitch(1.02f)
        return languageResult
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
                val result = configureNarrationVoice(tts ?: return@runOnUiThread, language)
                if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    jsCallback("onTtsError", JSONObject.quote(if (language == "hi") "Hindi voice is not installed on this phone. Install a Hindi text-to-speech voice in Android settings and try again." else "Urdu voice is not installed on this phone. Install an Urdu text-to-speech voice in Android settings and try again."))
                    return@runOnUiThread
                }
                val lines = extractCharacterDialogue(text)
                if (lines.isEmpty()) {
                    jsCallback("onTtsError", JSONObject.quote("اسکرپٹ میں بچوں کے نام کے ساتھ الگ مکالمے موجود نہیں۔ پہلے Hania:, Ammar Khan:, Safwan: یا Zaidan: کے مکالمے بنائیں؛ راوی کی آواز استعمال نہیں کی جائے گی۔"))
                    return@runOnUiThread
                }
                var part = 0
                lines.forEach { (speaker, dialogue) ->
                    tts?.setPitch(childPitch(speaker))
                    tts?.setSpeechRate(if (language == "ur" || language == "hi") 0.91f else 0.96f)
                    var remaining = dialogue
                    while (remaining.isNotEmpty()) {
                        var end = minOf(900, remaining.length)
                        if (end < remaining.length) {
                            val boundary = listOf('۔', '؟', '!', '?', '.', '،', ',').map { remaining.lastIndexOf(it, end) }.maxOrNull() ?: -1
                            val space = remaining.lastIndexOf(' ', end)
                            end = if (boundary > 350) boundary + 1 else if (space > 0) space else end
                        }
                        val chunk = remaining.substring(0, end).trim()
                        if (chunk.isNotEmpty()) {
                            tts?.speak(chunk, if (part == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "safwan-child-$part")
                            part++
                        }
                        remaining = remaining.substring(end).trimStart()
                    }
                }
                configureNarrationVoice(tts ?: return@runOnUiThread, language)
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
        fun exportBackup(json: String, password: String) {
            runOnUiThread {
                try {
                    if (password.length < 8) throw IllegalArgumentException("Backup password must contain at least 8 characters.")
                    pendingBackupJson = json
                    pendingBackupPassword = password
                    val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "application/octet-stream"
                        putExtra(Intent.EXTRA_TITLE, "SAFWAN-KIDS-secure-backup.safwanbackup")
                    }
                    startActivityForResult(intent, requestExportBackup)
                } catch (e: Exception) {
                    pendingBackupJson = null; pendingBackupPassword = null
                    jsCallback("onBackupError", JSONObject.quote(e.message ?: "Could not open save dialog."))
                }
            }
        }
        @JavascriptInterface
        fun importBackup(password: String) {
            runOnUiThread {
                try {
                    if (password.length < 8) throw IllegalArgumentException("Enter the same backup password (at least 8 characters).")
                    pendingImportPassword = password
                    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "*/*"
                        putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/zip", "application/json", "application/octet-stream"))
                    }
                    startActivityForResult(intent, requestImportBackup)
                } catch (e: Exception) {
                    pendingImportPassword = null
                    jsCallback("onBackupError", JSONObject.quote(e.message ?: "Could not open file picker."))
                }
            }
        }
        @JavascriptInterface
        fun shareLastVideo() {
            runOnUiThread {
                try {
                    val uri = lastVideoGalleryUri ?: throw IllegalStateException("پہلے ویڈیو بنائیں۔")
                    if (uri.scheme != "content") throw IllegalStateException("اس Android ورژن پر Share دستیاب نہیں؛ ویڈیو Gallery سے شیئر کریں۔")
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "video/mp4"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        clipData = ClipData.newUri(contentResolver, "SAFWAN KIDS video", uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(Intent.createChooser(intent, "Share SAFWAN KIDS video"))
                } catch (e: Exception) {
                    jsCallback("onVideoActionError", JSONObject.quote(e.message ?: "ویڈیو شیئر نہیں ہو سکی۔"))
                }
            }
        }
        @JavascriptInterface
        fun downloadLastVideo() {
            runOnUiThread {
                try {
                    val source = lastVideoFile?.takeIf { it.exists() } ?: throw IllegalStateException("پہلے ویڈیو بنائیں۔")
                    pendingVideoExportFile = source
                    val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "video/mp4"
                        putExtra(Intent.EXTRA_TITLE, source.name)
                    }
                    startActivityForResult(intent, requestExportVideo)
                } catch (e: Exception) {
                    pendingVideoExportFile = null
                    jsCallback("onVideoActionError", JSONObject.quote(e.message ?: "ویڈیو ڈاؤن لوڈ نہیں ہو سکی۔"))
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
                    if (!dir.exists() && !dir.mkdirs()) throw IllegalStateException("ویڈیو محفوظ کرنے کے لیے فون میں فولڈر نہیں بن سکا۔")
                    val temp = File(dir, "safwan_${System.currentTimeMillis()}.mp4")
                    val videoLanguage = when { script.any { it in '\u0600'..'\u06FF' } -> "ur"; script.any { it in '\u0900'..'\u097F' } -> "hi"; else -> "en" }
                    try {
                        renderMp4(temp, safeTitle, scenes, videoLanguage)
                        verifyRenderedMp4(temp, safeTitle)
                    } catch (e: Exception) {
                        if (temp.exists()) temp.delete()
                        throw e
                    }
                    val galleryUri = copyToGallery(temp, safeTitle)
                    lastVideoFile = temp
                    lastVideoGalleryUri = galleryUri
                    videoBusy.set(false)
                    val playbackUri = Uri.fromFile(temp).toString()
                    val payload = JSONObject()
                        .put("playbackUri", playbackUri)
                        .put("galleryUri", galleryUri?.toString() ?: "")
                        .put("title", safeTitle)
                    jsCallback("onVideoReady", payload.toString())
                } catch (e: Exception) {
                    videoBusy.set(false)
                    jsCallback("onVideoError", "\"${(e.message ?: "Video creation failed").replace("\\", "\\\\").replace("\"", "\\\"")}\"")
                } finally {
                    videoBusy.set(false)
                }
            }
        }
    }


    private data class EncodedAudioSample(val bytes: ByteArray, val ptsUs: Long, val flags: Int)
    private data class EncodedNarration(val format: MediaFormat, val samples: List<EncodedAudioSample>, val durationUs: Long)

    private data class PcmWav(val sampleRate: Int, val channels: Int, val bitsPerSample: Int, val audioFormat: Int, val pcm: ByteArray)

    private fun splitNarrationText(value: String, maxChars: Int = 2200): List<String> {
        val source = value.trim()
        if (source.isEmpty()) return emptyList()
        val chunks = ArrayList<String>()
        var start = 0
        while (start < source.length) {
            var end = minOf(start + maxChars, source.length)
            if (end < source.length) {
                val boundary = source.lastIndexOf(' ', end)
                if (boundary > start + maxChars / 2) end = boundary
            }
            val part = source.substring(start, end).trim()
            if (part.isNotEmpty()) chunks.add(part)
            start = end
            while (start < source.length && source[start].isWhitespace()) start++
        }
        return chunks
    }

    private fun readPcmWav(file: File): PcmWav {
        val bytes = file.readBytes()
        if (bytes.size < 44 || String(bytes, 0, 4, Charsets.US_ASCII) != "RIFF" ||
            String(bytes, 8, 4, Charsets.US_ASCII) != "WAVE") {
            throw IllegalStateException("Android TTS returned an invalid WAV audio file.")
        }
        val header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var offset = 12
        var format = 0
        var channels = 0
        var sampleRate = 0
        var bits = 0
        var pcmOffset = -1
        var pcmSize = 0
        while (offset + 8 <= bytes.size) {
            val name = String(bytes, offset, 4, Charsets.US_ASCII)
            val size = header.getInt(offset + 4).coerceAtLeast(0)
            val dataStart = offset + 8
            if (dataStart.toLong() + size.toLong() > bytes.size.toLong()) break
            if (name == "fmt " && size >= 16) {
                format = header.getShort(dataStart).toInt() and 0xffff
                channels = header.getShort(dataStart + 2).toInt() and 0xffff
                sampleRate = header.getInt(dataStart + 4)
                bits = header.getShort(dataStart + 14).toInt() and 0xffff
            } else if (name == "data") {
                pcmOffset = dataStart
                pcmSize = size
                break
            }
            offset = dataStart + size + (size and 1)
        }
        if (format != 1 || channels !in 1..2 || sampleRate !in 8000..48000 || bits != 16 || pcmOffset < 0 || pcmSize <= 0) {
            throw IllegalStateException("The installed voice returned an unsupported audio format. Please update or install the phone's offline speech voice.")
        }
        return PcmWav(sampleRate, channels, bits, format, bytes.copyOfRange(pcmOffset, pcmOffset + pcmSize))
    }

    private fun writeCombinedWav(output: File, wavs: List<PcmWav>) {
        if (wavs.isEmpty()) throw IllegalStateException("No narration audio was generated.")
        val first = wavs.first()
        if (wavs.any { it.sampleRate != first.sampleRate || it.channels != first.channels || it.bitsPerSample != first.bitsPerSample || it.audioFormat != first.audioFormat }) {
            throw IllegalStateException("The phone changed speech audio format while generating narration. Please use one installed voice.")
        }
        val totalSize = wavs.sumOf { it.pcm.size }
        if (totalSize <= 0) throw IllegalStateException("Narration audio is empty.")
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt(36 + totalSize)
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16)
        header.putShort(1.toShort())
        header.putShort(first.channels.toShort())
        header.putInt(first.sampleRate)
        header.putInt(first.sampleRate * first.channels * 2)
        header.putShort((first.channels * 2).toShort())
        header.putShort(16.toShort())
        header.put("data".toByteArray(Charsets.US_ASCII))
        header.putInt(totalSize)
        FileOutputStream(output).use { stream ->
            stream.write(header.array())
            wavs.forEach { stream.write(it.pcm) }
            stream.fd.sync()
        }
    }

    private fun synthesizeNarrationWav(text: String, language: String, output: File) {
        val readyDeadline = System.currentTimeMillis() + 15000L
        while (!ttsReady && System.currentTimeMillis() < readyDeadline) Thread.sleep(100)
        if (!ttsReady) throw IllegalStateException("Android text-to-speech is still starting. Please try again.")
        val engine = tts ?: throw IllegalStateException("Android text-to-speech is not available.")
        val locale = when (language) {
            "ur" -> Locale("ur", "PK")
            "hi" -> Locale("hi", "IN")
            else -> Locale("en", "IN")
        }
        val languageResult = configureNarrationVoice(engine, language)
        if (languageResult == TextToSpeech.LANG_MISSING_DATA || languageResult == TextToSpeech.LANG_NOT_SUPPORTED) {
            throw IllegalStateException(if (language == "hi") "Hindi voice is not installed. Install a Hindi voice in Android text-to-speech settings."
                else if (language == "ur") "Urdu voice is not installed. Install an Urdu voice in Android text-to-speech settings."
                else "English voice is not installed.")
        }

        val dialogue = extractCharacterDialogue(text)
        if (dialogue.isEmpty()) throw IllegalStateException("اسکرپٹ میں بچوں کے الگ مکالمے نہیں ملے۔ راوی کی آواز کے بجائے Hania:, Ammar Khan:, Safwan: یا Zaidan: کے نام سے مکالمے لکھیں۔")
        val parts = dialogue.flatMap { (speaker, words) -> splitNarrationText(words).map { speaker to it } }
        val wavParts = ArrayList<PcmWav>()
        val tempFiles = ArrayList<File>()
        try {
            parts.forEachIndexed { index, part ->
                val speaker = part.first
                val spokenPart = part.second
                val partFile = File(cacheDir, "safwan_voice_${System.currentTimeMillis()}_${index}.wav")
                tempFiles.add(partFile)
                val completed = CountDownLatch(1)
                var failure: String? = null
                val utteranceId = "safwan-video-${System.currentTimeMillis()}-${index}"
                runOnUiThread {
                    try {
                        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(id: String?) {}
                            override fun onDone(id: String?) { if (id == utteranceId) completed.countDown() }
                            @Deprecated("Deprecated in Java")
                            override fun onError(id: String?) {
                                if (id == utteranceId) {
                                    failure = "Narration synthesis failed. Check that the selected voice is installed and available offline."
                                    completed.countDown()
                                }
                            }
                            override fun onError(id: String?, errorCode: Int) {
                                if (id == utteranceId) {
                                    failure = "Narration synthesis failed (code $errorCode). Check/update the installed ${language.uppercase()} speech voice, then try again."
                                    completed.countDown()
                                }
                            }
                        })
                        engine.setPitch(childPitch(speaker))
                        engine.setSpeechRate(if (language == "ur" || language == "hi") 0.91f else 0.96f)
                        val result = engine.synthesizeToFile(spokenPart, Bundle(), partFile, utteranceId)
                        if (result != TextToSpeech.SUCCESS) {
                            failure = "Android could not start narration audio generation."
                            completed.countDown()
                        }
                    } catch (e: Exception) {
                        failure = e.message ?: "Narration could not be generated."
                        completed.countDown()
                    }
                }
                if (!completed.await(90, TimeUnit.SECONDS)) throw IllegalStateException("Narration took too long. Please try again.")
                failure?.let { throw IllegalStateException(it) }
                if (!partFile.exists() || partFile.length() < 48) throw IllegalStateException("The speech engine did not create narration audio.")
                wavParts.add(readPcmWav(partFile))
            }
            writeCombinedWav(output, wavParts)
        } finally {
            tempFiles.forEach { if (it.exists()) it.delete() }
        }
    }


    private fun addOriginalMusicBed(wavFile: File) {
        val wav = wavFile.readBytes()
        if (wav.size < 44 || String(wav, 0, 4, Charsets.US_ASCII) != "RIFF") {
            throw IllegalStateException("Narration WAV could not be prepared for background music.")
        }
        val header = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        var offset = 12
        var channels = 0
        var sampleRate = 0
        var bitsPerSample = 0
        var dataOffset = -1
        var dataLength = 0
        while (offset + 8 <= wav.size) {
            val name = String(wav, offset, 4, Charsets.US_ASCII)
            val size = header.getInt(offset + 4).coerceAtLeast(0)
            val start = offset + 8
            if (start + size > wav.size) break
            if (name == "fmt " && size >= 16) {
                channels = header.getShort(start + 2).toInt() and 0xffff
                sampleRate = header.getInt(start + 4)
                bitsPerSample = header.getShort(start + 14).toInt() and 0xffff
            } else if (name == "data") {
                dataOffset = start
                dataLength = size
                break
            }
            offset = start + size + (size and 1)
        }
        if (channels !in 1..2 || sampleRate <= 0 || bitsPerSample != 16 || dataOffset < 0) {
            throw IllegalStateException("This phone returned an unsupported narration WAV format.")
        }
        val melody = doubleArrayOf(523.25, 587.33, 659.25, 783.99, 880.00, 783.99, 659.25, 587.33)
        val bass = doubleArrayOf(130.81, 146.83, 164.81, 146.83)
        val frameCount = dataLength / (2 * channels)
        for (frame in 0 until frameCount) {
            val time = frame.toDouble() / sampleRate.toDouble()
            val melodyIndex = ((time / 0.55).toInt() % melody.size)
            val localBeat = time % 0.55
            val attack = min(1.0, localBeat / 0.025)
            val decay = exp(-localBeat * 3.2)
            val frequency = melody[melodyIndex]
            val pluck = (sin(2.0 * PI * frequency * time) + 0.22 * sin(4.0 * PI * frequency * time)) * 720.0 * attack * decay
            val chordRoot = bass[((time / 2.2).toInt() % bass.size)]
            val pad = (sin(2.0 * PI * chordRoot * time) + 0.55 * sin(2.0 * PI * chordRoot * 1.5 * time)) * 180.0
            val music = (pluck + pad).toInt()
            for (channel in 0 until channels) {
                val index = dataOffset + (frame * channels + channel) * 2
                val raw = (wav[index].toInt() and 0xff) or ((wav[index + 1].toInt() and 0xff) shl 8)
                val original = if (raw >= 32768) raw - 65536 else raw
                val mixed = (original + music).coerceIn(-32768, 32767)
                wav[index] = mixed.toByte()
                wav[index + 1] = (mixed shr 8).toByte()
            }
        }
        wavFile.writeBytes(wav)
    }

    private fun encodeNarrationAac(wavFile: File): EncodedNarration {
        val wav = wavFile.readBytes()
        if (wav.size < 44 || String(wav, 0, 4, Charsets.US_ASCII) != "RIFF" || String(wav, 8, 4, Charsets.US_ASCII) != "WAVE") {
            throw IllegalStateException("Android returned an unsupported narration audio format.")
        }
        val header = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        var offset = 12
        var channels = 0
        var sampleRate = 0
        var bitsPerSample = 0
        var audioFormat = 0
        var pcmOffset = -1
        var pcmLength = 0
        while (offset + 8 <= wav.size) {
            val chunkName = String(wav, offset, 4, Charsets.US_ASCII)
            val chunkSize = header.getInt(offset + 4).coerceAtLeast(0)
            val dataStart = offset + 8
            if (dataStart + chunkSize > wav.size) break
            if (chunkName == "fmt " && chunkSize >= 16) {
                audioFormat = header.getShort(dataStart).toInt() and 0xffff
                channels = header.getShort(dataStart + 2).toInt() and 0xffff
                sampleRate = header.getInt(dataStart + 4)
                bitsPerSample = header.getShort(dataStart + 14).toInt() and 0xffff
            } else if (chunkName == "data") {
                pcmOffset = dataStart
                pcmLength = chunkSize
                break
            }
            offset = dataStart + chunkSize + (chunkSize and 1)
        }
        if (audioFormat != 1 || bitsPerSample != 16 || channels !in 1..2 || sampleRate !in 8000..48000 || pcmOffset < 0 || pcmLength <= 0) {
            throw IllegalStateException("Narration audio must be 16-bit PCM; this phone's TTS engine returned an unsupported format.")
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 96000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val samples = ArrayList<EncodedAudioSample>()
        var outputFormat: MediaFormat? = null
        var inputOffset = 0
        var inputEnded = false
        var outputEnded = false
        val info = MediaCodec.BufferInfo()
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            while (!outputEnded) {
                if (!inputEnded) {
                    val inputIndex = codec.dequeueInputBuffer(10_000)
                    if (inputIndex >= 0) {
                        val input = codec.getInputBuffer(inputIndex) ?: throw IllegalStateException("AAC encoder input buffer is unavailable.")
                        input.clear()
                        val remaining = pcmLength - inputOffset
                        if (remaining <= 0) {
                            codec.queueInputBuffer(inputIndex, 0, 0, (pcmLength.toLong() * 1_000_000L) / (sampleRate.toLong() * channels * 2L), MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputEnded = true
                        } else {
                            val count = minOf(remaining, input.remaining())
                            input.put(wav, pcmOffset + inputOffset, count)
                            val pts = (inputOffset.toLong() * 1_000_000L) / (sampleRate.toLong() * channels * 2L)
                            codec.queueInputBuffer(inputIndex, 0, count, pts, 0)
                            inputOffset += count
                        }
                    }
                }
                val outputIndex = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {}
                    outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> outputFormat = codec.outputFormat
                    outputIndex >= 0 -> {
                        val output = codec.getOutputBuffer(outputIndex) ?: throw IllegalStateException("AAC encoder returned an empty buffer.")
                        if (info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            val bytes = ByteArray(info.size)
                            output.position(info.offset)
                            output.limit(info.offset + info.size)
                            output.get(bytes)
                            samples.add(EncodedAudioSample(bytes, info.presentationTimeUs, 0))
                        }
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputEnded = true
                        codec.releaseOutputBuffer(outputIndex, false)
                    }
                }
            }
        } finally {
            try { codec.stop() } catch (_: Exception) {}
            codec.release()
        }
        val finalFormat = outputFormat ?: throw IllegalStateException("AAC encoder did not provide an output format.")
        if (samples.isEmpty()) throw IllegalStateException("Narration could not be encoded.")
        return EncodedNarration(finalFormat, samples, samples.last().ptsUs)
    }

    private fun renderMp4(file: File, title: String, scenes: List<String>, language: String) {
        val narrationWav = File(cacheDir, "safwan_narration_${System.currentTimeMillis()}.wav")
        val narration = try {
            synthesizeNarrationWav(cleanNarrationText(scenes.joinToString("\n\n")), language, narrationWav)
            addOriginalMusicBed(narrationWav)
            encodeNarrationAac(narrationWav)
        } finally {
            if (narrationWav.exists()) narrationWav.delete()
        }
        val isLongVideo = title.contains("Long Video", ignoreCase = true)
        val width = if (isLongVideo) 1280 else 720
        val height = if (isLongVideo) 720 else 1280
        val fps = 15
        val bitRate = 2_500_000
        val mime = MediaFormat.MIMETYPE_VIDEO_AVC
        val codecInfo = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.firstOrNull { info ->
            if (!info.isEncoder || info.supportedTypes.none { it.equals(mime, true) }) return@firstOrNull false
            val caps = info.getCapabilitiesForType(mime)
            val videoCaps = caps.videoCapabilities
            caps.colorFormats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar) &&
                videoCaps.areSizeAndRateSupported(width, height, fps.toDouble())
        } ?: throw IllegalStateException("اس فون کا H.264 encoder منتخب ویڈیو سائز یا رفتار کو سپورٹ نہیں کرتا۔")
        val codec = MediaCodec.createByCodecName(codecInfo.name)
        val format = MediaFormat.createVideoFormat(mime, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar)
            setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
        }
        val muxer = MediaMuxer(file.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var muxerStarted = false
        var trackIndex = -1
        var audioTrackIndex = -1
        var encoderEos = false
        val info = MediaCodec.BufferInfo()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val renderer = Safwan3DRenderer(width, height)
        val total = scenes.size + 1
        val sceneSeconds = if (title.contains("Long Video", ignoreCase = true)) 12 else 4
        val silentFrameCount = (2 + scenes.size * sceneSeconds) * fps
        val narratedFrameCount = ((narration.durationUs + 1_000_000L) * fps / 1_000_000L).toInt()
        val frameCount = maxOf(silentFrameCount, narratedFrameCount)
        fun drain(endOfStream: Boolean) {
            var idleCount = 0
            while (true) {
                val outputIndex = codec.dequeueOutputBuffer(info, if (endOfStream) 10_000 else 0)
                when {
                    outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (!endOfStream || ++idleCount > 100) return
                    }
                    outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (muxerStarted) throw IllegalStateException("Encoder output format changed unexpectedly.")
                        trackIndex = muxer.addTrack(codec.outputFormat)
                        audioTrackIndex = muxer.addTrack(narration.format)
                        muxer.start()
                        muxerStarted = true
                    }
                    outputIndex >= 0 -> {
                        val output = codec.getOutputBuffer(outputIndex)
                            ?: throw IllegalStateException("Video encoder returned an empty output buffer.")
                        if (info.size > 0 && muxerStarted && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            output.position(info.offset)
                            output.limit(info.offset + info.size)
                            muxer.writeSampleData(trackIndex, output, info)
                        }
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) encoderEos = true
                        codec.releaseOutputBuffer(outputIndex, false)
                        if (encoderEos) return
                    }
                }
            }
        }
        fun acquireInputBuffer(): Int {
            val deadline = System.currentTimeMillis() + 15_000L
            while (System.currentTimeMillis() < deadline) {
                val index = codec.dequeueInputBuffer(250_000)
                if (index >= 0) return index
                drain(false)
            }
            throw IllegalStateException("ویڈیو encoder نے 15 سیکنڈ میں اگلا فریم تیار نہیں کیا۔ فون میں جگہ خالی کرکے دوبارہ کوشش کریں۔")
        }
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            for (frameNumber in 0 until frameCount) {
                val seconds = frameNumber / fps
                val sceneIndex = if (seconds < 2) 0 else min(scenes.size, 1 + (seconds - 2) / sceneSeconds)
                val localFrame = if (sceneIndex == 0) frameNumber else ((seconds - 2) % sceneSeconds) * fps + frameNumber % fps
                val frameText = if (sceneIndex == 0) title else scenes[sceneIndex - 1]
                drawStoryFrame(canvas, renderer, frameText, sceneIndex, localFrame, total, language)
                val inputIndex = acquireInputBuffer()
                val input = codec.getInputBuffer(inputIndex)
                    ?: throw IllegalStateException("Video encoder input buffer is unavailable.")
                input.clear()
                val yuv = bitmapToNv12(bitmap)
                if (yuv.size > input.remaining()) throw IllegalStateException("Rendered frame exceeds the encoder input buffer.")
                input.put(yuv)
                codec.queueInputBuffer(inputIndex, 0, yuv.size, frameNumber * 1_000_000L / fps, 0)
                drain(false)
                if (frameNumber % fps == 0) jsCallback("onVideoProgress", "${(frameNumber * 100 / frameCount)}")
            }
            val eosInput = acquireInputBuffer()
            codec.queueInputBuffer(eosInput, 0, 0, frameCount * 1_000_000L / fps, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            drain(true)
            if (!muxerStarted || audioTrackIndex < 0) throw IllegalStateException("The video or narration encoder did not produce an MP4 track.")
            val audioInfo = MediaCodec.BufferInfo()
            for (sample in narration.samples) {
                val audioBuffer = ByteBuffer.wrap(sample.bytes)
                audioInfo.set(0, sample.bytes.size, sample.ptsUs, sample.flags)
                muxer.writeSampleData(audioTrackIndex, audioBuffer, audioInfo)
            }
        } finally {
            try { renderer.close() } catch (_: Exception) {}
            try { bitmap.recycle() } catch (_: Exception) {}
            try { codec.stop() } catch (_: Exception) {}
            codec.release()
            if (muxerStarted) try { muxer.stop() } catch (_: Exception) {}
            muxer.release()
        }
    }

    private fun bitmapToNv12(bitmap: Bitmap): ByteArray {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val output = ByteArray(width * height * 3 / 2)
        var yIndex = 0
        var uvIndex = width * height
        for (row in 0 until height) {
            for (col in 0 until width) {
                val color = pixels[row * width + col]
                val red = (color shr 16) and 0xff
                val green = (color shr 8) and 0xff
                val blue = color and 0xff
                val y = ((66 * red + 129 * green + 25 * blue + 128) shr 8) + 16
                output[yIndex++] = y.coerceIn(0, 255).toByte()
                if (row % 2 == 0 && col % 2 == 0) {
                    val u = ((-38 * red - 74 * green + 112 * blue + 128) shr 8) + 128
                    val v = ((112 * red - 94 * green - 18 * blue + 128) shr 8) + 128
                    output[uvIndex++] = u.coerceIn(0, 255).toByte()
                    output[uvIndex++] = v.coerceIn(0, 255).toByte()
                }
            }
        }
        return output
    }

    private fun drawStoryFrame(c: Canvas, renderer: Safwan3DRenderer, text: String, scene: Int, frame: Int, total: Int, language: String) {
        // Render the animated 3D world first; captions are composited on top for correct Urdu/Hindi script shaping.
        val w = c.width.toFloat()
        val h = c.height.toFloat()
        val scale = minOf(w / 720f, h / 1280f)
        c.drawBitmap(renderer.renderFrame(scene, frame, text), 0, c.width, 0, 0, c.width, c.height, false, null)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = Color.WHITE
        p.textAlign = Paint.Align.CENTER
        p.typeface = Typeface.create("sans-serif-rounded", Typeface.BOLD)
        p.textSize = 35f * scale
        p.setShadowLayer(5f * scale, 1f, 2f, Color.DKGRAY)
        c.drawText("SAFWAN KIDS", w / 2f, h * 0.075f, p)
        p.color = Color.rgb(255,231,164)
        p.textSize = 24f * scale
        c.drawText(if (language == "ur") "منظر ${scene + 1} / ${total}" else if (language == "hi") "दृश्य ${scene + 1} / ${total}" else "Scene ${scene + 1} / ${total}", w / 2f, h * 0.115f, p)
        p.color = Color.WHITE
        p.textSize = (if (h > w) 30f else 24f) * scale
        p.typeface = Typeface.create("sans-serif", Typeface.BOLD)
        drawWrapped(c, text, w / 2f, h * (if (h > w) 0.76f else 0.77f), w * 0.84f, 42f * scale, p, if (h > w) 5 else 3)
        p.color = Color.argb(230,255,255,255)
        p.textSize = 19f * scale
        p.typeface = Typeface.DEFAULT
        c.drawText(if (language == "ur") "ہانیہ • عمار خان • سفوان • زیدان" else if (language == "hi") "हानिया • अम्मार खान • सफवान • ज़ैदान" else "Hania • Ammar Khan • Safwan • Zaidan", w / 2f, h * 0.96f, p)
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

    private fun verifyRenderedMp4(file: File, title: String) {
        if (!file.exists() || file.length() < 32_768L) {
            throw IllegalStateException("MP4 فائل مکمل نہیں بنی یا خالی ہے۔ دوبارہ ویڈیو بنائیں۔")
        }
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            var videoTrack = -1
            var audioTrack = -1
            var videoDuration = 0L
            var audioDuration = 0L
            var videoWidth = 0
            var videoHeight = 0
            for (index in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/") && videoTrack < 0) {
                    videoTrack = index
                    videoWidth = format.getInteger(MediaFormat.KEY_WIDTH)
                    videoHeight = format.getInteger(MediaFormat.KEY_HEIGHT)
                    videoDuration = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
                } else if (mime.startsWith("audio/") && audioTrack < 0) {
                    audioTrack = index
                    audioDuration = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
                }
            }
            if (videoTrack < 0) throw IllegalStateException("MP4 میں ویڈیو ٹریک موجود نہیں۔")
            if (audioTrack < 0) throw IllegalStateException("MP4 میں آواز کا ٹریک موجود نہیں۔")
            if (videoWidth < 640 || videoHeight < 360) throw IllegalStateException("ویڈیو کا ریزولوشن مطلوبہ HD معیار سے کم ہے۔")
            if (videoDuration <= 0L || audioDuration <= 0L) throw IllegalStateException("ویڈیو یا آواز کا دورانیہ درست نہیں۔")
            val videoBuffer = ByteBuffer.allocate(1024 * 1024)
            extractor.selectTrack(videoTrack)
            if (extractor.readSampleData(videoBuffer, 0) <= 0 || extractor.sampleTime < 0L) {
                throw IllegalStateException("MP4 میں چلنے والا ویڈیو فریم موجود نہیں۔")
            }
            extractor.unselectTrack(videoTrack)
            extractor.seekTo(0L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            extractor.selectTrack(audioTrack)
            val audioBuffer = ByteBuffer.allocate(256 * 1024)
            if (extractor.readSampleData(audioBuffer, 0) <= 0 || extractor.sampleTime < 0L) {
                throw IllegalStateException("MP4 میں چلنے والا آڈیو نمونہ موجود نہیں۔")
            }
            val durationDifference = kotlin.math.abs(videoDuration - audioDuration)
            if (durationDifference > 3_000_000L) {
                throw IllegalStateException("ویڈیو اور آواز کے دورانیے میں تین سیکنڈ سے زیادہ فرق ہے۔")
            }
        } catch (e: Exception) {
            if (e is IllegalStateException) throw e
            throw IllegalStateException("تیار شدہ MP4 کی جانچ ناکام ہوئی: ${e.message ?: "نامعلوم خرابی"}")
        } finally {
            extractor.release()
        }
    }

    private fun copyToGallery(source: File, title: String): Uri? {
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, source.name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/SAFWAN KIDS")
                put(MediaStore.Video.Media.TITLE, title)
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not save video to Gallery.")
            try {
                contentResolver.openOutputStream(uri)?.use { out -> FileInputStream(source).use { it.copyTo(out) } }
                    ?: throw IllegalStateException("Could not write video to Gallery.")
                val published = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                contentResolver.update(uri, published, null, null)
                return uri
            } catch (e: Exception) {
                contentResolver.delete(uri, null, null)
                throw e
            }
        }
        MediaScannerConnection.scanFile(this, arrayOf(source.absolutePath), arrayOf("video/mp4"), null)
        return Uri.fromFile(source)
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
        web.settings.allowContentAccess = true
        web.settings.allowFileAccessFromFileURLs = true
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
        if (requestCode == requestInstallUpdate) {
            if (resultCode == RESULT_OK) {
                updateResult("اپڈیٹ انسٹال ہو گئی ہے۔ ایپ کھولی جا رہی ہے۔")
                val launch = packageManager.getLaunchIntentForPackage(packageName)
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    startActivity(launch)
                }
            } else {
                updateResult("انسٹالیشن مکمل نہیں ہوئی یا منسوخ ہوگئی۔ APK کی اجازت اور ورژن چیک کرکے دوبارہ کوشش کریں۔", true)
            }
            return
        }
        if (resultCode != RESULT_OK || data?.data == null) {
            if (requestCode == requestExportVideo) {
                pendingVideoExportFile = null
                jsCallback("onVideoDownloadResult", JSONObject.quote("ویڈیو محفوظ کرنے کا عمل منسوخ ہوگیا۔"))
                return
            }
            if (requestCode == requestExportBackup || requestCode == requestImportBackup) {
                pendingBackupJson = null; pendingBackupPassword = null; pendingImportPassword = null
                jsCallback("onBackupCancelled", "true")
            }
            return
        }
        val uri = data.data!!
        try {
            when (requestCode) {
                requestExportVideo -> {
                    val source = pendingVideoExportFile?.takeIf { it.exists() }
                        ?: throw IllegalStateException("ویڈیو فائل دستیاب نہیں۔ دوبارہ ویڈیو بنائیں۔")
                    pendingVideoExportFile = null
                    contentResolver.openOutputStream(uri)?.use { output ->
                        FileInputStream(source).use { input -> input.copyTo(output) }
                    } ?: throw IllegalStateException("منتخب جگہ پر ویڈیو محفوظ نہیں ہو سکی۔")
                    jsCallback("onVideoDownloadResult", JSONObject.quote("ویڈیو آپ کی منتخب کردہ جگہ پر محفوظ ہوگئی ✓"))
                }
                requestExportBackup -> {
                    val content = pendingBackupJson ?: throw IllegalStateException("No backup data is ready.")
                    val password = pendingBackupPassword ?: throw IllegalStateException("Backup password is missing.")
                    pendingBackupJson = null; pendingBackupPassword = null
                    thread(name = "SafwanBackupExport") {
                        try {
                            writeZipBackup(uri, content, password)
                            jsCallback("onBackupSaved", "true")
                        } catch (e: Exception) {
                            jsCallback("onBackupError", JSONObject.quote(e.message ?: "Backup export failed."))
                        }
                    }
                }
                requestImportBackup -> {
                    val password = pendingImportPassword ?: throw IllegalStateException("Backup password is missing.")
                    pendingImportPassword = null
                    thread(name = "SafwanBackupRestore") {
                        try {
                            val prefix = contentResolver.openInputStream(uri)?.use { input -> ByteArray(8).also { input.read(it) } }
                                ?: throw IllegalStateException("Could not read backup file.")
                            if (String(prefix, Charsets.US_ASCII) == "SAFWANBK") {
                                val (content, restoredKey) = restoreZipBackup(uri, password)
                                val envelope = JSONObject().put("backup", content)
                                if (!restoredKey.isNullOrBlank()) envelope.put("geminiKey", restoredKey)
                                jsCallback("onBackupLoaded", JSONObject.quote(envelope.toString()))
                            } else {
                                val content = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                                    ?: throw IllegalStateException("Could not read backup file.")
                                jsCallback("onBackupLoaded", JSONObject.quote(content))
                            }
                        } catch (e: Exception) {
                            jsCallback("onBackupError", JSONObject.quote(e.message ?: "Backup restore failed."))
                        }
                    }
                }
            }
        } catch (e: Exception) {
            pendingBackupJson = null; pendingBackupPassword = null; pendingImportPassword = null
            pendingVideoExportFile = null
            if (requestCode == requestExportVideo) {
                jsCallback("onVideoActionError", JSONObject.quote(e.message ?: "ویڈیو محفوظ نہیں ہو سکی۔"))
            } else {
                jsCallback("onBackupError", JSONObject.quote(e.message ?: "Backup operation failed."))
            }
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
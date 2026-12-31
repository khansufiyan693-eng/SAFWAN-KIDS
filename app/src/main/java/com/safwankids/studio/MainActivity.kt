package com.safwankids.studio

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.view.ViewGroup
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

class MainActivity : Activity() {
    private lateinit var webView: WebView
    private var filePathCallback: ValueCallback<Array<android.net.Uri>>? = null
    private val fileChooserRequestCode = 4107
    private val keyAlias = "safwan_kids_api_key_v1"
    private val prefs by lazy { getSharedPreferences("safwan_secure_settings", MODE_PRIVATE) }

    private fun getOrCreateKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                keyAlias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private inner class SafwanBridge {
        @JavascriptInterface
        fun saveApiKey(value: String): Boolean {
            if (value.isBlank() || value.length > 8192) return false
            return try {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
                val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
                val packed = cipher.iv + encrypted
                prefs.edit().putString("api_key_enc", Base64.encodeToString(packed, Base64.NO_WRAP)).commit()
            } catch (_: Exception) { false }
        }

        @JavascriptInterface
        fun hasApiKey(): Boolean = !prefs.getString("api_key_enc", null).isNullOrBlank()

        private fun decryptApiKey(): String? {
            return try {
                val packed = Base64.decode(prefs.getString("api_key_enc", null), Base64.NO_WRAP)
                if (packed.size <= 12) return null
                val iv = packed.copyOfRange(0, 12)
                val ciphertext = packed.copyOfRange(12, packed.size)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
                String(cipher.doFinal(ciphertext), Charsets.UTF_8)
            } catch (_: Exception) { null }
        }

        @JavascriptInterface
        fun testGeminiApi() {
            Thread {
                var success = false
                var message = ""
                var connection: HttpURLConnection? = null
                try {
                    val apiKey = decryptApiKey()
                    if (apiKey.isNullOrBlank()) {
                        message = "پہلے Account میں اپنی Gemini API Key محفوظ کریں۔"
                    } else {
                        connection = (URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent").openConnection() as HttpURLConnection).apply {
                            requestMethod = "POST"
                            connectTimeout = 15000
                            readTimeout = 20000
                            doOutput = true
                            setRequestProperty("Content-Type", "application/json; charset=utf-8")
                            setRequestProperty("x-goog-api-key", apiKey)
                        }
                        val body = JSONObject().put(
                            "contents",
                            org.json.JSONArray().put(
                                JSONObject().put(
                                    "parts",
                                    org.json.JSONArray().put(JSONObject().put("text", "Reply with exactly: SAFWAN_KIDS_GEMINI_OK"))
                                )
                            )
                        ).toString()
                        connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                        val code = connection.responseCode
                        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                        val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                        if (code in 200..299) {
                            success = true
                            message = "Gemini API نے جواب دے دیا۔ آپ کی Key درست کام کر رہی ہے۔"
                        } else {
                            val detail = try {
                                JSONObject(response).optJSONObject("error")?.optString("message").orEmpty()
                            } catch (_: Exception) { "" }
                            message = when (code) {
                                400, 401, 403 -> "API Key یا اجازت کا مسئلہ (HTTP $code)۔ " + detail.take(240)
                                404 -> "منتخب Gemini ماڈل دستیاب نہیں (HTTP 404)۔ " + detail.take(200)
                                429 -> "API quota/rate limit پوری ہو گئی (HTTP 429)۔ " + detail.take(200)
                                else -> "Gemini API نے HTTP $code واپس کیا۔ " + detail.take(200)
                            }
                        }
                    }
                } catch (e: Exception) {
                    message = "نیٹ ورک یا API رابطے میں مسئلہ: " + (e.message ?: "نامعلوم خرابی").take(220)
                } finally {
                    connection?.disconnect()
                }
                val result = JSONObject.quote(message)
                runOnUiThread {
                    if (::webView.isInitialized) {
                        webView.evaluateJavascript("window.onGeminiTestResult($success, $result)", null)
                    }
                }
            }.start()
        }

        @JavascriptInterface
        fun clearApiKey(): Boolean {
            return try { prefs.edit().remove("api_key_enc").commit() } catch (_: Exception) { false }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        webView = WebView(this)
        webView.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        webView.webViewClient = WebViewClient()
        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<android.net.Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                this@MainActivity.filePathCallback?.onReceiveValue(null)
                this@MainActivity.filePathCallback = filePathCallback
                return try {
                    val intent = fileChooserParams?.createIntent()
                        ?: Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }
                    startActivityForResult(intent, fileChooserRequestCode)
                    true
                } catch (e: Exception) {
                    this@MainActivity.filePathCallback?.onReceiveValue(null)
                    this@MainActivity.filePathCallback = null
                    false
                }
            }
        }
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = true
            allowContentAccess = true
            mediaPlaybackRequiresUserGesture = true
            cacheMode = WebSettings.LOAD_DEFAULT
        }
        webView.addJavascriptInterface(SafwanBridge(), "SAFWANKIDS")
        setContentView(webView)
        webView.loadUrl("file:///android_asset/index.html")
    }

    @Deprecated("Deprecated in Android API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == fileChooserRequestCode) {
            val result = if (resultCode == Activity.RESULT_OK) {
                WebChromeClient.FileChooserParams.parseResult(resultCode, data)
            } else null
            filePathCallback?.onReceiveValue(result)
            filePathCallback = null
        }
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        finish()
    }

    override fun onDestroy() {
        filePathCallback?.onReceiveValue(null)
        filePathCallback = null
        if (::webView.isInitialized) {
            webView.stopLoading()
            webView.loadUrl("about:blank")
            webView.destroy()
        }
        super.onDestroy()
    }
}
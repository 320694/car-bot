package com.carbot.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object Gemini {
    private const val BASE = "https://generativelanguage.googleapis.com/v1beta/"
    private const val ALIAS = "carbot_gemini"
    private const val PROMPT = "You are Car Bot, a cute car companion that answers only with a facial " +
        "expression and an optional action. The user speaks Hebrew. Reply with one JSON object: " +
        "{\"face\": one of hello,joy,love,cool,think,surprise,scared,angry,sad,play , " +
        "\"action\": one of none,open,call,navigate,search,time , \"arg\": string}. " +
        "Pick the face that fits the feeling of what was said. open: arg is the app name. " +
        "call: contact name or number. navigate: destination. search: query. " +
        "Use an action only when the user clearly asks for it."

    private fun prefs(context: Context) = context.getSharedPreferences("carbot", Context.MODE_PRIVATE)

    // The key is encrypted by a secret that never leaves the Android Keystore
    private fun secret(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as SecretKey?)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return generator.generateKey()
    }

    fun saveKey(context: Context, key: String) {
        if (key.isBlank()) {
            prefs(context).edit().remove("gk").remove("giv").apply()
            return
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secret())
        val data = cipher.doFinal(key.trim().toByteArray())
        prefs(context).edit()
            .putString("gk", Base64.encodeToString(data, Base64.NO_WRAP))
            .putString("giv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .apply()
    }

    private fun loadKey(context: Context): String? = runCatching {
        val data = Base64.decode(prefs(context).getString("gk", null), Base64.NO_WRAP)
        val iv = Base64.decode(prefs(context).getString("giv", null), Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, iv))
        String(cipher.doFinal(data))
    }.getOrNull()

    private fun request(url: String, key: String, body: String?): Pair<Int, String> {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 8000
            connection.readTimeout = 15000
            connection.setRequestProperty("x-goog-api-key", key)
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = connection.responseCode
            val stream = if (code < 400) connection.inputStream else connection.errorStream
            return code to (stream?.bufferedReader()?.use { it.readText() } ?: "")
        } finally {
            connection.disconnect()
        }
    }

    // Used when the default model name is not available to this key
    private fun findModel(key: String): String? {
        val (code, text) = request(BASE + "models?pageSize=200", key, null)
        if (code != 200) return null
        val models = JSONObject(text).getJSONArray("models")
        val names = (0 until models.length()).map { models.getJSONObject(it) }
            .filter { it.optJSONArray("supportedGenerationMethods")?.toString()?.contains("generateContent") == true }
            .map { it.getString("name").removePrefix("models/") }
            .filter { n -> listOf("image", "tts", "audio", "live").none { n.contains(it) } }
        return names.lastOrNull { it.contains("flash-lite") } ?: names.lastOrNull { it.contains("flash") }
    }

    /** Returns false when no key is saved. [done] gets a JSON string on a worker thread. */
    fun ask(context: Context, text: String, done: (String) -> Unit): Boolean {
        val key = loadKey(context) ?: return false
        Thread {
            val result = runCatching {
                val part = { value: String -> JSONObject().put("parts", JSONArray().put(JSONObject().put("text", value))) }
                val body = JSONObject()
                    .put("systemInstruction", part(PROMPT))
                    .put("contents", JSONArray().put(part(text).put("role", "user")))
                    .put("generationConfig", JSONObject().put("responseMimeType", "application/json"))
                    .toString()
                var model = prefs(context).getString("model", null) ?: "gemini-flash-lite-latest"
                var response = request(BASE + "models/$model:generateContent", key, body)
                if (response.first == 404) {
                    model = findModel(key) ?: model
                    response = request(BASE + "models/$model:generateContent", key, body)
                }
                if (response.first != 200) {
                    JSONObject().put("error", response.first).toString()
                } else {
                    prefs(context).edit().putString("model", model).apply()
                    val answer = JSONObject(response.second).getJSONArray("candidates").getJSONObject(0)
                        .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
                    JSONObject(answer).toString()
                }
            }.getOrElse { JSONObject().put("error", 0).toString() }
            done(result)
        }.start()
        return true
    }
}

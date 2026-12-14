package com.phonedoctor.plus.data

import android.content.Context
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.phonedoctor.plus.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class ImeiLookupResult(
    val tac: String,
    val brand: String,
    val model: String,
    val sourceHost: String,
)

/**
 * Optional online TAC lookup. The provider is configurable: an endpoint that accepts
 * the IMEI (and optionally the key) and returns JSON describing the device.
 *
 * Endpoint placeholders {imei} and {key} are replaced when present; otherwise the
 * values are appended as "imei" and "API_KEY" query parameters.
 */
object ImeiLookup {
    private const val PREFS = "pd_imei_lookup"
    private const val KEY_API = "api_key"
    private const val KEY_URL = "endpoint"
    val DEFAULT_ENDPOINT: String get() = BuildConfig.IMEI_LOOKUP_ENDPOINT

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    fun apiKey(context: Context): String {
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_API, "").orEmpty()
        return saved.ifBlank { BuildConfig.IMEI_LOOKUP_API_KEY }
    }

    fun endpoint(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_URL, DEFAULT_ENDPOINT)
            ?: DEFAULT_ENDPOINT

    fun saveConfig(context: Context, apiKey: String, endpoint: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_API, apiKey.trim())
            .putString(KEY_URL, endpoint.trim().ifBlank { DEFAULT_ENDPOINT })
            .apply()
    }

    suspend fun lookup(context: Context, imei: String): Result<ImeiLookupResult> = withContext(Dispatchers.IO) {
        val key = apiKey(context)
        if (key.isBlank()) return@withContext Result.failure(Exception("Add an IMEI API key in lookup settings"))
        if (!PhysicalAssessmentStore.isValidImei(imei)) return@withContext Result.failure(Exception("IMEI checksum is invalid"))

        val base = endpoint(context)
        val target = buildString {
            if (base.contains("{imei}") || base.contains("{key}")) {
                append(base.replace("{imei}", imei).replace("{key}", URLEncoder.encode(key, "UTF-8")))
            } else {
                append(base)
                append(if (base.contains("?")) "&" else "?")
                append("imei=").append(imei)
                val keyParam = if (base.contains("imei.info")) "API_KEY" else "key"
                append("&").append(keyParam).append("=").append(URLEncoder.encode(key, "UTF-8"))
                append("&format=json")
            }
        }

        runCatching {
            val request = Request.Builder().url(target).get().build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) throw Exception("Lookup failed (HTTP ${response.code})")
                val root = JsonParser.parseString(body)
                val strings = mutableMapOf<String, String>()
                collectStrings(root, strings)
                val brand = pick(strings, "brand", "manufacturer", "vendor", "make") ?: ""
                val modelCode = pick(strings, "model", "devicename", "device", "marketingname") ?: ""
                val modelName = pick(strings, "name") ?: ""
                val model = listOf(modelCode, modelName).filter { it.isNotBlank() }.distinct().joinToString(" · ")
                if (brand.isBlank() && model.isBlank()) {
                    val html = pick(strings, "result") ?: ""
                    val b = Regex("Brand:\\s*([^<\\n]+)").find(html)?.groupValues?.get(1)?.trim().orEmpty()
                    val m = Regex("Model Name:\\s*([^<\\n]+)").find(html)?.groupValues?.get(1)?.trim().orEmpty()
                    val code = Regex("Model:\\s*([^<\\n]+)").find(html)?.groupValues?.get(1)?.trim().orEmpty()
                    if (b.isBlank() && m.isBlank() && code.isBlank()) throw Exception("Lookup returned no model details")
                    val host = runCatching { java.net.URI(target).host }.getOrNull() ?: "lookup"
                    return@use ImeiLookupResult(imei.take(8), b, listOf(code, m).filter { it.isNotBlank() }.distinct().joinToString(" · "), host)
                }
                val host = runCatching { java.net.URI(target).host }.getOrNull() ?: "lookup"
                ImeiLookupResult(tac = imei.take(8), brand = brand, model = model, sourceHost = host)
            }
        }
    }

    private fun collectStrings(element: JsonElement, out: MutableMap<String, String>) {
        when {
            element.isJsonObject -> {
                val obj: JsonObject = element.asJsonObject
                obj.entrySet().forEach { (name, value) ->
                    if (value.isJsonPrimitive && value.asJsonPrimitive.isString) {
                        out.putIfAbsent(name.lowercase(), value.asString)
                    } else {
                        collectStrings(value, out)
                    }
                }
            }
            element.isJsonArray -> element.asJsonArray.forEach { collectStrings(it, out) }
        }
    }

    private fun pick(map: Map<String, String>, vararg keys: String): String? =
        keys.firstNotNullOfOrNull { key -> map[key]?.takeIf { it.isNotBlank() } }
}

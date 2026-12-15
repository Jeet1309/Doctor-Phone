package com.phonedoctor.plus.data

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

data class User(
    @SerializedName("id") val id: Long,
    @SerializedName("phone") val phone: String,
    @SerializedName("email") val email: String? = null,
)

data class OtpResponse(
    @SerializedName("sent") val sent: Boolean,
    @SerializedName("devOtp") val devOtp: String? = null,
    @SerializedName("message") val message: String? = null,
)

data class AuthResponse(
    @SerializedName("token") val token: String,
    @SerializedName("user") val user: User,
)

data class Deduction(
    @SerializedName("label") val label: String,
    @SerializedName("amount") val amount: Int,
)

data class Quote(
    @SerializedName("model") val model: String,
    @SerializedName("brand") val brand: String? = null,
    @SerializedName("storage") val storage: String? = null,
    @SerializedName("ram") val ram: String? = null,
    @SerializedName("launchYear") val launchYear: Int = 0,
    @SerializedName("currentPrice") val currentPrice: Int = 0,
    @SerializedName("offerPrice") val offerPrice: Int = 0,
    @SerializedName("deductions") val deductions: List<Deduction> = emptyList(),
    @SerializedName("ageMonths") val ageMonths: Int? = null,
    @SerializedName("modelMatch") val modelMatch: Boolean? = null,
    @SerializedName("source") val source: String? = null,
    @SerializedName("updatedAt") val updatedAt: Long? = null,
)

data class ImeiLookupResponse(
    @SerializedName("modelMatch") val modelMatch: String,
)

data class CheckupPayload(
    @SerializedName("model") val model: String,
    @SerializedName("score") val score: Int,
    @SerializedName("passed") val passed: Int,
    @SerializedName("failed") val failed: Int,
    @SerializedName("skipped") val skipped: Int,
    @SerializedName("results") val results: List<CheckupResultPayload>,
)

data class CheckupResultPayload(
    @SerializedName("id") val id: Int,
    @SerializedName("name") val name: String,
    @SerializedName("result") val result: Int,
)

class ApiException(val status: Int, message: String) : Exception(message)

object Api {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private val gson = Gson()
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    private fun url(server: String, path: String) = server.trimEnd('/') + path

    private inline fun <reified T> parse(body: String): T = gson.fromJson(body, T::class.java)

    private suspend fun execute(
        request: Request,
    ): String = withContext(Dispatchers.IO) {
        client.newCall(request).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val msg = runCatching {
                    gson.fromJson(body, Map::class.java)["message"] as? String
                }.getOrNull() ?: "Request failed (${resp.code})"
                throw ApiException(resp.code, msg)
            }
            body
        }
    }

    private fun post(server: String, path: String, body: Any, token: String? = null): Request {
        val b = gson.toJson(body).toRequestBody(jsonType)
        val rb = Request.Builder().url(url(server, path)).post(b)
        token?.let { rb.header("Authorization", "Bearer $it") }
        return rb.build()
    }

    private fun get(server: String, path: String, token: String? = null): Request {
        val rb = Request.Builder().url(url(server, path)).get()
        token?.let { rb.header("Authorization", "Bearer $it") }
        return rb.build()
    }

    suspend fun requestOtp(server: String, phone: String, email: String): OtpResponse =
        parse(execute(post(server, "/api/auth/request-otp", mapOf("phone" to phone, "email" to email))))

    suspend fun verifyOtp(server: String, phone: String, email: String, otp: String): AuthResponse =
        parse(execute(post(server, "/api/auth/verify-otp", mapOf("phone" to phone, "email" to email, "otp" to otp))))

    suspend fun baseQuote(server: String, token: String?, model: String, ram: String?, storage: String?): Quote {
        val q = buildList {
            add("model=" + java.net.URLEncoder.encode(model, "UTF-8"))
            ram?.let { add("ram=" + java.net.URLEncoder.encode(it, "UTF-8")) }
            storage?.let { add("storage=" + java.net.URLEncoder.encode(it, "UTF-8")) }
        }.joinToString("&")
        return parse(execute(get(server, "/api/price?$q", token)))
    }

    suspend fun models(server: String, query: String, token: String? = null): List<String> {
        val q = java.net.URLEncoder.encode(query, "UTF-8")
        val body = execute(get(server, "/api/models?q=$q", token))
        val items: List<Map<String, Any?>> = parse<Map<String, List<Map<String, Any?>>>>(body)["items"] ?: emptyList()
        return items.mapNotNull { item ->
            listOfNotNull(item["brand"], item["model"], item["storage"]).joinToString(" ").takeIf { it.isNotBlank() }
        }
    }

    suspend fun lookupImeiModel(server: String, token: String?, imei: String, detectedModel: String, detectedManufacturer: String): ImeiLookupResponse =
        parse(execute(post(server, "/api/imei/lookup", mapOf(
            "imei" to imei,
            "detectedModel" to detectedModel,
            "detectedManufacturer" to detectedManufacturer,
        ), token)))

    suspend fun saveCheckup(server: String, token: String, payload: CheckupPayload) {
        execute(post(server, "/api/checkups", payload, token))
    }

    suspend fun me(server: String, token: String): User =
        parse(execute(get(server, "/api/me", token)))
}

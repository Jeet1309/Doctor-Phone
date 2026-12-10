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

data class User(@SerializedName("id") val id: Long, @SerializedName("phone") val phone: String)

data class OtpResponse(
    @SerializedName("sent") val sent: Boolean,
    @SerializedName("devOtp") val devOtp: String? = null,
    @SerializedName("message") val message: String? = null,
)

data class AuthResponse(
    @SerializedName("token") val token: String,
    @SerializedName("user") val user: User,
)

data class Quote(
    @SerializedName("model") val model: String,
    @SerializedName("storage") val storage: String? = null,
    @SerializedName("pincode") val pincode: String? = null,
    @SerializedName("basePrice") val basePrice: Int,
    @SerializedName("offerPrice") val offerPrice: Int,
    @SerializedName("minPrice") val minPrice: Int = 0,
    @SerializedName("marketPrice") val marketPrice: Int = 0,
    @SerializedName("source") val source: String = "cashify",
    @SerializedName("matchedUrl") val matchedUrl: String? = null,
    @SerializedName("updatedAt") val updatedAt: Long = 0,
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

    suspend fun requestOtp(server: String, phone: String): OtpResponse =
        parse(execute(post(server, "/api/auth/request-otp", mapOf("phone" to phone))))

    suspend fun verifyOtp(server: String, phone: String, otp: String): AuthResponse =
        parse(execute(post(server, "/api/auth/verify-otp", mapOf("phone" to phone, "otp" to otp))))

    suspend fun quote(server: String, model: String, storage: String?, pincode: String?): Quote {
        val q = buildList {
            add("model=" + java.net.URLEncoder.encode(model, "UTF-8"))
            storage?.let { add("storage=" + java.net.URLEncoder.encode(it, "UTF-8")) }
            pincode?.let { add("pin=" + java.net.URLEncoder.encode(it, "UTF-8")) }
        }.joinToString("&")
        return parse(execute(get(server, "/api/price?$q")))
    }

    suspend fun saveCheckup(server: String, token: String, payload: CheckupPayload) {
        execute(post(server, "/api/checkups", payload, token))
    }

    suspend fun me(server: String, token: String): User =
        parse(execute(get(server, "/api/me", token)))
}

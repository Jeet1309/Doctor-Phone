package com.phonedoctor.plus.data

import android.content.Context
import android.util.Log
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import java.util.concurrent.TimeUnit

data class PriceQuote(
    val model: String,
    val storage: String?,
    val pincode: String?,
    val basePrice: Int,
    val offerPrice: Int,
    val matchedSlug: String,
    val fetchedAt: Long,
)

class PriceException(message: String) : Exception(message)

/**
 * Fetches live buyback prices on-device. Cashify exposes the headline buyback
 * price ("Get Upto") in server-rendered product pages, so no server is involved.
 */
object CashifyClient {
    private const val BASE = "https://www.cashify.in"
    private const val SITEMAP_PREFIX = "https://smp.cashify.in/uzi1/cashify/buyback/product-"
    private const val PREFS = "pd_cashify"
    private const val KEY_SLUGS = "slugs"
    private const val KEY_SLUGS_TS = "slugs_ts"
    private const val KEY_CACHE = "price_cache"

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val gson = Gson()

    private val ua =
        "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    private fun fetch(url: String): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", ua)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "en-IN,en;q=0.9")
            .header("Referer", "$BASE/sell-old-mobile-phone")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                Log.w("Cashify", "HTTP ${resp.code} for $url")
                throw PriceException("Could not reach price service (${resp.code})")
            }
            return resp.body?.string() ?: throw PriceException("Empty response from price service")
        }
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun loadSlugs(context: Context): List<String> {
        val p = prefs(context)
        val ts = p.getLong(KEY_SLUGS_TS, 0)
        val cached = p.getString(KEY_SLUGS, null)
        if (cached != null && System.currentTimeMillis() - ts < 24 * 60 * 60 * 1000) {
            return runCatching {
                gson.fromJson<List<String>>(cached, object : TypeToken<List<String>>() {}.type)
            }.getOrDefault(emptyList())
        }
        return emptyList()
    }

    private fun assetSlugs(context: Context): List<String> = runCatching {
        context.assets.open("cashify_slugs.json").use { input ->
            gson.fromJson<List<String>>(
                input.bufferedReader().readText(),
                object : TypeToken<List<String>>() {}.type,
            ) ?: emptyList()
        }
    }.getOrElse {
        Log.e("Cashify", "Asset catalogue failed", it)
        emptyList()
    }

    private suspend fun refreshSlugs(context: Context): List<String> = withContext(Dispatchers.IO) {
        val all = mutableListOf<String>()
        for (i in 0..2) {
            try {
                val xml = fetch("${SITEMAP_PREFIX}$i.xml")
                Regex("<loc>([^<]+)</loc>").findAll(xml).forEach { m ->
                    val url = m.groupValues[1]
                    if (url.contains("/sell-old-mobile-phone/used-")) {
                        all += url.substringAfter("/sell-old-mobile-phone/")
                    }
                }
            } catch (e: Exception) {
                Log.w("Cashify", "Sitemap $i failed: ${e.message}", e)
            }
        }
        val unique = all.distinct()
        prefs(context).edit()
            .putString(KEY_SLUGS, gson.toJson(unique))
            .putLong(KEY_SLUGS_TS, System.currentTimeMillis())
            .apply()
        unique
    }

    private suspend fun slugs(context: Context): List<String> {
        val cached = loadSlugs(context)
        if (cached.isNotEmpty()) return cached
        return runCatching { refreshSlugs(context) }
            .getOrElse {
                Log.w("Cashify", "Live catalogue failed, using bundled catalogue", it)
                assetSlugs(context)
            }
            .ifEmpty { throw PriceException("Could not load device catalogue") }
    }

    private fun normalize(s: String): String = s.lowercase(Locale.US)
        .replace("+", " plus ")
        .replace(Regex("([a-z])(\\d)"), "$1 $2")
        .replace(Regex("(\\d)([a-z])"), "$1 $2")
        .replace(Regex("[^a-z0-9]+"), " ")
        .trim()

    private fun tokens(s: String): List<String> = normalize(s).split(' ').filter { it.isNotEmpty() }

    private fun storageSuffix(storage: String?): String? {
        if (storage.isNullOrBlank()) return null
        val gb = Regex("(\\d+)\\s*(gb|tb)", RegexOption.IGNORE_CASE).find(storage) ?: return null
        val n = gb.groupValues[1]
        val unit = gb.groupValues[2].lowercase(Locale.US)
        return "$n-$unit"
    }

    private val aliasMap = mapOf(
        "SM-G991B" to "Samsung Galaxy S21 5G",
        "SM-G996B" to "Samsung Galaxy S21 Plus 5G",
        "SM-G998B" to "Samsung Galaxy S21 Ultra 5G",
        "SM-S911B" to "Samsung Galaxy S23",
        "SM-S916B" to "Samsung Galaxy S23 Plus",
        "SM-S918B" to "Samsung Galaxy S23 Ultra",
        "SM-A546E" to "Samsung Galaxy A54 5G",
        "SM-A346E" to "Samsung Galaxy A34 5G",
        "SM-M346B" to "Samsung Galaxy M34 5G",
        "SM-A145F" to "Samsung Galaxy A14",
        "SM-S921B" to "Samsung Galaxy S24",
        "SM-S928B" to "Samsung Galaxy S24 Ultra",
    )

    /** Storage tokens such as "128-gb" are matched separately from model tokens. */
    private fun storageTokens(tokens: List<String>): Set<String> {
        val out = mutableSetOf<String>()
        for (i in tokens.indices) {
            val t = tokens[i]
            if ((t == "gb" || t == "tb") && i > 0 && tokens[i - 1].all { it.isDigit() }) {
                out += tokens[i - 1]
                out += t
            }
        }
        return out
    }

    private val variantWords = setOf("fe", "ultra", "plus", "pro", "max", "neo", "lite", "se")

    private data class Rank(val slug: String, val weight: Int, val extra: Int, val length: Int)

    private fun rank(query: List<String>, slug: String): Rank? {
        val slugTokens = slug.split('-').filter { it.isNotBlank() }
        val set = slugTokens.toSet()
        val qStorage = storageTokens(query)
        val sStorage = storageTokens(slugTokens)
        if (qStorage.isNotEmpty() && !set.containsAll(qStorage)) return null

        var missing = 0
        for (t in query) {
            if (t in qStorage) continue
            if (!set.contains(t)) missing++
        }
        if (missing > 0) return null

        val extras = slugTokens.filter { it !in query && it !in sStorage }
        val weight = extras.sumOf { if (it in variantWords) 2 else 1 }
        return Rank(slug, weight, extras.size, slugTokens.size)
    }

    private fun bestSlug(context: Context, all: List<String>, model: String, storage: String?): String {
        val resolved = aliasMap[model.trim().uppercase(Locale.US)] ?: model
        val q = tokens(resolved).filter { it.length > 1 || it.first().isDigit() }
        if (q.isEmpty()) throw PriceException("Enter a device model")

        val st = storageSuffix(storage)
        val query = if (st != null) q + st.split('-') else q
        val candidates = all.map { if (it.startsWith("used-")) it.removePrefix("used-") else it }
            .distinct()

        val ranked = candidates.mapNotNull { slug ->
            val r = rank(query, slug) ?: return@mapNotNull null
            if (st != null && storageTokens(slug.split('-')).isEmpty()) return@mapNotNull null
            r
        }.sortedWith(compareBy({ it.weight }, { it.extra }, { it.length }, { it.slug.length }))

        val best = ranked.firstOrNull() ?: throw PriceException("No matching device found")
        return "used-${best.slug}"
    }

    private fun parseHeadline(html: String): Int? {
        val patterns = listOf(
            Regex("Get\\s*Upto[\\s\\S]{0,400}?₹\\s*([\\d,]+)", RegexOption.IGNORE_CASE),
            Regex("itemProp=\\\"price\\\">\\s*(\\d+)", RegexOption.IGNORE_CASE),
            Regex("₹\\s*([\\d,]{3,})", RegexOption.IGNORE_CASE),
        )
        for (p in patterns) {
            val raw = p.find(html)?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull()
            if (raw != null && raw in 100..500000) return raw
        }
        return null
    }

    private fun candidatesFor(context: Context, all: List<String>, model: String, storage: String?): List<String> {
        val resolved = aliasMap[model.trim().uppercase(Locale.US)] ?: model
        val q = tokens(resolved).filter { it.length > 1 || it.firstOrNull()?.isDigit() == true }
        val st = storageSuffix(storage)
        val query = if (st != null) q + st.split('-') else q
        return all.map { if (it.startsWith("used-")) it.removePrefix("used-") else it }
            .mapNotNull { slug -> rank(query, slug)?.let { slug to it } }
            .sortedWith(compareBy({ it.second.weight }, { it.second.extra }, { it.second.length }, { it.first.length }))
            .map { "used-${it.first}" }
    }

    suspend fun quote(context: Context, model: String, storage: String?, pincode: String?): PriceQuote =
        withContext(Dispatchers.IO) {
            val key = "${model.lowercase()}|${storage.orEmpty()}|${pincode.orEmpty()}"
            val cacheRaw = prefs(context).getString(KEY_CACHE, null)
            val cache: MutableMap<String, PriceQuote> = runCatching {
                gson.fromJson<Map<String, PriceQuote>>(cacheRaw, object : TypeToken<Map<String, PriceQuote>>() {}.type)
                    ?.toMutableMap()
            }.getOrNull() ?: mutableMapOf()

            val cached = cache[key]
            if (cached != null && System.currentTimeMillis() - cached.fetchedAt < 3 * 60 * 60 * 1000) {
                return@withContext cached.copy(model = model, storage = storage, pincode = pincode)
            }

            val all = slugs(context)
            var slug = bestSlug(context, all, model, storage)
            var html = fetch("$BASE/sell-old-mobile-phone/$slug")
            var base = parseHeadline(html)
            if (base == null) {
                val fallback = candidatesFor(context, all, model, storage).firstOrNull { it != slug }
                if (fallback != null) {
                    slug = fallback
                    html = fetch("$BASE/sell-old-mobile-phone/$slug")
                    base = parseHeadline(html)
                }
            }
            if (base == null) throw PriceException("Price not available for this device right now")

            val q = PriceQuote(
                model = model,
                storage = storage,
                pincode = pincode,
                basePrice = base,
                offerPrice = offerFor(base),
                matchedSlug = slug,
                fetchedAt = System.currentTimeMillis(),
            )
            cache[key] = q
            prefs(context).edit().putString(KEY_CACHE, gson.toJson(cache)).apply()
            q
        }

    /** Your offer: +₹300 below ₹10,000, +₹500 above, rounded to ₹10. */
    fun offerFor(base: Int): Int {
        val margin = if (base < 10_000) 300 else 500
        val raw = base + margin
        return ((raw + 5) / 10) * 10
    }

    fun suggestions(context: Context, query: String, limit: Int = 8): List<String> {
        val all = loadSlugs(context)
        if (all.isEmpty()) return emptyList()
        val q = tokens(query).filter { it.length > 1 || it.firstOrNull()?.isDigit() == true }
        if (q.isEmpty()) return emptyList()
        return all.map { if (it.startsWith("used-")) it.removePrefix("used-") else it }
            .mapNotNull { slug -> rank(q, slug)?.let { slug to it } }
            .sortedWith(compareBy({ it.second.weight }, { it.second.extra }, { it.second.length }))
            .take(limit)
            .map { it.first.replace('-', ' ') }
    }
}

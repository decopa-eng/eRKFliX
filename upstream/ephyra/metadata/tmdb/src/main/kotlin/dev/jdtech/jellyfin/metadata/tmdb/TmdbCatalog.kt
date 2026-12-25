package dev.jdtech.jellyfin.metadata.tmdb

import dev.jdtech.jellyfin.domain.metadata.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/** No credentials in URLs, redirects, logs, persisted metadata or exceptions. */
class TmdbFailure(val code: Int) : IOException("TMDB request failed (status $code)")

class TmdbCatalog(
    private val readToken: () -> String?,
    // Test-only injection of a transport interceptor; no endpoint override.
    client: OkHttpClient = OkHttpClient(),
    private val clock: () -> Long = System::nanoTime,
) : MetadataCatalog {
    private val http = client.newBuilder()
        .followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).callTimeout(15, TimeUnit.SECONDS)
        .connectTimeout(5, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS)
        .build()
    private data class Entry(val value: JsonObject, val storedAt: Long)
    private val cache = LinkedHashMap<HttpUrl, Entry>(16, 0.75f, true)
    private val lock = Any()
    private var cacheToken: String? = null
    private val ttl = TimeUnit.MINUTES.toNanos(30)
    private val maxBytes = 512L * 1024L

    fun clearCache() = synchronized(lock) { cache.clear(); cacheToken = null }

    private fun url(vararg path: String): HttpUrl.Builder =
        HttpUrl.Builder().scheme("https").host("api.themoviedb.org").addPathSegment("3")
            .apply { path.forEach { addPathSegment(it) } }

    private suspend fun request(url: HttpUrl): JsonObject = withContext(Dispatchers.IO) {
        val token = readToken()?.trim()?.takeIf { it.isNotEmpty() && it.length <= 4096 &&
            it.all { c -> c.code in 33..126 } } ?: throw TmdbFailure(401)
        synchronized(lock) {
            if (cacheToken != token) { cache.clear(); cacheToken = token }
            cache[url]?.takeIf { clock() - it.storedAt in 0..ttl }?.let { return@withContext it.value }
        }
        val req = Request.Builder().url(url).header("Authorization", "Bearer $token")
            .header("Accept", "application/json").get().build()
        val value = try {
            http.newCall(req).execute().use { response ->
                if (!response.isSuccessful) throw TmdbFailure(response.code)
                val body = response.body ?: throw TmdbFailure(502)
                if (body.contentLength() > maxBytes) throw TmdbFailure(413)
                val source = body.source()
                if (source.request(maxBytes + 1)) throw TmdbFailure(413)
                Json.parseToJsonElement(source.readUtf8()).jsonObject
            }
        } catch (e: TmdbFailure) { throw e }
        catch (_: IOException) { throw TmdbFailure(503) }
        catch (_: IllegalArgumentException) { throw TmdbFailure(502) }
        catch (_: IllegalStateException) { throw TmdbFailure(502) }
        synchronized(lock) {
            // A token change or explicit cache clear during the request must not repopulate it.
            if (cacheToken == token && readToken()?.trim() == token) {
                cache[url] = Entry(value, clock())
                while (cache.size > 24) cache.remove(cache.keys.first())
            }
        }
        value
    }

    private fun JsonObject.string(key: String): String? =
        (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
            ?.takeIf { it.isNotBlank() && it.length <= 16000 && it.none { c -> c.isISOControl() && c !in "\n\r\t" } }
    private fun JsonObject.number(key: String): Int? = (get(key) as? JsonPrimitive)?.intOrNull
    private fun JsonObject.obj(key: String): JsonObject? = get(key) as? JsonObject
    private fun JsonObject.rows(key: String): List<JsonObject> =
        (get(key) as? JsonArray)?.take(100)?.mapNotNull { it as? JsonObject }.orEmpty()
    private fun kindPath(kind: MetadataKind) = if (kind == MetadataKind.MOVIE) "movie" else "tv"

    /** Only paths supplied by TMDB, and supported configuration size strings. No arbitrary URLs. */
    private suspend fun image(path: String?, size: String, sizeKey: String): String? {
        if (path == null || !Regex("/[A-Za-z0-9_-]{1,150}\\.(jpg|jpeg|png|webp)").matches(path)) return null
        val config = request(url("configuration").build()).obj("images") ?: return null
        if (config.string("secure_base_url") != "https://image.tmdb.org/t/p/") return null
        val sizes = (config[sizeKey] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
        val selected = if (size in sizes) size else sizes.filter { Regex("w[0-9]{2,4}").matches(it) }
            .minByOrNull { kotlin.math.abs(it.drop(1).toInt() - size.drop(1).toInt()) } ?: return null
        return "https://image.tmdb.org/t/p/$selected$path"
    }

    private suspend fun match(row: JsonObject, kind: MetadataKind): MetadataMatch? {
        val id = row.number("id")?.takeIf { it > 0 } ?: return null
        val movie = kind == MetadataKind.MOVIE
        if ((row["adult"] as? JsonPrimitive)?.booleanOrNull == true) return null
        val title = row.string(if (movie) "title" else "name") ?: return null
        return MetadataMatch(
            MetadataId(kind, id), title, row.string(if (movie) "original_title" else "original_name"),
            row.string(if (movie) "release_date" else "first_air_date")?.take(4)?.toIntOrNull(),
            image(row.string("poster_path"), "w500", "poster_sizes"),
        )
    }

    override suspend fun search(title: String, kind: MetadataKind, year: Int?): List<MetadataMatch> {
        val query = title.trim()
        require(query.isNotEmpty() && query.length <= 180 && query.none { it.isISOControl() })
        require(year == null || year in 1870..2100)
        val movie = kind == MetadataKind.MOVIE
        val endpoint = url("search", kindPath(kind)).addQueryParameter("query", query)
            .addQueryParameter("language", "tr-TR").addQueryParameter("include_adult", "false")
            .addQueryParameter("page", "1")
        if (year != null) endpoint.addQueryParameter(if (movie) "year" else "first_air_date_year", year.toString())
        return request(endpoint.build()).rows("results").take(20).mapNotNull { match(it, kind) }
    }

    override suspend fun details(id: MetadataId): MetadataDetails {
        val endpoint = url(kindPath(id.kind), id.id.toString())
            .addQueryParameter("language", "tr-TR").addQueryParameter("append_to_response", "credits,recommendations")
        val row = request(endpoint.build())
        val item = match(row, id.kind)?.takeIf { it.id == id } ?: throw TmdbFailure(502)
        val credits = row.obj("credits")
        return MetadataDetails(
            item, row.string("overview"), image(row.string("backdrop_path"), "w1280", "backdrop_sizes"),
            (row["vote_average"] as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() && it in 0.0..10.0 },
            row.rows("genres").mapNotNull { it.string("name") }.take(20),
            credits?.rows("cast")?.mapNotNull { it.string("name") }?.take(20).orEmpty(),
            credits?.rows("crew")?.filter { it.string("job") == "Director" }?.mapNotNull { it.string("name") }?.distinct()?.take(10).orEmpty(),
            row.obj("recommendations")?.rows("results")?.take(12)?.mapNotNull { match(it, id.kind) }.orEmpty(),
            if (id.kind == MetadataKind.TV) row.rows("seasons").mapNotNull { season ->
                val number = season.number("season_number")?.takeIf { it >= 0 } ?: return@mapNotNull null
                MetadataSeason(number, season.string("name") ?: return@mapNotNull null,
                    image(season.string("poster_path"), "w500", "poster_sizes"))
            } else emptyList(),
        )
    }

    override suspend fun episodes(series: MetadataId, season: Int): List<MetadataEpisode> {
        require(series.kind == MetadataKind.TV && season in 0..1000)
        val row = request(url("tv", series.id.toString(), "season", season.toString())
            .addQueryParameter("language", "tr-TR").build())
        if (row.number("season_number") != season) throw TmdbFailure(502)
        return row.rows("episodes").mapNotNull {
            MetadataEpisode(it.number("episode_number")?.takeIf { n -> n > 0 } ?: return@mapNotNull null,
                it.string("name") ?: return@mapNotNull null, it.string("overview"),
                image(it.string("still_path"), "w300", "still_sizes"))
        }
    }
}

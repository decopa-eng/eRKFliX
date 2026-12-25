package dev.jdtech.jellyfin.server.jellyfin

import android.app.Application
import dev.jdtech.jellyfin.api.JellyfinApi
import dev.jdtech.jellyfin.domain.common.model.toServerId
import dev.jdtech.jellyfin.domain.common.model.toUserId
import dev.jdtech.jellyfin.domain.server.port.ActiveServer
import dev.jdtech.jellyfin.repository.StandInServer
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import org.robolectric.junit.jupiter.RobolectricExtension

@ExtendWith(RobolectricExtension::class)
@Config(sdk = [34], application = Application::class)
class JellyfinPersonalSuggestionsTest {
    private val user = "00000000-0000-0000-0000-000000000001"
    private val other = "00000000-0000-0000-0000-000000000002"
    private val template = Json.parseToJsonElement(StandInServer.resource("golden/movie.json")).jsonObject
    private fun item(n: Int, name: String, genre: String?, favorite: Boolean = false, watched: Boolean = false): JsonObject {
        val id = "00000000-0000-0000-0000-" + n.toString().padStart(12, '0')
        val data = template.getValue("UserData").jsonObject.toMutableMap().apply {
            put("ItemId", JsonPrimitive(id))
            put("IsFavorite", JsonPrimitive(favorite))
            put("Played", JsonPrimitive(watched))
        }
        return JsonObject(template.toMutableMap().apply {
            put("Id", JsonPrimitive(id))
            put("Name", JsonPrimitive(name))
            put("Genres", JsonArray(listOfNotNull(genre).map { JsonPrimitive(it) }))
            put("UserData", JsonObject(data))
        })
    }
    private fun page(vararg items: JsonObject) =
        """{"Items":[""" + items.joinToString(",") + """],"TotalRecordCount":""" + items.size + ""","StartIndex":0}"""
    private fun client(server: StandInServer, scoped: Boolean = true) = JellyfinApi(StandInServer.context()).apply {
        activeServer.switchTo(ActiveServer(
            type = "jellyfin", serverId = if (scoped) "home".toServerId() else null,
            baseUrl = server.baseUrl, accessToken = "original-test-token", userId = user.toUserId(),
        ))
    }

    @Test
    fun realAdapterRanksExistingSuggestionsWithBoundedAccountScopedReads() = runBlocking {
        StandInServer { request ->
            when {
                request.path.contains("Suggestions", ignoreCase = true) ->
                    page(item(11, "Comedy", "Comedy"), item(12, "Science fiction", "Science Fiction"))
                request.path == "/Items" && request.decodedTarget.contains("IsFavorite", ignoreCase = true) ->
                    page(item(21, "Favorite", "Science Fiction", favorite = true))
                request.path == "/Items" && request.decodedTarget.contains("IsPlayed", ignoreCase = true) ->
                    page(item(22, "Watched", "Comedy", watched = true))
                else -> null
            }
        }.use { server ->
            assertEquals(listOf("Science fiction", "Comedy"), JellyfinCatalog(client(server)).suggestions().map { it.name })
            val reads = server.requests.filter { it.path == "/Items" }
            assertEquals(2, reads.size)
            assertTrue(reads.all { it.decodedTarget.contains("limit=100", ignoreCase = true) })
            assertTrue(reads.all { it.decodedTarget.contains("userId=$user", ignoreCase = true) })
        }
    }

    @Test
    fun noAccountDoesNotRequestPreferenceEvidence() = runBlocking {
        StandInServer { page(item(11, "Comedy", "Comedy"), item(12, "Science fiction", "Science Fiction")) }.use { server ->
            assertEquals(listOf("Comedy", "Science fiction"), JellyfinCatalog(client(server, false)).suggestions().map { it.name })
            assertEquals(1, server.requests.size)
        }
    }

    @Test
    fun optionalMetadataFailureKeepsBaseSuggestions() = runBlocking {
        StandInServer(concurrent = false, respond = { request ->
            if (request.path.contains("Suggestions", ignoreCase = true))
                StandInServer.Response(200, body = page(item(11, "Comedy", null), item(12, "Science fiction", null)).toByteArray())
            else StandInServer.Response(404)
        }).use { server ->
            assertEquals(listOf("Comedy", "Science fiction"), JellyfinCatalog(client(server)).suggestions().map { it.name })
            assertEquals(2, server.requests.size)
        }
    }

    @Test
    fun concurrentAccountSwitchCannotRetargetOptionalEvidenceRequests() = runBlocking {
        lateinit var api: JellyfinApi
        StandInServer { request ->
            when {
                request.path.contains("Suggestions", ignoreCase = true) -> {
                    api.activeServer.onSameServer { it.copy(userId = other.toUserId(), accessToken = "other-test-token") }
                    page(item(11, "Comedy", "Comedy"), item(12, "Science fiction", "Science Fiction"))
                }
                request.path == "/Items" -> page(item(21, "Favorite", "Science Fiction", favorite = true))
                else -> null
            }
        }.use { server ->
            api = client(server)
            assertEquals(listOf("Science fiction", "Comedy"), JellyfinCatalog(api).suggestions().map { it.name })
            assertEquals(other.toUserId(), api.activeServer.value.userId)
            val reads = server.requests.filter { it.path == "/Items" }
            assertEquals(2, reads.size)
            assertTrue(reads.all { it.decodedTarget.contains("userId=$user", ignoreCase = true) })
            assertTrue(reads.all { it.headers.values.any { value -> value.contains("original-test-token") } })
            assertTrue(reads.none { it.headers.values.any { value -> value.contains("other-test-token") } })
        }
    }

    @Test
    fun enrichmentOnlyRequestsMissingIdsAndPreservesBaseGenres() = runBlocking {
        StandInServer { request ->
            when {
                request.path.contains("Suggestions", ignoreCase = true) ->
                    page(item(11, "Unknown", null), item(12, "Science fiction", "Science Fiction"))
                request.path == "/Items" && request.decodedTarget.contains("IsFavorite", ignoreCase = true) ->
                    page(item(21, "Favorite", "Science Fiction", favorite = true))
                request.path == "/Items" && request.decodedTarget.contains("IsPlayed", ignoreCase = true) ->
                    page()
                // Server returns an unrequested row for a known base item.
                request.path == "/Items" -> page(item(12, "Wrong replacement", "Comedy"))
                else -> null
            }
        }.use { server ->
            assertEquals(listOf("Science fiction", "Unknown"), JellyfinCatalog(client(server)).suggestions().map { it.name })
            val enrichment = server.requests.filter { it.path == "/Items" &&
                !it.decodedTarget.contains("IsFavorite", ignoreCase = true) &&
                !it.decodedTarget.contains("IsPlayed", ignoreCase = true) }.single()
            assertTrue(enrichment.decodedTarget.contains("00000000-0000-0000-0000-000000000011"))
            assertTrue(!enrichment.decodedTarget.contains("00000000-0000-0000-0000-000000000012"))
            assertTrue(enrichment.decodedTarget.contains("limit=1", ignoreCase = true))
        }
    }

    @Test
    fun ambiguousHydrationCannotChangeRankingByResponseOrder() = runBlocking {
        for (reverse in listOf(false, true)) {
            StandInServer { request ->
                when {
                    request.path.contains("Suggestions", ignoreCase = true) ->
                        page(item(11, "Neutral", null), item(12, "Ambiguous", null),
                            item(13, "Known", "Science Fiction"))
                    request.path == "/Items" && request.decodedTarget.contains("IsFavorite", ignoreCase = true) ->
                        page(item(21, "Favorite", "Science Fiction", favorite = true))
                    request.path == "/Items" && request.decodedTarget.contains("IsPlayed", ignoreCase = true) ->
                        page()
                    request.path == "/Items" -> {
                        val rows = listOf(item(12, "Ambiguous", "Science Fiction"), item(12, "Ambiguous", "Comedy"))
                        page(*(if (reverse) rows.reversed() else rows).toTypedArray())
                    }
                    else -> null
                }
            }.use { server ->
                assertEquals(listOf("Known", "Neutral", "Ambiguous"),
                    JellyfinCatalog(client(server)).suggestions().map { it.name })
            }
        }
    }

    @Test
    fun uniqueMissingMetadataCanStillImproveRanking() = runBlocking {
        StandInServer { request ->
            when {
                request.path.contains("Suggestions", ignoreCase = true) ->
                    page(item(11, "Comedy", "Comedy"), item(12, "Science fiction", null))
                request.path == "/Items" && request.decodedTarget.contains("IsFavorite", ignoreCase = true) ->
                    page(item(21, "Favorite", "Science Fiction", favorite = true))
                request.path == "/Items" && request.decodedTarget.contains("IsPlayed", ignoreCase = true) ->
                    page()
                request.path == "/Items" -> page(item(12, "Science fiction", "Science Fiction"))
                else -> null
            }
        }.use { server ->
            assertEquals(listOf("Science fiction", "Comedy"), JellyfinCatalog(client(server)).suggestions().map { it.name })
            assertEquals(3, server.requests.count { it.path == "/Items" })
        }
    }
}

package io.github.ruffleess.lyre.innertube

import io.github.ruffleess.lyre.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale

object InnerTube {
    private const val BASE = "https://music.youtube.com/youtubei/v1/"
    private const val CLIENT_NAME = "WEB_REMIX"
    private const val CLIENT_VERSION = "1.20261201.01.00"
    private val jsonType = "application/json".toMediaType()

    private val language: String get() = Locale.getDefault().toLanguageTag().ifEmpty { "en" }
    private val country: String get() = Locale.getDefault().country.ifEmpty { "US" }

    private suspend fun post(
        endpoint: String,
        continuation: Continuation? = null,
        body: JsonObjectBuilder.() -> Unit = {},
    ): JsonElement = withContext(Dispatchers.IO) {
        val payload = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", CLIENT_NAME)
                    put("clientVersion", CLIENT_VERSION)
                    put("hl", language)
                    put("gl", country)
                }
            }
            if (continuation != null && !continuation.legacy) put("continuation", continuation.token)
            body()
        }
        val query = buildString {
            append("?prettyPrint=false")
            if (continuation != null && continuation.legacy) {
                val token = URLEncoder.encode(continuation.token, "UTF-8")
                append("&ctoken=").append(token).append("&continuation=").append(token).append("&type=next")
            }
        }
        val request = Request.Builder()
            .url(BASE + endpoint + query)
            .post(payload.toString().toRequestBody(jsonType))
            .header("User-Agent", Http.USER_AGENT)
            .header("Origin", "https://music.youtube.com")
            .header("Referer", "https://music.youtube.com/")
            .header("X-YouTube-Client-Name", "67")
            .header("X-YouTube-Client-Version", CLIENT_VERSION)
            .build()
        Http.client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            Json.parseToJsonElement(response.body.string())
        }
    }

    suspend fun home(continuation: Continuation? = null): HomePage {
        val json = post("browse", continuation) { if (continuation == null) put("browseId", "FEmusic_home") }
        val contents = json.at("contents", "singleColumnBrowseResultsRenderer", "tabs", 0, "tabRenderer", "content", "sectionListRenderer", "contents").list
            .ifEmpty { json.at("continuationContents", "sectionListContinuation", "contents").list }
        return HomePage(Parser.sections(contents), Parser.continuation(json))
    }

    suspend fun search(query: String): SearchSummary {
        val json = post("search") { put("query", query) }
        val contents = json.at("contents", "tabbedSearchResultsRenderer", "tabs", 0, "tabRenderer", "content", "sectionListRenderer", "contents").list
        val card = contents.firstNotNullOfOrNull { it.at("musicCardShelfRenderer") }
        val top = Parser.card(card)
        val cardItems = card.at("contents").list.mapNotNull(Parser::any).map { item ->
            if (item is Song && item.artists.isEmpty() && top is Artist) item.copy(artists = listOf(ArtistRef(top.title, top.id))) else item
        }
        val rest = contents.filter { it.at("musicCardShelfRenderer") == null }
            .flatMap { it.findAll("musicResponsiveListItemRenderer") }
            .mapNotNull(Parser::responsive)
        return SearchSummary(top, (cardItems + rest).distinctBy { it.id })
    }

    suspend fun search(query: String, filter: SearchFilter, continuation: Continuation? = null): ItemsPage {
        val json = post("search", continuation) {
            if (continuation == null) {
                put("query", query)
                filter.params?.let { put("params", it) }
            }
        }
        val items = json.findAll("musicResponsiveListItemRenderer").mapNotNull(Parser::responsive)
        return ItemsPage(items, Parser.continuation(json))
    }

    suspend fun suggestions(input: String): List<String> {
        val json = post("music/get_search_suggestions") { put("input", input) }
        return json.findAll("searchSuggestionRenderer").mapNotNull { it.at("suggestion").text() }
    }

    suspend fun collection(browseId: String): CollectionPage {
        val id = if (browseId.startsWith("PL") || browseId.startsWith("RD") || browseId.startsWith("OLAK")) "VL$browseId" else browseId
        val json = post("browse") { put("browseId", id) }
        val header = Parser.header(json)
        val strapline = header.at("straplineTextOne", "runs").list.mapNotNull { run ->
            val name = run.at("text").str?.trim()?.takeIf { it.isNotEmpty() && it != "," && it != "&" } ?: return@mapNotNull null
            ArtistRef(name, run.at("navigationEndpoint", "browseEndpoint", "browseId").str)
        }
        val thumbnail = Parser.thumbnail(header.at("thumbnail"))
        val title = header.at("title").text().orEmpty()
        val isAlbum = id.startsWith("MPRE")
        val secondary = json.at("contents", "twoColumnBrowseResultsRenderer", "secondaryContents", "sectionListRenderer", "contents").list
            .ifEmpty { json.at("contents", "singleColumnBrowseResultsRenderer", "tabs", 0, "tabRenderer", "content", "sectionListRenderer", "contents").list }
        val shelf = secondary.firstOrNull { it.at("musicShelfRenderer") != null || it.at("musicPlaylistShelfRenderer") != null }
        val songs = shelf.findAll("musicResponsiveListItemRenderer").mapNotNull(Parser::responsive).filterIsInstance<Song>().map { song ->
            if (!isAlbum) song else song.copy(
                artists = song.artists.ifEmpty { strapline },
                album = song.album ?: AlbumRef(title, id),
                thumbnail = song.thumbnail ?: thumbnail,
            )
        }
        return CollectionPage(
            id = id,
            title = title,
            subtitle = header.at("subtitle").text(),
            secondSubtitle = header.at("secondSubtitle").text(),
            description = header.findFirst("musicDescriptionShelfRenderer").at("description").text()
                ?: header.at("description").text(),
            thumbnail = thumbnail,
            artists = strapline,
            songs = songs,
            more = Parser.sections(secondary.filter { it.at("musicCarouselShelfRenderer") != null }),
            continuation = Parser.continuation(shelf) ?: Parser.continuation(json.at("contents", "twoColumnBrowseResultsRenderer", "secondaryContents")),
        )
    }

    suspend fun collectionContinuation(continuation: Continuation): Pair<List<Song>, Continuation?> {
        val json = post("browse", continuation)
        val songs = json.findAll("musicResponsiveListItemRenderer").mapNotNull(Parser::responsive).filterIsInstance<Song>()
        return songs to Parser.continuation(json)
    }

    suspend fun artist(browseId: String): ArtistPage {
        val json = post("browse") { put("browseId", browseId) }
        val header = Parser.header(json)
        val name = header.at("title").text().orEmpty()
        val thumbnail = Parser.thumbnail(header.at("thumbnail")) ?: Parser.thumbnail(header.at("foregroundThumbnail"))
        val contents = json.at("contents", "singleColumnBrowseResultsRenderer", "tabs", 0, "tabRenderer", "content", "sectionListRenderer", "contents").list
        val self = ArtistRef(name, browseId)
        val sections = Parser.sections(contents).map { section ->
            section.copy(items = section.items.map { item ->
                when {
                    item is Album && item.artists.isEmpty() -> item.copy(artists = listOf(self))
                    item is Song && item.artists.isEmpty() -> item.copy(artists = listOf(self))
                    else -> item
                }
            })
        }
        return ArtistPage(
            artist = Artist(browseId, name, thumbnail, header.at("monthlyListenerCount").text()),
            description = header.at("description").text(),
            sections = sections,
        )
    }

    suspend fun next(videoId: String?, playlistId: String?, continuation: String? = null): NextPage {
        val json = post("next") {
            videoId?.let { put("videoId", it) }
            playlistId?.let { put("playlistId", it) }
            continuation?.let { put("continuation", it) }
            put("isAudioOnly", true)
            put("enablePersistentPlaylistPanel", true)
            put("tunerSettingValue", "AUTOMIX_SETTING_NORMAL")
        }
        val songs = json.findAll("playlistPanelVideoRenderer").mapNotNull(Parser::panelSong).distinctBy { it.id }
        val token = json.findFirst("nextRadioContinuationData")?.at("continuation").str
            ?: json.findFirst("nextContinuationData")?.at("continuation").str
        val lyrics = json.findAll("browseId").mapNotNull { it.str }.firstOrNull { it.startsWith("MPLYt") }
        return NextPage(songs, token, lyrics)
    }

    suspend fun lyrics(browseId: String): String? {
        val json = post("browse") { put("browseId", browseId) }
        return json.findFirst("musicDescriptionShelfRenderer")?.at("description").text()
    }

    fun radioId(videoId: String) = "RDAMVM$videoId"
}

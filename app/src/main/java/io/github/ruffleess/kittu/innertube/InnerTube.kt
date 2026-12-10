package io.github.ruffleess.kittu.innertube

import io.github.ruffleess.kittu.data.AccountStore
import io.github.ruffleess.kittu.net.Auth
import io.github.ruffleess.kittu.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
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

    private val language: String get() = Locales.language(Locale.getDefault())
    private val country: String get() = Locales.country(Locale.getDefault())

    class ApiException(val code: Int, message: String) : IOException(message)

    @Volatile
    private var undelegated: String? = null

    private val delegatedUser: String?
        get() {
            if (!AccountStore.signedIn) return null
            val id = AccountStore.account?.dataSyncId ?: return null
            if (id == undelegated) return null
            if (!id.contains("||") || id.endsWith("||")) return null
            return id.substringBefore("||").ifEmpty { null }
        }

    private fun errorMessage(code: Int, body: String): String {
        val message = runCatching { Json.parseToJsonElement(body).at("error", "message").str }.getOrNull()
        return if (message.isNullOrBlank()) "HTTP $code" else "HTTP $code: $message"
    }

    private suspend fun post(
        endpoint: String,
        continuation: Continuation? = null,
        body: JsonObjectBuilder.() -> Unit = {},
    ): JsonElement = withContext(Dispatchers.IO) {
        try {
            send(endpoint, continuation, delegatedUser, body)
        } catch (error: ApiException) {
            if (error.code != 400 || delegatedUser == null) throw error
            undelegated = AccountStore.account?.dataSyncId
            send(endpoint, continuation, null, body)
        }
    }

    private fun send(
        endpoint: String,
        continuation: Continuation?,
        user: String?,
        body: JsonObjectBuilder.() -> Unit,
    ): JsonElement {
        val payload = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", CLIENT_NAME)
                    put("clientVersion", CLIENT_VERSION)
                    put("hl", language)
                    put("gl", country)
                    AccountStore.account?.visitorData?.let { put("visitorData", it) }
                }
                if (user != null) putJsonObject("user") { put("onBehalfOfUser", user) }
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
            .header("Origin", Auth.ORIGIN)
            .header("Referer", "${Auth.ORIGIN}/")
            .header("X-YouTube-Client-Name", "67")
            .header("X-YouTube-Client-Version", CLIENT_VERSION)
            .also(Auth::apply)
            .build()
        return Http.client.newCall(request).execute().use { response ->
            Auth.absorb(response)
            val text = response.body.string()
            if (!response.isSuccessful) throw ApiException(response.code, errorMessage(response.code, text))
            Json.parseToJsonElement(text)
        }
    }

    suspend fun authedGet(url: String) = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).get()
            .header("User-Agent", Http.USER_AGENT)
            .header("Referer", "${Auth.ORIGIN}/")
            .also(Auth::apply)
            .build()
        Http.client.newCall(request).execute().use { response ->
            Auth.absorb(response)
            response.isSuccessful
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
        val id = if (browseId.startsWith("PL") || browseId.startsWith("RD") || browseId.startsWith("OLAK") || browseId == "LM") "VL$browseId" else browseId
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
            playlistId = if (isAlbum) json.findAll("playlistId").mapNotNull { it.str }.firstOrNull { it.startsWith("OLAK") } else id.removePrefix("VL"),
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

    suspend fun accountInfo(): Triple<String?, String?, String?> {
        val json = post("account/account_menu")
        val header = json.findFirst("activeAccountHeaderRenderer")
        val name = header.at("accountName").text()
        val email = header.at("email").text() ?: header.at("channelHandle").text()
        val avatar = Parser.thumbnail(header.at("accountPhoto"))
        return Triple(name, email, avatar)
    }

    suspend fun library(browseId: String, continuation: Continuation? = null): ItemsPage {
        val json = post("browse", continuation) { if (continuation == null) put("browseId", browseId) }
        val items = (json.findAll("musicTwoRowItemRenderer").mapNotNull(Parser::twoRow) +
            json.findAll("musicResponsiveListItemRenderer").mapNotNull(Parser::responsive))
            .distinctBy { it.id }
        return ItemsPage(items, Parser.continuation(json))
    }

    suspend fun likeSong(videoId: String, like: Boolean) {
        post(if (like) "like/like" else "like/removelike") { putJsonObject("target") { put("videoId", videoId) } }
    }

    suspend fun dislikeSong(videoId: String, dislike: Boolean) {
        post(if (dislike) "like/dislike" else "like/removelike") { putJsonObject("target") { put("videoId", videoId) } }
    }

    suspend fun trackedShareUrl(videoId: String): String? {
        val entity = byteArrayOf(0x0a, videoId.length.toByte()) + videoId.toByteArray()
        val json = post("share/get_share_panel") {
            put("serializedSharedEntity", java.util.Base64.getEncoder().encodeToString(entity))
        }
        return Regex("https://music\\.youtube\\.com/watch\\?v=[^\"\\s]*si=[^\"\\s]*").find(json.toString())?.value
    }

    suspend fun comments(videoId: String): CommentsPage {
        val json = post("next") {
            put("videoId", videoId)
            put("isAudioOnly", true)
        }
        val token = json.findAll("tabRenderer").firstNotNullOfOrNull { tab ->
            tab.at("content", "sectionListRenderer", "continuations", 0, "reloadContinuationData", "continuation").str
        } ?: return CommentsPage(emptyList(), null, null, null)
        return comments(Continuation(token, legacy = false))
    }

    private fun parseComments(json: JsonElement): List<Comment> {
        val payloads = json.findAll("commentEntityPayload").associateBy { it.at("key").str }
        val surfaces = json.findAll("engagementToolbarSurfaceEntityPayload").associateBy { it.at("key").str }
        val states = json.findAll("engagementToolbarStateEntityPayload").associateBy { it.at("key").str }
        val replies = json.findAll("commentThreadRenderer").mapNotNull { thread ->
            val id = thread.at("commentViewModel", "commentViewModel", "commentId").str ?: return@mapNotNull null
            val token = thread.at("replies", "commentRepliesRenderer", "subThreads").list
                .firstNotNullOfOrNull { it.at("continuationItemRenderer")?.findFirst("continuationCommand")?.at("token").str }
            token?.let { id to it }
        }.toMap()
        val models = json.findAll("commentViewModel").mapNotNull { model ->
            model.at("commentKey").str?.let { it to model }
        }.distinctBy { it.first }
        val ordered = models.mapNotNull { (key, model) -> payloads[key]?.let { it to model } }
            .ifEmpty { payloads.values.map { it to null } }
        val found = CommentActions.collect(json, ordered.mapNotNull { it.first.at("properties", "commentId").str })
        return ordered.mapNotNull { (payload, model) ->
            val properties = payload.at("properties")
            val id = properties.at("commentId").str ?: return@mapNotNull null
            val surface = surfaces[model?.at("toolbarSurfaceKey").str]
            val state = states[properties.at("toolbarStateKey").str ?: model?.at("toolbarStateKey").str]
            val liked = state?.at("likeState").str == "TOOLBAR_LIKE_STATE_LIKED"
            Comment(
                id = id,
                author = payload.at("author", "displayName").str ?: properties.at("authorButtonA11y").str.orEmpty(),
                avatar = payload.at("author", "avatarThumbnailUrl").str,
                text = properties.at("content", "content").str.orEmpty(),
                published = properties.at("publishedTime").str.orEmpty(),
                likes = payload.at("toolbar", if (liked) "likeCountLiked" else "likeCountNotliked").str?.trim()?.ifEmpty { null },
                replies = payload.at("toolbar", "replyCount").str?.trim()?.ifEmpty { null },
                isCreator = payload.at("author", "isCreator").raw == "true" || payload.at("author", "isArtist").raw == "true",
                repliesToken = replies[id],
                liked = liked,
                likeAction = surface?.at("likeCommand")?.findFirst("performCommentActionEndpoint")?.at("action").str ?: found[id]?.like,
                unlikeAction = surface?.at("unlikeCommand")?.findFirst("performCommentActionEndpoint")?.at("action").str ?: found[id]?.unlike,
                isReply = properties.at("replyLevel").raw?.toIntOrNull()?.let { it > 0 } == true,
                replyParams = found[id]?.reply,
            )
        }
    }

    suspend fun comments(continuation: Continuation): CommentsPage {
        val json = post("next", continuation)
        val comments = parseComments(json)
        val actions = json.at("onResponseReceivedEndpoints").list.flatMap { endpoint ->
            (endpoint.at("reloadContinuationItemsCommand", "continuationItems") ?: endpoint.at("appendContinuationItemsAction", "continuationItems")).list
        }
        val next = actions.lastOrNull()?.at("continuationItemRenderer")?.findFirst("continuationCommand")?.at("token").str
        val header = json.findFirst("commentsHeaderRenderer")
        val count = header?.at("countText").text()
        val create = json.findFirst("createCommentEndpoint")?.at("createCommentParams").str
        val sorts = header?.findFirst("sortFilterSubMenuRenderer")?.at("subMenuItems").list.orEmpty().mapNotNull { item ->
            val title = item.at("title").str ?: return@mapNotNull null
            val token = item.findFirst("reloadContinuationData")?.at("continuation").str
                ?: return@mapNotNull null
            CommentSort(title, Continuation(token, legacy = false), item.at("selected").raw == "true")
        }
        return CommentsPage(comments, next?.let { Continuation(it, legacy = false) }, count, create, sorts)
    }

    suspend fun postComment(params: String, text: String): Comment? {
        val json = post("comment/create_comment") {
            put("createCommentParams", params)
            put("commentText", text)
        }
        return parseComments(json).firstOrNull()
    }

    suspend fun postReply(params: String, text: String): Comment? {
        val json = post("comment/create_comment_reply") {
            put("createReplyParams", params)
            put("commentText", text)
        }
        return parseComments(json).firstOrNull()
    }

    suspend fun commentAction(action: String) {
        post("comment/perform_comment_action") {
            put("actions", buildJsonArray { add(JsonPrimitive(action)) })
        }
    }

    suspend fun likePlaylist(playlistId: String, like: Boolean) {
        post(if (like) "like/like" else "like/removelike") { putJsonObject("target") { put("playlistId", playlistId) } }
    }

    suspend fun subscribe(channelId: String, subscribe: Boolean) {
        post(if (subscribe) "subscription/subscribe" else "subscription/unsubscribe") {
            put("channelIds", JsonArray(listOf(JsonPrimitive(channelId))))
        }
    }

    suspend fun addToPlaylist(playlistId: String, videoId: String) {
        val json = post("browse/edit_playlist") {
            put("playlistId", playlistId.removePrefix("VL"))
            put("actions", buildJsonArray {
                add(buildJsonObject {
                    put("action", "ACTION_ADD_VIDEO")
                    put("addedVideoId", videoId)
                })
            })
        }
        if (json.at("status").str?.contains("SUCCEEDED") != true) throw IOException("Could not add to playlist")
    }

    data class Tracking(val playback: String?, val watchtime: String?)

    suspend fun tracking(videoId: String, signatureTimestamp: Int?): Tracking {
        val json = post("player") {
            put("videoId", videoId)
            signatureTimestamp?.let { sts ->
                putJsonObject("playbackContext") { putJsonObject("contentPlaybackContext") { put("signatureTimestamp", sts) } }
            }
        }
        return Tracking(
            json.at("playbackTracking", "videostatsPlaybackUrl", "baseUrl").str,
            json.at("playbackTracking", "videostatsWatchtimeUrl", "baseUrl").str,
        )
    }
}

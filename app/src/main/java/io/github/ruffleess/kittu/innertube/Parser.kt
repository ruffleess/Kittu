package io.github.ruffleess.kittu.innertube

import kotlinx.serialization.json.JsonElement

object Parser {
    private const val ALBUM = "MUSIC_PAGE_TYPE_ALBUM"
    private const val AUDIOBOOK = "MUSIC_PAGE_TYPE_AUDIOBOOK"
    private const val ARTIST = "MUSIC_PAGE_TYPE_ARTIST"
    private const val CHANNEL = "MUSIC_PAGE_TYPE_USER_CHANNEL"
    private const val PLAYLIST = "MUSIC_PAGE_TYPE_PLAYLIST"
    private const val SEPARATOR = " • "

    private val durationRegex = Regex("^\\d+(:\\d{2})+$")
    private val yearRegex = Regex("^\\d{4}$")
    private val countRegex = Regex("(views|plays|subscribers|monthly audience|listeners|songs|tracks)$", RegexOption.IGNORE_CASE)
    private val typeLabels = setOf("Song", "Video", "Album", "Single", "EP", "Artist", "Playlist", "Episode", "Podcast", "Profile", "Audiobook")

    private fun pageType(endpoint: JsonElement?) = endpoint.at(
        "browseEndpoint", "browseEndpointContextSupportedConfigs", "browseEndpointContextMusicConfig", "pageType"
    ).str

    fun thumbnail(element: JsonElement?): String? {
        val url = element.findFirst("thumbnails").list.lastOrNull().at("url").str ?: return null
        return if (url.startsWith("//")) "https:$url" else url
    }

    fun parseDuration(text: String?): Int? {
        if (text == null || !durationRegex.matches(text)) return null
        return text.split(":").fold(0) { acc, part -> acc * 60 + part.toInt() }
    }

    private fun segments(columns: List<List<JsonElement>>): List<List<JsonElement>> {
        val result = mutableListOf<List<JsonElement>>()
        for (column in columns) {
            var current = mutableListOf<JsonElement>()
            for (run in column) {
                if (run.at("text").str == SEPARATOR) {
                    if (current.isNotEmpty()) result.add(current)
                    current = mutableListOf()
                } else current.add(run)
            }
            if (current.isNotEmpty()) result.add(current)
        }
        return result
    }

    private fun segmentText(segment: List<JsonElement>) = segment.joinToString("") { it.at("text").str.orEmpty() }.trim()

    private fun isMeta(text: String) =
        text in typeLabels || durationRegex.matches(text) || yearRegex.matches(text) || countRegex.containsMatchIn(text)

    private fun artists(segments: List<List<JsonElement>>): List<ArtistRef> {
        val linked = segments.firstOrNull { segment -> segment.any { pageType(it.at("navigationEndpoint")) in setOf(ARTIST, CHANNEL) } }
        val segment = linked ?: segments.firstOrNull { val t = segmentText(it); t.isNotEmpty() && !isMeta(t) && it.none { r -> pageType(r.at("navigationEndpoint")) == ALBUM } }
        ?: return emptyList()
        return segment.mapNotNull { run ->
            val name = run.at("text").str?.trim().orEmpty()
            if (name.isEmpty() || name == "," || name == "&") return@mapNotNull null
            ArtistRef(name, run.at("navigationEndpoint", "browseEndpoint", "browseId").str)
        }
    }

    private fun album(segments: List<List<JsonElement>>): AlbumRef? = segments.flatten().firstNotNullOfOrNull { run ->
        val endpoint = run.at("navigationEndpoint")
        if (pageType(endpoint) == ALBUM) {
            val id = endpoint.at("browseEndpoint", "browseId").str
            val title = run.at("text").str
            if (id != null && title != null) AlbumRef(title, id) else null
        } else null
    }

    private fun isExplicit(renderer: JsonElement?) = renderer.findAll("iconType").any { it.str == "MUSIC_EXPLICIT_BADGE" }

    private fun build(
        title: String,
        endpoint: JsonElement?,
        videoId: String?,
        columns: List<List<JsonElement>>,
        thumbnail: String?,
        duration: Int?,
        explicit: Boolean,
    ): Item? {
        val segments = segments(columns)
        val browseId = endpoint.at("browseEndpoint", "browseId").str
        val type = pageType(endpoint)
        val subtitle = segments.map(::segmentText).filter { it.isNotEmpty() && it !in typeLabels }.joinToString(SEPARATOR).ifEmpty { null }
        return when {
            browseId != null && (type == ALBUM || type == AUDIOBOOK) -> Album(
                id = browseId,
                title = title,
                artists = artists(segments),
                year = segments.map(::segmentText).lastOrNull { yearRegex.matches(it) },
                thumbnail = thumbnail,
                explicit = explicit,
            )
            browseId != null && (type == ARTIST || type == CHANNEL) -> Artist(browseId, title, thumbnail, subtitle)
            browseId != null && type == PLAYLIST -> Playlist(
                id = browseId.removePrefix("VL"),
                title = title,
                author = artists(segments).joinToString(", ") { it.name }.ifEmpty { null },
                thumbnail = thumbnail,
                subtitle = subtitle,
            )
            videoId != null -> Song(
                id = videoId,
                title = title,
                artists = artists(segments),
                album = album(segments),
                duration = duration ?: segments.firstNotNullOfOrNull { parseDuration(segmentText(it)) },
                thumbnail = thumbnail,
                explicit = explicit,
            )
            else -> null
        }
    }

    fun responsive(r: JsonElement?): Item? {
        if (r == null) return null
        val columns = r.at("flexColumns").list.map { it.at("musicResponsiveListItemFlexColumnRenderer", "text", "runs").list }
        val first = columns.firstOrNull()?.firstOrNull()
        val title = columns.firstOrNull()?.joinToString("") { it.at("text").str.orEmpty() }?.ifEmpty { null } ?: return null
        val endpoint = r.at("navigationEndpoint")
        val videoId = r.at("playlistItemData", "videoId").str
            ?: first.at("navigationEndpoint", "watchEndpoint", "videoId").str
            ?: r.at("overlay", "musicItemThumbnailOverlayRenderer", "content", "musicPlayButtonRenderer", "playNavigationEndpoint", "watchEndpoint", "videoId").str
        val fixed = r.at("fixedColumns", 0, "musicResponsiveListItemFixedColumnRenderer", "text").text()
        return build(title, endpoint, videoId, columns.drop(1), thumbnail(r.at("thumbnail")), parseDuration(fixed), isExplicit(r.at("badges")))
    }

    fun twoRow(r: JsonElement?): Item? {
        if (r == null) return null
        val title = r.at("title").text() ?: return null
        val endpoint = r.at("navigationEndpoint")
        val videoId = endpoint.at("watchEndpoint", "videoId").str
        return build(title, endpoint, videoId, listOf(r.at("subtitle", "runs").list), thumbnail(r.at("thumbnailRenderer")), null, isExplicit(r.at("subtitleBadges")))
    }

    fun card(r: JsonElement?): Item? {
        if (r == null) return null
        val run = r.at("title", "runs", 0)
        val title = run.at("text").str ?: return null
        val endpoint = run.at("navigationEndpoint")
        val videoId = endpoint.at("watchEndpoint", "videoId").str
        return build(title, endpoint, videoId, listOf(r.at("subtitle", "runs").list), thumbnail(r.at("thumbnail")), null, isExplicit(r.at("subtitleBadges")))
    }

    fun any(element: JsonElement?): Item? =
        element.at("musicResponsiveListItemRenderer")?.let(::responsive)
            ?: element.at("musicTwoRowItemRenderer")?.let(::twoRow)

    fun sections(contents: List<JsonElement>): List<Section> = contents.mapNotNull { section ->
        section.at("musicCarouselShelfRenderer")?.let { shelf ->
            val title = shelf.at("header", "musicCarouselShelfBasicHeaderRenderer", "title").text().orEmpty()
            Section(title, shelf.at("contents").list.mapNotNull(::any).distinctBy { it.id })
        } ?: section.at("musicShelfRenderer")?.let { shelf ->
            Section(shelf.at("title").text().orEmpty(), shelf.at("contents").list.mapNotNull(::any).distinctBy { it.id })
        }
    }.filter { it.items.isNotEmpty() }

    fun continuation(element: JsonElement?): Continuation? {
        element.findFirst("continuationItemRenderer")
            ?.at("continuationEndpoint", "continuationCommand", "token")?.str
            ?.let { return Continuation(it, false) }
        element.findFirst("nextContinuationData")?.at("continuation")?.str?.let { return Continuation(it, true) }
        return null
    }

    fun panelSong(r: JsonElement?): Song? {
        val id = r.at("videoId").str ?: return null
        val title = r.at("title").text() ?: return null
        val segments = segments(listOf(r.at("longBylineText", "runs").list))
        return Song(
            id = id,
            title = title,
            artists = artists(segments),
            album = album(segments),
            duration = parseDuration(r.at("lengthText").text()),
            thumbnail = thumbnail(r.at("thumbnail")),
            explicit = isExplicit(r.at("badges")),
        )
    }

    fun header(json: JsonElement?): JsonElement? =
        json.findFirst("musicResponsiveHeaderRenderer")
            ?: json.findFirst("musicDetailHeaderRenderer")
            ?: json.findFirst("musicImmersiveHeaderRenderer")
            ?: json.findFirst("musicVisualHeaderRenderer")
            ?: json.findFirst("musicEditablePlaylistDetailHeaderRenderer")
}

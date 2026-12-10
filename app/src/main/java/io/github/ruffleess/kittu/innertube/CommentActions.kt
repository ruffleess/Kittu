package io.github.ruffleess.kittu.innertube

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import java.net.URLDecoder
import java.util.Base64

object CommentActions {
    data class Found(val like: String? = null, val unlike: String? = null, val reply: String? = null)

    private val kinds = setOf("likeCommand", "unlikeCommand", "dislikeCommand", "undislikeCommand", "replyCommand")

    fun decode(token: String): String? = runCatching {
        val clean = URLDecoder.decode(token, "UTF-8").trim().replace('-', '+').replace('_', '/')
        val padded = clean + "=".repeat((4 - clean.length % 4) % 4)
        String(Base64.getDecoder().decode(padded), Charsets.ISO_8859_1)
    }.getOrNull()

    fun collect(json: JsonElement?, ids: Collection<String>): Map<String, Found> {
        val result = mutableMapOf<String, Found>()
        fun walk(element: JsonElement?, kind: String?) {
            when (element) {
                is JsonObject -> element.forEach { (key, value) ->
                    if (key == "createReplyParams") {
                        val params = value.str
                        val id = params?.let(::decode)?.let { text -> ids.firstOrNull { text.contains(it) } }
                        if (params != null && id != null) {
                            val found = result[id] ?: Found()
                            result[id] = found.copy(reply = found.reply ?: params)
                        }
                    } else if (key == "performCommentActionEndpoint") {
                        val action = value.at("action").str
                        val decoded = action?.let(::decode)
                        val id = decoded?.let { text -> ids.firstOrNull { text.contains(it) } }
                        if (action != null && id != null) {
                            val found = result[id] ?: Found()
                            result[id] = when (kind) {
                                "likeCommand" -> found.copy(like = found.like ?: action)
                                "unlikeCommand" -> found.copy(unlike = found.unlike ?: action)
                                else -> found
                            }
                        }
                    } else {
                        walk(value, if (key in kinds) key else kind)
                    }
                }
                is JsonArray -> element.forEach { walk(it, kind) }
                else -> Unit
            }
        }
        walk(json, null)
        return result
    }
}

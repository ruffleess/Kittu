package io.github.ruffleess.kittu.innertube

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.net.URLEncoder
import java.util.Base64

class CommentActionsTest {
    private fun token(type: Int, id: String): String {
        val bytes = byteArrayOf(0x08, type.toByte(), 0x1a, id.length.toByte()) + id.toByteArray()
        return URLEncoder.encode(Base64.getUrlEncoder().encodeToString(bytes), "UTF-8")
    }

    @Test
    fun findsNestedActionsByCommentId() {
        val like = token(5, "UgzAAA")
        val unlike = token(6, "UgzAAA")
        val other = token(5, "UgzBBB")
        val json = Json.parseToJsonElement(
            """
            {"frameworkUpdates":{"mutations":[
              {"payload":{"engagementToolbarSurfaceEntityPayload":{
                "likeCommand":{"innertubeCommand":{"commandExecutorCommand":{"commands":[
                  {"performCommentActionEndpoint":{"action":"$like"}}]}}},
                "unlikeCommand":{"innertubeCommand":{"performCommentActionEndpoint":{"action":"$unlike"}}}}}},
              {"payload":{"engagementToolbarSurfaceEntityPayload":{
                "likeCommand":{"innertubeCommand":{"performCommentActionEndpoint":{"action":"$other"}}}}}}
            ]}}
            """
        )
        val found = CommentActions.collect(json, listOf("UgzAAA", "UgzBBB", "UgzCCC"))
        assertEquals(like, found["UgzAAA"]?.like)
        assertEquals(unlike, found["UgzAAA"]?.unlike)
        assertEquals(other, found["UgzBBB"]?.like)
        assertNull(found["UgzCCC"])
    }

    @Test
    fun findsReplyParamsByCommentId() {
        val params = token(7, "UgzAAA")
        val json = Json.parseToJsonElement(
            """{"replyCommand":{"innertubeCommand":{"createCommentReplyDialogEndpoint":{"dialog":{"commentReplyDialogRenderer":{
              "replyButton":{"buttonRenderer":{"serviceEndpoint":{"createCommentReplyEndpoint":{"createReplyParams":"$params"}}}}}}}}}}"""
        )
        assertEquals(params, CommentActions.collect(json, listOf("UgzAAA"))["UgzAAA"]?.reply)
    }
}

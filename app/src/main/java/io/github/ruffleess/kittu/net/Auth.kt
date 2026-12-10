package io.github.ruffleess.kittu.net

import io.github.ruffleess.kittu.data.AccountStore
import okhttp3.Request
import okhttp3.Response
import java.security.MessageDigest

object Auth {
    const val ORIGIN = "https://music.youtube.com"

    fun parse(cookie: String): LinkedHashMap<String, String> {
        val map = LinkedHashMap<String, String>()
        cookie.split(";").forEach { part ->
            val index = part.indexOf('=')
            if (index > 0) map[part.substring(0, index).trim()] = part.substring(index + 1).trim()
        }
        return map
    }

    private fun sapisidHash(cookie: String): String? {
        val map = parse(cookie)
        val sapisid = map["SAPISID"] ?: map["__Secure-3PAPISID"] ?: return null
        val time = System.currentTimeMillis() / 1000
        val digest = MessageDigest.getInstance("SHA-1").digest("$time $sapisid $ORIGIN".toByteArray())
        return "SAPISIDHASH ${time}_" + digest.joinToString("") { "%02x".format(it) }
    }

    fun apply(builder: Request.Builder) {
        val account = AccountStore.account ?: return
        builder.header("Cookie", account.cookie)
        sapisidHash(account.cookie)?.let { builder.header("Authorization", it) }
        builder.header("X-Goog-AuthUser", "0")
        builder.header("X-Origin", ORIGIN)
        account.visitorData?.let { builder.header("X-Goog-Visitor-Id", it) }
    }

    fun absorb(response: Response) {
        val account = AccountStore.account ?: return
        val updates = response.headers("Set-Cookie").mapNotNull { header ->
            val pair = header.substringBefore(';')
            val index = pair.indexOf('=')
            if (index > 0) pair.substring(0, index).trim() to pair.substring(index + 1).trim() else null
        }
        if (updates.isEmpty()) return
        val map = parse(account.cookie)
        var changed = false
        for ((name, value) in updates) {
            if (value.isEmpty() || value == "EXPIRED") continue
            if (map[name] != value) {
                map[name] = value
                changed = true
            }
        }
        if (changed) AccountStore.updateCookie(map.entries.joinToString("; ") { "${it.key}=${it.value}" })
    }
}

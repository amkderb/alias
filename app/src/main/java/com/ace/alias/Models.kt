package com.ace.alias

import org.json.JSONArray
import org.json.JSONObject

data class AliasUser(
    val id: String,
    val name: String,
    val isOwner: Boolean,
    val lastSeen: String
)

data class Suggestion(val name: String, val group: Boolean)

data class AliasThread(
    val id: String,
    val userId: String,
    val nickname: String,
    val resolvedName: String?,
    val mode: String?,
    val resolved: Boolean,
    val accent: String?,
    val emoji: String?,
    val isGroup: Boolean,
    val isPally: Boolean,
    val suggestions: List<Suggestion>,
    val createdAt: String
)

data class AliasMessage(
    val id: Long,
    val threadId: String,
    val role: String,
    val text: String,
    val delivered: Boolean,
    val createdAt: String
)

fun parseThread(o: JSONObject): AliasThread {
    val sug = ArrayList<Suggestion>()
    val arr = o.optJSONArray("suggestions")
    if (arr != null) {
        for (i in 0 until arr.length()) {
            val e = arr.opt(i)
            if (e is JSONObject) {
                sug.add(Suggestion(e.optString("name"), e.optBoolean("group", false)))
            } else if (e is String) {
                sug.add(Suggestion(e, false))
            }
        }
    }
    val resolvedName = if (o.isNull("resolved_name")) null else o.optString("resolved_name")
    val mode = if (o.isNull("mode")) null else o.optString("mode")
    val accent = if (o.isNull("accent")) null else o.optString("accent")
    val emoji = if (o.isNull("emoji")) null else o.optString("emoji")
    return AliasThread(
        id = o.getString("id"),
        userId = o.optString("user_id"),
        nickname = o.optString("nickname", "?"),
        resolvedName = resolvedName,
        mode = mode,
        resolved = o.optBoolean("resolved", false),
        accent = accent,
        emoji = emoji,
        isGroup = o.optBoolean("is_group", false),
        isPally = o.optBoolean("is_pally", false),
        suggestions = sug,
        createdAt = o.optString("created_at")
    )
}

fun parseThreads(text: String): List<AliasThread> {
    val out = ArrayList<AliasThread>()
    try {
        val arr = JSONArray(text)
        for (i in 0 until arr.length()) out.add(parseThread(arr.getJSONObject(i)))
    } catch (e: Exception) {
        // ignore bad cache
    }
    return out
}

fun parseMessages(text: String): List<AliasMessage> {
    val out = ArrayList<AliasMessage>()
    try {
        val arr = JSONArray(text)
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(
                AliasMessage(
                    id = o.optLong("id"),
                    threadId = o.optString("thread_id"),
                    role = o.optString("role"),
                    text = o.optString("text"),
                    delivered = o.optBoolean("delivered", false),
                    createdAt = o.optString("created_at")
                )
            )
        }
    } catch (e: Exception) {
        // ignore
    }
    return out
}

data class AliasContact(val name: String, val isGroup: Boolean)

fun parseContacts(text: String): List<AliasContact> {
    val out = ArrayList<AliasContact>()
    try {
        val arr = JSONArray(text)
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val n = o.optString("name")
            if (n.isNotBlank()) out.add(AliasContact(n, o.optBoolean("is_group", false)))
        }
    } catch (e: Exception) {
        // ignore bad response
    }
    return out
}

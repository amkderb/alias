package com.ace.alias

import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object Api {
    const val BASE = "https://wwomsattpwhyddvweutj.supabase.co"
    const val KEY = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6Ind3b21zYXR0cHdoeWRkdndldXRqIiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTcyNzMzNTQsImV4cCI6MjExMjg0OTM1NH0.mueDye9X5kfTfr4zJKzukoFoJgzoJZ2NBXBa6E8AATQ"

    private fun req(
        method: String,
        path: String,
        body: JSONObject? = null,
        prefer: String? = null
    ): String {
        val c = URL(BASE + "/rest/v1/" + path).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 15000
        c.readTimeout = 20000
        c.setRequestProperty("apikey", KEY)
        c.setRequestProperty("Authorization", "Bearer $KEY")
        c.setRequestProperty("Content-Type", "application/json")
        if (prefer != null) c.setRequestProperty("Prefer", prefer)
        if (body != null) {
            c.doOutput = true
            OutputStreamWriter(c.outputStream, "UTF-8").use { it.write(body.toString()) }
        }
        val code = c.responseCode
        val stream = if (code in 200..299) c.inputStream else c.errorStream
        val text = try {
            stream?.bufferedReader()?.use { it.readText() } ?: ""
        } catch (e: Exception) {
            ""
        }
        c.disconnect()
        if (code !in 200..299) throw RuntimeException("HTTP $code: " + text.take(160))
        return text
    }

    fun nowIso(): String {
        val f = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        f.timeZone = TimeZone.getTimeZone("UTC")
        return f.format(Date())
    }

    fun createUser(id: String, name: String, isOwner: Boolean) {
        val j = JSONObject()
            .put("id", id)
            .put("name", name)
            .put("is_owner", isOwner)
            .put("last_seen", nowIso())
        req("POST", "alias_users", j)
    }

    fun touchUser(id: String, name: String) {
        val j = JSONObject().put("name", name).put("last_seen", nowIso())
        req("PATCH", "alias_users?id=eq.$id", j)
    }

    fun listUsers(): List<AliasUser> {
        val t = req("GET", "alias_users?select=*&order=last_seen.desc&limit=100")
        val arr = JSONArray(t)
        val out = ArrayList<AliasUser>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(
                AliasUser(
                    o.getString("id"),
                    o.optString("name"),
                    o.optBoolean("is_owner"),
                    o.optString("last_seen")
                )
            )
        }
        return out
    }

    fun insertThread(
        id: String,
        userId: String,
        nickname: String,
        isPally: Boolean,
        mode: String?,
        resolved: Boolean,
        accent: String?,
        emoji: String?
    ) {
        val j = JSONObject()
            .put("id", id)
            .put("user_id", userId)
            .put("nickname", nickname)
            .put("is_pally", isPally)
            .put("resolved", resolved)
        if (mode != null) j.put("mode", mode)
        if (accent != null) j.put("accent", accent)
        if (emoji != null) j.put("emoji", emoji)
        req("POST", "alias_threads", j, "return=representation")
    }

    fun threadJson(userId: String): String =
        req("GET", "alias_threads?user_id=eq.$userId&select=*&order=created_at.asc")

    fun threadById(id: String): AliasThread? {
        val t = req("GET", "alias_threads?id=eq.$id&select=*&limit=1")
        val arr = JSONArray(t)
        if (arr.length() == 0) return null
        return parseThread(arr.getJSONObject(0))
    }

    fun updateThread(id: String, fields: JSONObject) {
        req("PATCH", "alias_threads?id=eq.$id", fields)
    }

    fun insertMessage(threadId: String, role: String, text: String, delivered: Boolean): Long {
        val j = JSONObject()
            .put("thread_id", threadId)
            .put("role", role)
            .put("text", text)
            .put("delivered", delivered)
        val res = req("POST", "alias_messages", j, "return=representation")
        val arr = JSONArray(res)
        if (arr.length() > 0) return arr.getJSONObject(0).optLong("id")
        return 0L
    }

    fun messagesJson(threadId: String): String =
        req("GET", "alias_messages?thread_id=eq.$threadId&select=*&order=id.asc&limit=300")

    fun deleteMessage(id: Long) {
        req("DELETE", "alias_messages?id=eq.$id")
    }

    fun deleteThread(id: String) {
        req("DELETE", "alias_threads?id=eq.$id")
    }

    fun deleteAllThreads(userId: String) {
        req("DELETE", "alias_threads?user_id=eq.$userId")
    }

    fun contactsJson(): String =
        req("GET", "alias_contacts?select=*&order=name.asc&limit=500")

    fun lastMessage(threadId: String): AliasMessage? {
        val t = req("GET", "alias_messages?thread_id=eq.$threadId&select=*&order=id.desc&limit=1")
        val arr = JSONArray(t)
        if (arr.length() == 0) return null
        val o = arr.getJSONObject(0)
        return AliasMessage(
            id = o.optLong("id"),
            threadId = o.optString("thread_id"),
            role = o.optString("role"),
            text = o.optString("text"),
            delivered = o.optBoolean("delivered", false),
            createdAt = o.optString("created_at")
        )
    }

    fun unreadCount(threadId: String, afterId: Long): Int {
        val t = req("GET", "alias_messages?thread_id=eq.$threadId&id=gt.$afterId&role=neq.user&select=id")
        return JSONArray(t).length()
    }
}

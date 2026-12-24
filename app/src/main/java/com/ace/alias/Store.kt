package com.ace.alias

import android.content.Context
import java.security.MessageDigest

class Store(context: Context) {
    private val prefs = context.getSharedPreferences("alias_prefs", Context.MODE_PRIVATE)

    val signedIn: Boolean get() = prefs.getBoolean("signed_in", false)
    val userId: String get() = prefs.getString("user_id", "") ?: ""
    val userName: String get() = prefs.getString("user_name", "") ?: ""
    val isOwner: Boolean get() = prefs.getBoolean("is_owner", false)
    val codeHash: String get() = prefs.getString("code_hash", "") ?: ""
    val soundOn: Boolean get() = prefs.getBoolean("sound_on", true)
    val pallyThreadId: String get() = prefs.getString("pally_thread_id", "") ?: ""
    val pendingSignup: Boolean get() = prefs.getBoolean("pending_signup", false)
    val threadsCache: String get() = prefs.getString("threads_cache", "") ?: ""

    fun saveSignup(id: String, name: String, code: String, owner: Boolean, pallyId: String) {
        prefs.edit()
            .putBoolean("signed_in", true)
            .putString("user_id", id)
            .putString("user_name", name)
            .putBoolean("is_owner", owner)
            .putString("code_hash", hash(code))
            .putString("pally_thread_id", pallyId)
            .putBoolean("pending_signup", true)
            .apply()
    }

    fun markSynced() {
        prefs.edit().putBoolean("pending_signup", false).apply()
    }

    fun saveCode(code: String) {
        prefs.edit().putString("code_hash", hash(code)).apply()
    }

    fun setSound(on: Boolean) {
        prefs.edit().putBoolean("sound_on", on).apply()
    }

    fun saveThreadsCache(json: String) {
        prefs.edit().putString("threads_cache", json).apply()
    }

    fun clearCache() {
        prefs.edit().remove("threads_cache").apply()
    }

    fun resetAll() {
        prefs.edit().clear().apply()
    }

    fun checkCode(code: String): Boolean = hash(code) == codeHash

    companion object {
        fun hash(code: String): String {
            val md = MessageDigest.getInstance("SHA-256")
            val bytes = md.digest(("alias:" + code).toByteArray())
            return bytes.joinToString("") { "%02x".format(it) }
        }
    }

    fun pinnedIds(): Set<String> = (prefs.getStringSet("pinned_threads", emptySet()) ?: emptySet()).toSet()

    fun isPinned(threadId: String): Boolean = pinnedIds().contains(threadId)

    fun togglePin(threadId: String): Boolean {
        val cur = pinnedIds().toMutableSet()
        val pinned = if (cur.contains(threadId)) {
            cur.remove(threadId)
            false
        } else {
            cur.add(threadId)
            true
        }
        prefs.edit().putStringSet("pinned_threads", cur).apply()
        return pinned
    }

    fun lastRead(threadId: String): Long = prefs.getLong("last_read_" + threadId, 0L)

    fun setLastRead(threadId: String, msgId: Long) {
        if (msgId > lastRead(threadId)) {
            prefs.edit().putLong("last_read_" + threadId, msgId).apply()
        }
    }

    fun setReaction(messageId: Long, emoji: String) {
        if (emoji.isEmpty()) prefs.edit().remove("react_$messageId").apply()
        else prefs.edit().putString("react_$messageId", emoji).apply()
    }

    fun reaction(messageId: Long): String = prefs.getString("react_$messageId", "") ?: ""
}

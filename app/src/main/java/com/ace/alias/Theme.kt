package com.ace.alias

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val Bg = Color(0xFF020604)
val Panel = Color(0xFF06110B)
val Panel2 = Color(0xFF0A1A10)
val Green = Color(0xFF00FF66)
val GreenDim = Color(0xFF1F9F55)
val GreenFaint = Color(0xFF0C3A1E)
val Ink = Color(0xFFB9FFD2)
val Amber = Color(0xFFFFB000)
val Danger = Color(0xFFFF3355)
val Cyan = Color(0xFF00E5FF)
val Magenta = Color(0xFFFF2BD6)

val TermFont = FontFamily.Monospace

val termStyle = TextStyle(
    fontFamily = TermFont,
    fontWeight = FontWeight.Bold,
    color = Green,
    fontSize = 15.sp,
    letterSpacing = 1.sp
)

val doodleEmojis = listOf(
    "❤️", "🍌", "🐘", "🐸", "🦊", "🐼", "🍕", "👾", "🛸", "🐙", "🌵", "🍩",
    "⚡", "🎧", "🕶️", "🐍", "🦖", "🍒", "🎲", "🧊", "🍔", "🦈", "🐝", "🍉",
    "🌙", "⭐", "🔥", "🌈", "🦋", "🐢", "🐧", "🦁", "🍟", "🍫", "🎮", "🎯",
    "🚀", "👻", "🤖", "💀", "🧠", "🎸", "🏀", "🎈", "🍋", "🦉", "🌸", "💎"
)

val accentPalette = listOf(
    "#00FF88", "#23D5D5", "#B388FF", "#FFD54F", "#FF7043", "#4FC3F7",
    "#E040FB", "#7CFC00", "#FF5C9E", "#FF8A65", "#64FFDA", "#F06292",
    "#FFAB40", "#40C4FF", "#B2FF59", "#EA80FC"
)

fun looksLikeEmoji(s: String): Boolean {
    val t = s.trim()
    if (t.isEmpty()) return false
    var i = 0
    var count = 0
    while (i < t.length) {
        val cp = t.codePointAt(i)
        val isEmoji = cp >= 0x1F000 || cp in 0x2600..0x27BF || cp == 0x2764 || cp == 0x2B50 || cp == 0x2705
        if (isEmoji) count++
        i += Character.charCount(cp)
    }
    return count > 0 && count <= 4 && t.length <= 12
}

fun autoEmoji(seed: String): String {
    val s = seed.trim()
    if (looksLikeEmoji(s)) return s
    val h = (s.ifEmpty { "x" }.hashCode() and 0x7fffffff) % doodleEmojis.size
    return doodleEmojis[h]
}

fun autoAccentHex(nickname: String, resolvedName: String?): String {
    val l = ((resolvedName ?: "") + " " + nickname).lowercase()
    return when {
        l.contains("yumna") -> "#FFB300"
        l.contains("hala") -> "#8E1B1B"
        l.contains("talya") || l.contains("talia") -> "#6E6E6E"
        nickname.contains("\u2764") || nickname.contains("💗") || nickname.contains("💖") ||
            nickname.contains("🩷") || l.contains("bergandy") -> "#FF5C9E"
        else -> accentPalette[(((resolvedName ?: "") + nickname).hashCode() and 0x7fffffff) % accentPalette.size]
    }
}

fun accentColor(hex: String?): Color {
    if (hex.isNullOrBlank()) return Green
    return try {
        Color(android.graphics.Color.parseColor(hex))
    } catch (e: Exception) {
        Green
    }
}

fun threadAccent(t: AliasThread): Color =
    accentColor(t.accent ?: autoAccentHex(t.nickname, t.resolvedName))

fun threadEmoji(t: AliasThread): String =
    if (!t.emoji.isNullOrBlank()) t.emoji else autoEmoji(t.nickname)

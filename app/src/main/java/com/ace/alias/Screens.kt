package com.ace.alias

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

sealed class Screen {
    object Chats : Screen()
    object NewChat : Screen()
    data class Chat(val threadId: String) : Screen()
    data class Profile(val threadId: String) : Screen()
    object Friends : Screen()
    object Settings : Screen()
}

fun parseIso(s: String): Long {
    return try {
        val clean = s.trim().take(19)
        val f = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
        f.timeZone = TimeZone.getTimeZone("UTC")
        f.parse(clean)?.time ?: 0L
    } catch (e: Exception) {
        0L
    }
}

fun isOnline(lastSeen: String): Boolean {
    val t = parseIso(lastSeen)
    if (t == 0L) return false
    return System.currentTimeMillis() - t < 120000L
}

fun agoText(lastSeen: String): String {
    val t = parseIso(lastSeen)
    if (t == 0L) return "unknown"
    val mins = (System.currentTimeMillis() - t) / 60000L
    return when {
        mins < 1 -> "just now"
        mins < 60 -> "$mins min ago"
        mins < 1440 -> "${mins / 60} h ago"
        else -> "${mins / 1440} d ago"
    }
}

fun clockText(iso: String): String {
    val t = parseIso(iso)
    if (t == 0L) return ""
    val f = SimpleDateFormat("HH:mm", Locale.US)
    f.timeZone = TimeZone.getDefault()
    return f.format(Date(t))
}

fun dateText(iso: String): String {
    val t = parseIso(iso)
    if (t == 0L) return "—"
    val f = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
    f.timeZone = TimeZone.getDefault()
    return f.format(Date(t))
}

// The relay checks at the top of every hour, 08:00 to 23:00 Cairo time.
fun nextCheckText(nowMs: Long): String {
    val cal = Calendar.getInstance()
    cal.timeInMillis = nowMs
    val h = cal.get(Calendar.HOUR_OF_DAY)
    val m = cal.get(Calendar.MINUTE)
    if (h in 8..23 && m == 0) return "PALLY CHECKS AT THE TOP OF THE HOUR · CHECKING NOW"
    val mins = when {
        h in 7..22 -> 60 - m
        h == 23 -> (24 - 23 + 8) * 60 - m
        else -> (8 - h) * 60 - m
    }
    val label = if (mins >= 60) "${mins / 60}H ${mins % 60}M" else "${mins}M"
    return "PALLY CHECKS AT THE TOP OF THE HOUR · NEXT IN $label"
}

fun copyText(ctx: Context, text: String) {
    try {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("alias", text))
    } catch (e: Exception) {
    }
}

@Composable
fun AliasApp(store: Store) {
    var signedIn by remember { mutableStateOf(store.signedIn) }
    var locked by remember { mutableStateOf(store.signedIn) }
    var screen by remember { mutableStateOf<Screen>(Screen.Chats) }
    var soundOn by remember { mutableStateOf(store.soundOn) }

    LaunchedEffect(Unit) { Sfx.enabled = store.soundOn }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && store.signedIn) {
                locked = true
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    Box(Modifier.fillMaxSize().background(Bg).systemBarsPadding()) {
        when {
            !signedIn -> SignUpScreen(store) {
                signedIn = true
                locked = false
                screen = Screen.Chats
            }

            locked -> LockScreen(store) { locked = false }

            else -> when (val s = screen) {
                is Screen.Chats -> ChatsScreen(
                    store,
                    onOpen = { screen = Screen.Chat(it.id) },
                    onNew = { screen = Screen.NewChat },
                    onFriends = { screen = Screen.Friends },
                    onSettings = { screen = Screen.Settings }
                )

                is Screen.NewChat -> NewChatScreen(
                    store,
                    onBack = { screen = Screen.Chats },
                    onCreated = { screen = Screen.Chat(it) }
                )

                is Screen.Chat -> ChatScreen(
                    store,
                    s.threadId,
                    onBack = { screen = Screen.Chats },
                    onProfile = { screen = Screen.Profile(s.threadId) }
                )

                is Screen.Profile -> ProfileScreen(
                    store,
                    s.threadId,
                    onBack = { screen = Screen.Chat(s.threadId) }
                )

                is Screen.Friends -> FriendsScreen(store) { screen = Screen.Chats }

                is Screen.Settings -> SettingsScreen(
                    store,
                    onBack = { screen = Screen.Chats },
                    onLock = { locked = true },
                    soundOn = soundOn,
                    onSound = {
                        soundOn = it
                        store.setSound(it)
                        Sfx.enabled = it
                    }
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Shared terminal widgets
// ---------------------------------------------------------------------------

@Composable
fun TermButton(
    label: String,
    modifier: Modifier = Modifier,
    color: Color = Green,
    enabled: Boolean = true,
    fontSize: Int = 13,
    onClick: () -> Unit
) {
    Box(
        modifier
            .clip(RoundedCornerShape(2.dp))
            .background(Panel)
            .border(1.dp, if (enabled) color else GreenFaint)
            .clickable(enabled = enabled) {
                Sfx.click()
                onClick()
            }
            .padding(horizontal = 10.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (enabled) color else GreenFaint,
            fontSize = fontSize.sp,
            fontFamily = TermFont,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp
        )
    }
}

@Composable
fun HackField(
    value: String,
    onChange: (String) -> Unit,
    desc: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    numeric: Boolean = false,
    maxLen: Int = 120,
    imeAction: ImeAction = ImeAction.Done,
    onSend: (() -> Unit)? = null
) {
    Box(
        modifier
            .background(Panel)
            .border(1.dp, GreenFaint)
            .padding(horizontal = 10.dp, vertical = 12.dp)
    ) {
        if (value.isEmpty()) {
            Text(placeholder, color = GreenDim, fontSize = 13.sp, fontFamily = TermFont)
        }
        BasicTextField(
            value = value,
            onValueChange = { v ->
                var nv = if (numeric) v.filter { it.isDigit() } else v
                if (nv.length > maxLen) nv = nv.take(maxLen)
                onChange(nv)
            },
            singleLine = true,
            textStyle = termStyle.copy(fontSize = 14.sp, color = Green),
            cursorBrush = SolidColor(Green),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = desc },
            keyboardOptions = KeyboardOptions(
                keyboardType = if (numeric) KeyboardType.NumberPassword else KeyboardType.Text,
                imeAction = imeAction
            ),
            keyboardActions = KeyboardActions(
                onDone = { onSend?.invoke() },
                onSend = { onSend?.invoke() }
            )
        )
    }
}

@Composable
fun TopHeader(title: String, onBack: (() -> Unit)? = null, trailing: @Composable RowScope.() -> Unit = {}) {
    val trans = rememberInfiniteTransition(label = "crt")
    val tick by trans.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Restart),
        label = "tick"
    )
    val blink by trans.animateFloat(
        initialValue = 0.12f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(520, easing = LinearEasing), RepeatMode.Reverse),
        label = "blink"
    )
    val glitch = tick > 0.9f
    Row(
        Modifier.fillMaxWidth().background(Panel).padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(2.dp))
                    .clickable { Sfx.click(); onBack() }
                    .semantics { contentDescription = "back" }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text("←", color = Green, fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFamily = TermFont)
            }
        }
        Row(Modifier.weight(1f).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
                if (glitch) {
                    Text(
                        title,
                        style = termStyle.copy(fontSize = 14.sp, color = Danger.copy(alpha = 0.55f)),
                        modifier = Modifier.offset(x = 2.dp, y = 1.dp).clearAndSetSemantics { }
                    )
                    Text(
                        title,
                        style = termStyle.copy(fontSize = 14.sp, color = Cyan.copy(alpha = 0.55f)),
                        modifier = Modifier.offset(x = (-2).dp, y = (-1).dp).clearAndSetSemantics { }
                    )
                }
                Text(
                    title,
                    style = termStyle.copy(fontSize = 14.sp),
                    modifier = Modifier.clearAndSetSemantics { contentDescription = title }
                )
            }
            Text(
                "▌",
                color = Green,
                fontSize = 14.sp,
                fontFamily = TermFont,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.alpha(blink)
            )
        }
        trailing()
    }
}

@Composable
fun SectionLabel(text: String) {
    Text(
        text,
        color = Amber,
        fontSize = 11.sp,
        fontFamily = TermFont,
        fontWeight = FontWeight.Bold,
        letterSpacing = 2.sp,
        modifier = Modifier.padding(top = 6.dp)
    )
}

@Composable
fun BootLines(lines: List<String>, skippable: Boolean = false) {
    var shown by remember { mutableStateOf("") }
    var skipped by remember { mutableStateOf(false) }
    val full = lines.joinToString("\n")
    LaunchedEffect(Unit) {
        var acc = ""
        for (line in lines) {
            for (ch in line) {
                if (skipped) return@LaunchedEffect
                acc += ch
                shown = acc
                if (acc.length % 4 == 0) Sfx.click()
                delay(10)
            }
            acc += "\n"
            shown = acc
            delay(70)
        }
    }
    LaunchedEffect(skipped) {
        if (skipped) shown = full
    }
    Column {
        Text(
            shown,
            color = GreenDim,
            fontSize = 11.sp,
            fontFamily = TermFont,
            lineHeight = 16.sp,
            modifier = Modifier.clickable(enabled = skippable && !skipped) {
                Sfx.click()
                skipped = true
            }
        )
        if (skippable && !skipped) {
            Text(
                "TAP TO SKIP",
                color = GreenDim,
                fontSize = 9.sp,
                fontFamily = TermFont,
                modifier = Modifier.clickable {
                    Sfx.click()
                    skipped = true
                }.padding(top = 2.dp)
            )
        }
    }
}


@Composable
fun ScreenFrame(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(Bg)) {
        MatrixRain(Modifier.fillMaxSize(), intensity = 0.5f)
        Box(Modifier.fillMaxSize().background(Color(0xB3020604))) { content() }
        Scanlines(Modifier.fillMaxSize())
        CrtBand(Modifier.fillMaxSize())
    }
}

@Composable
fun CrtBand(modifier: Modifier = Modifier) {
    val trans = rememberInfiniteTransition(label = "crtband")
    val p by trans.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(6000, easing = LinearEasing), RepeatMode.Restart),
        label = "bandp"
    )
    Canvas(modifier) {
        val y = size.height * p
        drawRect(
            color = Color(0x1400FF66),
            topLeft = Offset(0f, y),
            size = Size(size.width, 24f)
        )
    }
}

// ---------------------------------------------------------------------------
// Sign up
// ---------------------------------------------------------------------------

@Composable
fun SignUpScreen(store: Store, onDone: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }

    fun submit() {
        val n = name.trim()
        if (n.isEmpty()) {
            error = "NAME REQUIRED"
            Sfx.error()
            return
        }
        if (code.length != 4) {
            error = "ENTRY CODE MUST BE 4 DIGITS"
            Sfx.error()
            return
        }
        val owner = n.lowercase() == "ace" || n.lowercase() == "ahmed"
        val id = UUID.randomUUID().toString()
        val pallyId = UUID.randomUUID().toString()
        store.saveSignup(id, n, code, owner, pallyId)
        Sfx.beep()
        onDone()
    }

    ScreenFrame {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            BootLines(
                listOf(
                    "ALIAS SECURE TERMINAL v1.1",
                    "> boot relay ............... OK",
                    "> cipher layer ............. ACTIVE",
                    "> channel map .............. READY",
                    "> awaiting identity"
                ),
                skippable = true
            )
            Spacer(Modifier.height(8.dp))
            Text("ALIAS", color = Green, fontSize = 46.sp, fontFamily = TermFont, fontWeight = FontWeight.Bold, letterSpacing = 10.sp)
            Text("PRIVATE CHANNEL TERMINAL", color = GreenDim, fontSize = 11.sp, fontFamily = TermFont, letterSpacing = 3.sp)
            Spacer(Modifier.height(8.dp))
            SectionLabel("IDENTITY")
            HackField(
                name,
                { name = it },
                desc = "Name field",
                placeholder = "type your name",
                maxLen = 30,
                modifier = Modifier.fillMaxWidth()
            )
            SectionLabel("ENTRY CODE · 4 DIGITS")
            HackField(
                code,
                { code = it },
                desc = "Entry code field",
                placeholder = "••••",
                numeric = true,
                maxLen = 4,
                modifier = Modifier.fillMaxWidth(),
                onSend = { submit() }
            )
            if (error.isNotEmpty()) {
                Text(error, color = Danger, fontSize = 12.sp, fontFamily = TermFont)
            }
            TermButton("> CREATE ACCOUNT", Modifier.fillMaxWidth(), Green, fontSize = 15) { submit() }
            Text(
                "the 4-digit code locks this terminal. change it later in settings.",
                color = GreenDim,
                fontSize = 10.sp,
                fontFamily = TermFont
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Lock screen
// ---------------------------------------------------------------------------

@Composable
fun LockScreen(store: Store, onUnlock: () -> Unit) {
    var entered by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }

    fun press(d: String) {
        Sfx.click()
        if (entered.length >= 4) return
        error = ""
        entered += d
        if (entered.length == 4) {
            if (store.checkCode(entered)) {
                Sfx.beep()
                onUnlock()
            } else {
                error = "WRONG CODE"
                Sfx.error()
                entered = ""
            }
        }
    }

    ScreenFrame {
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("ALIAS", color = Green, fontSize = 44.sp, fontFamily = TermFont, fontWeight = FontWeight.Bold, letterSpacing = 10.sp)
            Text("TERMINAL LOCKED", color = GreenDim, fontSize = 11.sp, fontFamily = TermFont, letterSpacing = 3.sp)
            Spacer(Modifier.height(18.dp))
            Text("ENTER ENTRY CODE", color = Amber, fontSize = 12.sp, fontFamily = TermFont, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                for (i in 0 until 4) {
                    Text(
                        if (i < entered.length) "●" else "○",
                        color = if (i < entered.length) Green else GreenDim,
                        fontSize = 24.sp,
                        fontFamily = TermFont,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(if (error.isNotEmpty()) error else " ", color = Danger, fontSize = 12.sp, fontFamily = TermFont, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            val keys = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9"),
                listOf("CLR", "0", "DEL")
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (row in keys) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (k in row) {
                            Box(
                                Modifier
                                    .width(78.dp)
                                    .height(56.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(Panel)
                                    .border(1.dp, GreenFaint)
                                    .clickable {
                                        when (k) {
                                            "CLR" -> {
                                                Sfx.click()
                                                entered = ""
                                                error = ""
                                            }

                                            "DEL" -> {
                                                Sfx.click()
                                                if (entered.isNotEmpty()) entered = entered.dropLast(1)
                                            }

                                            else -> press(k)
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(k, color = Green, fontSize = if (k.length > 1) 12.sp else 20.sp, fontFamily = TermFont, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Chat list
// ---------------------------------------------------------------------------

suspend fun syncAccount(store: Store) {
    if (!store.pendingSignup) return
    try {
        try {
            Api.createUser(store.userId, store.userName, store.isOwner)
        } catch (e: Exception) {
        }
        try {
            Api.insertThread(store.pallyThreadId, store.userId, "Pally", true, "pally", true, "#00FF66", "💬")
        } catch (e: Exception) {
        }
        val list = parseThreads(Api.threadJson(store.userId))
        if (list.any { it.isPally }) store.markSynced()
    } catch (e: Exception) {
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatsScreen(
    store: Store,
    onOpen: (AliasThread) -> Unit,
    onNew: () -> Unit,
    onFriends: () -> Unit,
    onSettings: () -> Unit
) {
    var threads by remember { mutableStateOf(parseThreads(store.threadsCache)) }
    var err by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var unread by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var lastMsgs by remember { mutableStateOf<Map<String, AliasMessage?>>(emptyMap()) }
    var pinnedTick by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        var iter = 0
        while (true) {
            try {
                val res = withContext(Dispatchers.IO) {
                    syncAccount(store)
                    var txt = Api.threadJson(store.userId)
                    var parsed = parseThreads(txt)
                    if (parsed.none { it.isPally }) {
                        val pid = store.pallyThreadId.ifEmpty { UUID.randomUUID().toString() }
                        try {
                            Api.insertThread(pid, store.userId, "Pally", true, "pally", true, "#00FF66", "💬")
                        } catch (e: Exception) {
                        }
                        txt = Api.threadJson(store.userId)
                        parsed = parseThreads(txt)
                    }
                    store.saveThreadsCache(txt)
                    val un = HashMap<String, Int>()
                    val last = HashMap<String, AliasMessage?>()
                    for (t in parsed) {
                        try {
                            last[t.id] = Api.lastMessage(t.id)
                        } catch (e: Exception) {
                        }
                        try {
                            un[t.id] = Api.unreadCount(t.id, store.lastRead(t.id))
                        } catch (e: Exception) {
                        }
                    }
                    Triple(parsed, un, last)
                }
                threads = res.first
                unread = res.second
                lastMsgs = res.third
                err = ""
            } catch (e: Exception) {
                err = "RELAY OFFLINE — RETRYING"
            }
            iter++
            if (iter % 4 == 0) {
                try {
                    withContext(Dispatchers.IO) { Api.touchUser(store.userId, store.userName) }
                } catch (e: Exception) {
                }
            }
            delay(4000)
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().background(Panel).padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "ALIAS // ${store.userName.uppercase()}",
                style = termStyle.copy(fontSize = 12.sp),
                modifier = Modifier.weight(1f)
            )
            TermButton("FRIENDS", fontSize = 10, onClick = onFriends)
            Spacer(Modifier.width(6.dp))
            TermButton("SETTINGS", fontSize = 10, onClick = onSettings)
        }
        if (err.isNotEmpty()) {
            Text(err, color = Amber, fontSize = 11.sp, fontFamily = TermFont, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
        }
        HackField(
            search,
            { search = it },
            desc = "Chat search field",
            placeholder = "SEARCH CHATS",
            maxLen = 40,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)
        )
        val q = search.trim().lowercase()
        val ordered = threads
            .filter { t ->
                q.isEmpty() || t.nickname.lowercase().contains(q) ||
                    (!t.resolvedName.isNullOrBlank() && t.resolvedName.lowercase().contains(q))
            }
            .sortedWith(
                compareByDescending<AliasThread> { it.isPally }
                    .thenByDescending { if (pinnedTick >= 0) store.isPinned(it.id) else false }
                    .thenBy { it.createdAt }
            )
        if (ordered.isEmpty()) {
            Text(
                "NO MATCHES",
                color = GreenDim,
                fontSize = 11.sp,
                fontFamily = TermFont,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(ordered) { t ->
                val accent = threadAccent(t)
                val resolvedLabel = if (!t.resolvedName.isNullOrBlank() && t.resolvedName != t.nickname) " (${t.resolvedName})" else ""
                val sub = when {
                    t.isPally -> "PX CHANNEL · TALK TO PALLY"
                    !t.resolved -> "RESOLVING CONTACT..."
                    t.mode == "like" -> "TALK LIKE ${if (t.isGroup) "THE GROUP" else "THEM"}"
                    t.mode == "about" -> "TALK ABOUT ${if (t.isGroup) "THE GROUP" else "THEM"}"
                    else -> "CHOOSE A MODE"
                }
                val isPinned = if (pinnedTick >= 0) store.isPinned(t.id) else false
                val last = lastMsgs[t.id]
                val un = unread[t.id] ?: 0
                val preview = when {
                    last == null -> ""
                    last.role == "user" -> "YOU: " + last.text.replace("\n", " ").take(70)
                    else -> last.text.replace("\n", " ").take(70)
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .background(Panel)
                        .border(1.dp, if (t.isPally) Green else accent)
                        .combinedClickable(
                            onClick = { Sfx.click(); onOpen(t) },
                            onLongClick = {
                                Sfx.click()
                                store.togglePin(t.id)
                                pinnedTick++
                            }
                        )
                        .padding(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(42.dp).border(1.dp, accent).semantics { contentDescription = "avatar" },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(threadEmoji(t), fontSize = 22.sp)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                t.nickname.uppercase() + resolvedLabel.uppercase(),
                                color = if (t.isPally) Green else accent,
                                fontSize = 15.sp,
                                fontFamily = TermFont,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                            Text(sub, color = GreenDim, fontSize = 10.sp, fontFamily = TermFont)
                            if (preview.isNotEmpty()) {
                                Text(
                                    preview,
                                    color = Ink.copy(alpha = 0.8f),
                                    fontSize = 11.sp,
                                    fontFamily = TermFont,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            if (last != null) {
                                Text(clockText(last.createdAt), color = GreenDim, fontSize = 9.sp, fontFamily = TermFont)
                            }
                            if (un > 0) {
                                Box(Modifier.padding(top = 4.dp).background(Danger).padding(horizontal = 6.dp, vertical = 2.dp)) {
                                    Text(un.toString(), color = Color.White, fontSize = 10.sp, fontFamily = TermFont, fontWeight = FontWeight.Bold)
                                }
                            }
                            if (t.isPally) {
                                Text("PINNED", color = Green, fontSize = 9.sp, fontFamily = TermFont, fontWeight = FontWeight.Bold)
                            } else if (isPinned) {
                                Text("PINNED", color = Amber, fontSize = 9.sp, fontFamily = TermFont, fontWeight = FontWeight.Bold)
                            } else if (t.isGroup) {
                                Text("GROUP", color = accent, fontSize = 9.sp, fontFamily = TermFont, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
        Box(Modifier.padding(10.dp)) {
            TermButton("+ NEW CHAT", Modifier.fillMaxWidth(), Green, fontSize = 15, onClick = onNew)
        }
    }
}

// ---------------------------------------------------------------------------
// New chat
// ---------------------------------------------------------------------------

@Composable
fun NewChatScreen(store: Store, onBack: () -> Unit, onCreated: (String) -> Unit) {
    var nick by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var contacts by remember { mutableStateOf<List<AliasContact>>(emptyList()) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        try {
            contacts = withContext(Dispatchers.IO) { parseContacts(Api.contactsJson()) }
        } catch (e: Exception) {
        }
    }

    fun create() {
        val n = nick.trim()
        if (n.isEmpty()) {
            err = "TYPE A NAME, NICKNAME OR EMOJI"
            Sfx.error()
            return
        }
        busy = true
        Sfx.beep()
        scope.launch {
            try {
                val id = UUID.randomUUID().toString()
                withContext(Dispatchers.IO) {
                    Api.insertThread(id, store.userId, n, false, null, false, autoAccentHex(n, null), autoEmoji(n))
                }
                onCreated(id)
            } catch (e: Exception) {
                err = "CAN'T REACH RELAY — TRY AGAIN"
                Sfx.error()
            }
            busy = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopHeader("NEW CHAT", onBack)
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("WHO DO YOU WANT TO PUT ON?", color = GreenDim, fontSize = 12.sp, fontFamily = TermFont)
            HackField(
                nick,
                { nick = it },
                desc = "Name field",
                placeholder = "name, nickname or emoji",
                maxLen = 40,
                modifier = Modifier.fillMaxWidth(),
                imeAction = ImeAction.Done,
                onSend = { create() }
            )
            val qn = nick.trim()
            val matches = if (qn.isNotEmpty()) contacts.filter { it.name.contains(qn, ignoreCase = true) }.take(6) else emptyList()
            if (matches.isNotEmpty()) {
                Text("FROM YOUR WHATSAPP", color = Amber, fontSize = 11.sp, fontFamily = TermFont, fontWeight = FontWeight.Bold)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    matches.forEach { c ->
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .background(Panel2)
                                .border(1.dp, GreenFaint)
                                .clickable { Sfx.beep(); nick = c.name }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Text(
                                (if (c.isGroup) "▣ " else "▸ ") + c.name,
                                color = Ink,
                                fontSize = 12.sp,
                                fontFamily = TermFont,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
            if (err.isNotEmpty()) Text(err, color = Danger, fontSize = 12.sp, fontFamily = TermFont)
            TermButton(if (busy) "OPENING..." else "OPEN CHANNEL", Modifier.fillMaxWidth(), Green, enabled = !busy, fontSize = 15) { create() }
            Text(
                "matches your whatsapp names as you type. the relay searches Ace's WhatsApp for the match, 1:1 chats and groups. emoji nicknames work too.",
                color = GreenDim,
                fontSize = 10.sp,
                fontFamily = TermFont
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Chat
// ---------------------------------------------------------------------------

@Composable
fun TypingLine() {
    val transition = rememberInfiniteTransition(label = "typing")
    val a by transition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(600, easing = LinearEasing), RepeatMode.Reverse),
        label = "alpha"
    )
    val b1 by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(tween(380, easing = LinearEasing), RepeatMode.Reverse),
        label = "b1"
    )
    val b2 by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(tween(560, easing = LinearEasing), RepeatMode.Reverse),
        label = "b2"
    )
    val b3 by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(tween(760, easing = LinearEasing), RepeatMode.Reverse),
        label = "b3"
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(verticalAlignment = Alignment.Bottom) {
            Box(Modifier.width(4.dp).height((8 * b1).dp).background(Green))
            Spacer(Modifier.width(2.dp))
            Box(Modifier.width(4.dp).height((13 * b2).dp).background(Green))
            Spacer(Modifier.width(2.dp))
            Box(Modifier.width(4.dp).height((6 * b3).dp).background(Green))
        }
        Spacer(Modifier.width(8.dp))
        Text(
            "PALLY IS TYPING...",
            color = Green,
            fontSize = 12.sp,
            fontFamily = TermFont,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.alpha(a)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatScreen(store: Store, threadId: String, onBack: () -> Unit, onProfile: () -> Unit) {
    val context = LocalContext.current
    var thread by remember { mutableStateOf<AliasThread?>(null) }
    var messages by remember { mutableStateOf<List<AliasMessage>>(emptyList()) }
    var input by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    var banner by remember { mutableStateOf("") }
    var showMenu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var selectedMsg by remember { mutableStateOf<AliasMessage?>(null) }
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    var reactTick by remember { mutableStateOf(0) }
    var pinnedTick by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    suspend fun refresh() {
        try {
            val t = withContext(Dispatchers.IO) { Api.threadById(threadId) }
            if (t != null) thread = t
            val m = withContext(Dispatchers.IO) { parseMessages(Api.messagesJson(threadId)) }
            messages = m
            val lastId = m.lastOrNull()?.id ?: 0L
            if (lastId > 0L) store.setLastRead(threadId, lastId)
            err = ""
        } catch (e: Exception) {
            err = "RELAY OFFLINE — RETRYING"
        }
    }

    fun exportChat() {
        val nick = thread?.nickname ?: "chat"
        val sb = StringBuilder()
        sb.append("ALIAS EXPORT · ").append(nick).append(" · ").append(dateText(Api.nowIso())).append("\n")
        for (m in messages) {
            val who = if (m.role == "user") "YOU" else "PALLY"
            sb.append("[").append(clockText(m.createdAt)).append("] ").append(who).append(": ").append(m.text).append("\n")
        }
        try {
            val safe = nick.replace(Regex("[^A-Za-z0-9_-]"), "_").take(24).ifEmpty { "chat" }
            val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
            val name = "alias-$safe-$stamp.txt"
            File(context.filesDir, name).writeText(sb.toString())
            banner = "EXPORTED: $name"
            Sfx.beep()
        } catch (e: Exception) {
            banner = "EXPORT FAILED"
            Sfx.error()
        }
        copyText(context, sb.toString())
    }

    LaunchedEffect(threadId) {
        while (true) {
            refresh()
            nowMs = System.currentTimeMillis()
            delay(2500)
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            try {
                listState.animateScrollToItem(messages.size - 1)
            } catch (e: Exception) {
            }
        }
    }

    fun send() {
        val text = input.trim()
        if (text.isEmpty()) return
        input = ""
        banner = ""
        Sfx.beep()
        scope.launch {
            try {
                withContext(Dispatchers.IO) { Api.insertMessage(threadId, "user", text, false) }
                refresh()
            } catch (e: Exception) {
                err = "SEND FAILED — RELAY OFFLINE"
            }
        }
    }

    fun setMode(m: String) {
        Sfx.click()
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    Api.updateThread(threadId, JSONObject().put("mode", m))
                }
                refresh()
            } catch (e: Exception) {
                err = "MODE CHANGE FAILED — RELAY OFFLINE"
            }
        }
    }

    fun pickSuggestion(s: Suggestion) {
        Sfx.beep()
        scope.launch {
            try {
                val t = thread
                val nick = t?.nickname ?: s.name
                val fields = JSONObject()
                    .put("resolved_name", s.name)
                    .put("resolved", true)
                    .put("is_group", s.group)
                    .put("accent", autoAccentHex(nick, s.name))
                    .put("emoji", autoEmoji(s.name))
                    .put("suggestions", JSONObject.NULL)
                withContext(Dispatchers.IO) { Api.updateThread(threadId, fields) }
                refresh()
            } catch (e: Exception) {
                err = "PICK FAILED — RELAY OFFLINE"
            }
        }
    }

    val t = thread
    val accent = if (t != null) threadAccent(t) else Green
    val title = if (t != null) {
        val em = threadEmoji(t)
        val rn = if (!t.resolvedName.isNullOrBlank() && t.resolvedName != t.nickname) " (${t.resolvedName})" else ""
        "$em ${t.nickname}$rn"
    } else "CHANNEL"

    Column(Modifier.fillMaxSize()) {
        TopHeader(title, onBack) {
            if (t != null && !t.isPally) {
                val label = when (t.mode) {
                    "like" -> "MODE: LIKE"
                    "about" -> "MODE: ABOUT"
                    else -> "MODE: ?"
                }
                TermButton(label, fontSize = 9, color = accent) {
                    setMode(if (t.mode == "like") "about" else "like")
                }
                Spacer(Modifier.width(6.dp))
            }
            if (t != null && t.isPally) {
                Text("PALLY", color = Green, fontSize = 10.sp, fontFamily = TermFont, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 6.dp))
            }
            TermButton("MENU", fontSize = 9, color = GreenDim) { showMenu = true }
        }

        if (t != null && !t.isPally) {
            val sub = when {
                !t.resolved -> "RESOLVING ON ACE'S WHATSAPP..."
                t.isGroup -> "GROUP CHANNEL · TAP MODE TO SWITCH"
                else -> "TAP MODE TO SWITCH"
            }
            Text(
                sub,
                color = GreenDim,
                fontSize = 10.sp,
                fontFamily = TermFont,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }

        if (err.isNotEmpty()) {
            Text(err, color = Amber, fontSize = 11.sp, fontFamily = TermFont, modifier = Modifier.padding(horizontal = 12.dp))
        }
        if (banner.isNotEmpty()) {
            Text(banner, color = Amber, fontSize = 11.sp, fontFamily = TermFont, modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp))
        }

        if (t != null && !t.isPally && t.suggestions.isNotEmpty()) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("DID YOU MEAN", color = Amber, fontSize = 11.sp, fontFamily = TermFont, fontWeight = FontWeight.Bold)
                t.suggestions.forEach { s ->
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .background(Panel)
                            .border(1.dp, Amber.copy(alpha = 0.6f))
                            .clickable { pickSuggestion(s) }
                            .padding(10.dp)
                    ) {
                        Text(
                            (if (s.group) "▣ " else "▸ ") + s.name,
                            color = Amber,
                            fontSize = 13.sp,
                            fontFamily = TermFont,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            state = listState,
            contentPadding = PaddingValues(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(messages) { m ->
                val rt = reactTick
                val reaction = if (rt >= 0) store.reaction(m.id) else ""
                if (m.role == "user") {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Column(Modifier.fillMaxWidth(0.82f), horizontalAlignment = Alignment.End) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .background(Panel)
                                    .border(1.dp, accent.copy(alpha = 0.8f))
                                    .combinedClickable(
                                        onClick = { },
                                        onLongClick = { Sfx.click(); selectedMsg = m }
                                    )
                                    .padding(10.dp)
                            ) {
                                Text("> " + m.text, color = Ink, fontSize = 14.sp, fontFamily = TermFont, fontWeight = FontWeight.Bold)
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(top = 2.dp, start = 4.dp, end = 4.dp)
                            ) {
                                if (reaction.isNotEmpty()) {
                                    Text(reaction, fontSize = 13.sp)
                                    Spacer(Modifier.width(6.dp))
                                }
                                Text(clockText(m.createdAt), color = GreenDim, fontSize = 9.sp, fontFamily = TermFont)
                            }
                        }
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                        Column(Modifier.fillMaxWidth(0.86f), horizontalAlignment = Alignment.Start) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .background(Panel2)
                                    .border(1.dp, GreenFaint)
                                    .combinedClickable(
                                        onClick = { },
                                        onLongClick = { Sfx.click(); selectedMsg = m }
                                    )
                                    .padding(10.dp)
                            ) {
                                Text(m.text, color = Green, fontSize = 14.sp, fontFamily = TermFont, fontWeight = FontWeight.Bold)
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(top = 2.dp, start = 4.dp, end = 4.dp)
                            ) {
                                Text(clockText(m.createdAt), color = GreenDim, fontSize = 9.sp, fontFamily = TermFont)
                                if (reaction.isNotEmpty()) {
                                    Spacer(Modifier.width(6.dp))
                                    Text(reaction, fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (t != null && !t.isPally && t.resolved && t.mode == null) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TermButton("TALK LIKE THEM", Modifier.weight(1f), accent, fontSize = 11) { setMode("like") }
                TermButton("TALK ABOUT THEM", Modifier.weight(1f), accent, fontSize = 11) { setMode("about") }
            }
        }

        val last = messages.lastOrNull()
        val thinking = last != null && last.role == "user" && !last.delivered
        if (thinking) {
            val age = nowMs - parseIso(last!!.createdAt)
            if (age < 180000L) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)) {
                    TypingLine()
                    Spacer(Modifier.height(3.dp))
                    Text(nextCheckText(nowMs), color = GreenDim, fontSize = 9.sp, fontFamily = TermFont)
                }
            } else {
                Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp)) {
                    TermButton("NO REPLY YET · TAP TO RETRY", Modifier.fillMaxWidth(), Amber, fontSize = 11) {
                        Sfx.beep()
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    Api.deleteMessage(last.id)
                                    Api.insertMessage(threadId, "user", last.text, false)
                                }
                                refresh()
                            } catch (e: Exception) {
                                err = "RETRY FAILED — RELAY OFFLINE"
                            }
                        }
                    }
                }
            }
        }

        if (t != null && t.isPally) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TermButton("ASK SOMEONE", Modifier.weight(1f), Green, fontSize = 9) {
                    input = "ask about "
                    Sfx.click()
                }
                TermButton("SWITCH PERSON", Modifier.weight(1f), Green, fontSize = 9) {
                    input = "switch to "
                    Sfx.click()
                }
                TermButton("SEND MESSAGE", Modifier.weight(1f), Green, fontSize = 9) {
                    input = "send a message to "
                    Sfx.click()
                }
            }
            Text(
                nextCheckText(nowMs),
                color = GreenDim,
                fontSize = 9.sp,
                fontFamily = TermFont,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
            )
        }

        Row(
            Modifier.fillMaxWidth().imePadding().padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HackField(
                input,
                { input = it },
                desc = "Message field",
                placeholder = "message...",
                maxLen = 1000,
                modifier = Modifier.weight(1f),
                imeAction = ImeAction.Send,
                onSend = { send() }
            )
            Spacer(Modifier.width(8.dp))
            TermButton("SEND", color = accent, fontSize = 13) { send() }
        }
    }

    if (showMenu) {
        Dialog(onDismissRequest = { showMenu = false }) {
            Column(Modifier.background(Panel).border(1.dp, Green).padding(16.dp)) {
                Text("CHAT SETTINGS", style = termStyle.copy(fontSize = 16.sp))
                Spacer(Modifier.height(12.dp))
                TermButton("PROFILE", Modifier.fillMaxWidth(), Green) {
                    showMenu = false
                    onProfile()
                }
                Spacer(Modifier.height(8.dp))
                val pinnedNow = if (pinnedTick >= 0) store.isPinned(threadId) else false
                TermButton(if (pinnedNow) "UNPIN CHAT" else "PIN CHAT", Modifier.fillMaxWidth(), Amber) {
                    showMenu = false
                    Sfx.click()
                    val on = store.togglePin(threadId)
                    pinnedTick++
                    banner = if (on) "CHAT PINNED" else "CHAT UNPINNED"
                }
                Spacer(Modifier.height(8.dp))
                TermButton("EXPORT CHAT", Modifier.fillMaxWidth(), Green) {
                    showMenu = false
                    exportChat()
                }
                Spacer(Modifier.height(8.dp))
                TermButton("DELETE CHAT", Modifier.fillMaxWidth(), Danger) {
                    showMenu = false
                    confirmDelete = true
                }
                Spacer(Modifier.height(8.dp))
                TermButton("CLOSE", Modifier.fillMaxWidth(), GreenDim) { showMenu = false }
            }
        }
    }

    val sel = selectedMsg
    if (sel != null) {
        Dialog(onDismissRequest = { selectedMsg = null }) {
            Column(Modifier.background(Panel).border(1.dp, accent).padding(16.dp)) {
                Text("MESSAGE ACTIONS", style = termStyle.copy(fontSize = 16.sp))
                Spacer(Modifier.height(6.dp))
                Text(
                    sel.text.replace("\n", " ").take(90),
                    color = GreenDim,
                    fontSize = 11.sp,
                    fontFamily = TermFont
                )
                Spacer(Modifier.height(10.dp))
                TermButton("COPY", Modifier.fillMaxWidth(), Green) {
                    copyText(context, sel.text)
                    banner = "COPIED"
                    Sfx.beep()
                    selectedMsg = null
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TermButton("❤️", Modifier.weight(1f), Green) {
                        store.setReaction(sel.id, "❤️")
                        reactTick++
                        selectedMsg = null
                        Sfx.beep()
                    }
                    TermButton("👍", Modifier.weight(1f), Green) {
                        store.setReaction(sel.id, "👍")
                        reactTick++
                        selectedMsg = null
                        Sfx.beep()
                    }
                    TermButton("😂", Modifier.weight(1f), Green) {
                        store.setReaction(sel.id, "😂")
                        reactTick++
                        selectedMsg = null
                        Sfx.beep()
                    }
                }
                Spacer(Modifier.height(8.dp))
                TermButton("DELETE MESSAGE", Modifier.fillMaxWidth(), Danger) {
                    selectedMsg = null
                    Sfx.beep()
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) { Api.deleteMessage(sel.id) }
                            refresh()
                        } catch (e: Exception) {
                            err = "DELETE FAILED — RELAY OFFLINE"
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                TermButton("CANCEL", Modifier.fillMaxWidth(), GreenDim) { selectedMsg = null }
            }
        }
    }

    if (confirmDelete) {
        Dialog(onDismissRequest = { confirmDelete = false }) {
            Column(Modifier.background(Panel).border(1.dp, Danger).padding(16.dp)) {
                Text("DELETE THIS CHAT?", style = termStyle.copy(color = Danger, fontSize = 16.sp))
                Spacer(Modifier.height(8.dp))
                Text(
                    "this wipes every message in it. can't be undone.",
                    color = GreenDim,
                    fontSize = 12.sp,
                    fontFamily = TermFont
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TermButton("DELETE", Modifier.weight(1f), Danger) {
                        confirmDelete = false
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) { Api.deleteThread(threadId) }
                                store.clearCache()
                                onBack()
                            } catch (e: Exception) {
                                err = "DELETE FAILED — RELAY OFFLINE"
                            }
                        }
                    }
                    TermButton("CANCEL", Modifier.weight(1f), GreenDim) { confirmDelete = false }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Profile
// ---------------------------------------------------------------------------

@Composable
fun ProfileScreen(store: Store, threadId: String, onBack: () -> Unit) {
    var thread by remember { mutableStateOf<AliasThread?>(null) }
    var messages by remember { mutableStateOf<List<AliasMessage>>(emptyList()) }
    var err by remember { mutableStateOf("") }

    LaunchedEffect(threadId) {
        while (true) {
            try {
                val t = withContext(Dispatchers.IO) { Api.threadById(threadId) }
                if (t != null) thread = t
                messages = withContext(Dispatchers.IO) { parseMessages(Api.messagesJson(threadId)) }
                err = ""
            } catch (e: Exception) {
                err = "RELAY OFFLINE — RETRYING"
            }
            delay(4000)
        }
    }

    val t = thread
    val accent = if (t != null) threadAccent(t) else Green
    val mine = messages.count { it.role == "user" }
    val replies = messages.size - mine
    val first = messages.firstOrNull()
    val last = messages.lastOrNull()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        TopHeader("PROFILE", onBack)
        if (err.isNotEmpty()) {
            Text(err, color = Amber, fontSize = 11.sp, fontFamily = TermFont, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(74.dp).border(1.dp, accent), contentAlignment = Alignment.Center) {
                Text(if (t != null) threadEmoji(t) else "?", fontSize = 40.sp)
            }
            Text(
                (t?.nickname ?: "?").uppercase(),
                color = accent,
                fontSize = 20.sp,
                fontFamily = TermFont,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
            val rn = t?.resolvedName
            if (!rn.isNullOrBlank()) {
                Text("KNOWN AS: ${rn.uppercase()}", color = Green, fontSize = 12.sp, fontFamily = TermFont)
            }
            if (t != null) {
                Text(
                    (if (t.isGroup) "GROUP CHANNEL" else "PRIVATE CHANNEL") + (if (t.isPally) " · PALLY" else ""),
                    color = GreenDim,
                    fontSize = 11.sp,
                    fontFamily = TermFont
                )
                Text(
                    "MODE: " + when (t.mode) {
                        "like" -> "LIKE THEM"
                        "about" -> "ABOUT THEM"
                        else -> "NOT SET"
                    },
                    color = GreenDim,
                    fontSize = 11.sp,
                    fontFamily = TermFont
                )
                Text(
                    "ACCENT: ${(t.accent ?: autoAccentHex(t.nickname, t.resolvedName)).uppercase()}",
                    color = GreenDim,
                    fontSize = 11.sp,
                    fontFamily = TermFont
                )
                Text("OPENED: ${dateText(t.createdAt)}", color = GreenDim, fontSize = 11.sp, fontFamily = TermFont)
            }
            SectionLabel("STATS")
            Box(Modifier.fillMaxWidth().background(Panel).border(1.dp, GreenFaint).padding(12.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("TOTAL MESSAGES: ${messages.size}", style = termStyle.copy(fontSize = 13.sp))
                    Text("YOUR MESSAGES: $mine", color = Ink, fontSize = 12.sp, fontFamily = TermFont)
                    Text("REPLIES: $replies", color = Ink, fontSize = 12.sp, fontFamily = TermFont)
                    if (first != null) {
                        Text("FIRST MESSAGE: ${dateText(first.createdAt)}", color = GreenDim, fontSize = 11.sp, fontFamily = TermFont)
                    }
                    if (last != null) {
                        Text("LAST MESSAGE: ${dateText(last.createdAt)}", color = GreenDim, fontSize = 11.sp, fontFamily = TermFont)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Friends
// ---------------------------------------------------------------------------

@Composable
fun FriendsScreen(store: Store, onBack: () -> Unit) {
    var users by remember { mutableStateOf<List<AliasUser>>(emptyList()) }
    var err by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        while (true) {
            try {
                users = withContext(Dispatchers.IO) { Api.listUsers() }
                err = ""
            } catch (e: Exception) {
                err = "RELAY OFFLINE — RETRYING"
            }
            delay(10000)
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopHeader("FRIENDS", onBack)
        if (err.isNotEmpty()) {
            Text(err, color = Amber, fontSize = 11.sp, fontFamily = TermFont, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(users) { u ->
                val online = isOnline(u.lastSeen)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .background(Panel)
                        .border(1.dp, if (online) Green else GreenFaint)
                        .padding(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(40.dp).border(1.dp, if (online) Green else GreenFaint)
                                .semantics { contentDescription = "avatar" },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(autoEmoji(u.name), fontSize = 20.sp)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                u.name.uppercase() + if (u.isOwner) "  [OWNER]" else "",
                                style = termStyle.copy(fontSize = 14.sp),
                                color = Green
                            )
                            Text(
                                if (online) "● ONLINE" else "last seen: " + agoText(u.lastSeen),
                                color = if (online) Green else GreenDim,
                                fontSize = 11.sp,
                                fontFamily = TermFont
                            )
                        }
                    }
                }
            }
        }
        Text(
            "whoever installs Alias and signs up shows up here.",
            color = GreenDim,
            fontSize = 10.sp,
            fontFamily = TermFont,
            modifier = Modifier.padding(12.dp)
        )
    }
}

// ---------------------------------------------------------------------------
// Settings
// ---------------------------------------------------------------------------

@Composable
fun SettingsScreen(
    store: Store,
    onBack: () -> Unit,
    onLock: () -> Unit,
    soundOn: Boolean,
    onSound: (Boolean) -> Unit
) {
    var cur by remember { mutableStateOf("") }
    var newc by remember { mutableStateOf("") }
    var codeMsg by remember { mutableStateOf("") }
    var codeErr by remember { mutableStateOf("") }
    var confirmWipe by remember { mutableStateOf(false) }
    var wipeMsg by remember { mutableStateOf("") }
    var wipeErr by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        TopHeader("SETTINGS", onBack)
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionLabel("ACCOUNT")
            Text("USER: ${store.userName.uppercase()}", style = termStyle.copy(fontSize = 13.sp))
            Text(
                if (store.isOwner) "ROLE: OWNER TERMINAL" else "ROLE: LINKED TERMINAL",
                color = GreenDim,
                fontSize = 11.sp,
                fontFamily = TermFont
            )
            TermButton("LOCK NOW", Modifier.fillMaxWidth(), Green) { onLock() }

            SectionLabel("SOUND")
            TermButton(if (soundOn) "SOUND: ON" else "SOUND: OFF", Modifier.fillMaxWidth(), Green) { onSound(!soundOn) }

            SectionLabel("CHANGE ENTRY CODE")
            HackField(cur, { cur = it }, desc = "Current code field", placeholder = "current code", numeric = true, maxLen = 4, modifier = Modifier.fillMaxWidth())
            HackField(newc, { newc = it }, desc = "New code field", placeholder = "new 4-digit code", numeric = true, maxLen = 4, modifier = Modifier.fillMaxWidth())
            if (codeErr.isNotEmpty()) Text(codeErr, color = Danger, fontSize = 12.sp, fontFamily = TermFont)
            if (codeMsg.isNotEmpty()) Text(codeMsg, color = Green, fontSize = 12.sp, fontFamily = TermFont)
            TermButton("SAVE CODE", Modifier.fillMaxWidth(), Green) {
                if (!store.checkCode(cur)) {
                    codeErr = "CURRENT CODE IS WRONG"
                    codeMsg = ""
                    Sfx.error()
                } else if (newc.length != 4) {
                    codeErr = "NEW CODE MUST BE 4 DIGITS"
                    codeMsg = ""
                    Sfx.error()
                } else {
                    store.saveCode(newc)
                    cur = ""
                    newc = ""
                    codeErr = ""
                    codeMsg = "ENTRY CODE CHANGED"
                    Sfx.beep()
                }
            }

            SectionLabel("DANGER ZONE")
            if (wipeErr.isNotEmpty()) Text(wipeErr, color = Danger, fontSize = 12.sp, fontFamily = TermFont)
            if (wipeMsg.isNotEmpty()) Text(wipeMsg, color = Amber, fontSize = 12.sp, fontFamily = TermFont)
            TermButton("DELETE ALL CHATS", Modifier.fillMaxWidth(), Danger) { confirmWipe = true }

            Text("ALIAS v1.1", color = GreenDim, fontSize = 11.sp, fontFamily = TermFont, modifier = Modifier.padding(top = 12.dp))
            Text(
                "messages travel through the relay and pally checks at the top of the hour. no notifications, in-app only.",
                color = GreenDim,
                fontSize = 10.sp,
                fontFamily = TermFont
            )
        }
    }

    if (confirmWipe) {
        Dialog(onDismissRequest = { confirmWipe = false }) {
            Column(Modifier.background(Panel).border(1.dp, Danger).padding(16.dp)) {
                Text("DELETE ALL CHATS?", style = termStyle.copy(color = Danger, fontSize = 16.sp))
                Spacer(Modifier.height(8.dp))
                Text(
                    "every chat and message on this terminal goes. your Pally channel stays.",
                    color = GreenDim,
                    fontSize = 12.sp,
                    fontFamily = TermFont
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TermButton("DELETE", Modifier.weight(1f), Danger) {
                        confirmWipe = false
                        wipeErr = ""
                        wipeMsg = ""
                        Sfx.beep()
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    Api.deleteAllThreads(store.userId)
                                    Api.insertThread(store.pallyThreadId, store.userId, "Pally", true, "pally", true, "#00FF66", "💬")
                                }
                                store.clearCache()
                                wipeMsg = "ALL CHATS DELETED"
                            } catch (e: Exception) {
                                wipeErr = "DELETE FAILED — RELAY OFFLINE"
                            }
                        }
                    }
                    TermButton("CANCEL", Modifier.weight(1f), GreenDim) { confirmWipe = false }
                }
            }
        }
    }
}

package com.yuzaas.iptvplayer.ui

import android.view.KeyEvent as AKey
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import coil.compose.AsyncImage
import com.yuzaas.iptvplayer.G_ALL
import com.yuzaas.iptvplayer.G_FAV
import com.yuzaas.iptvplayer.G_RECENT
import com.yuzaas.iptvplayer.R
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ------------------------------------------------------------------ keys

fun KeyEvent.code(): Int = key.nativeKeyCode
fun KeyEvent.isDown(): Boolean = type == KeyEventType.KeyDown
fun KeyEvent.isOk(): Boolean = code().let {
    it == AKey.KEYCODE_DPAD_CENTER || it == AKey.KEYCODE_ENTER || it == AKey.KEYCODE_NUMPAD_ENTER
}

fun KeyEvent.digit(): Int? {
    val c = code()
    return when (c) {
        in AKey.KEYCODE_0..AKey.KEYCODE_9 -> c - AKey.KEYCODE_0
        in AKey.KEYCODE_NUMPAD_0..AKey.KEYCODE_NUMPAD_9 -> c - AKey.KEYCODE_NUMPAD_0
        else -> null
    }
}

/** Requests focus, retrying while lazy items are still being composed. */
suspend fun FocusRequester.focusSoon() {
    repeat(3) {
        delay(40)
        runCatching { requestFocus() }
    }
}

// ------------------------------------------------------------------ time

object Fmt {
    fun hm(t: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(t))
    fun day(t: Long): String = SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(Date(t))
    fun range(a: Long, b: Long): String = "${hm(a)} – ${hm(b)}"
    fun duration(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, sec) else String.format(Locale.US, "%02d:%02d", m, sec)
    }
}

@Composable
fun rememberNow(periodMs: Long = 15_000): State<Long> = produceState(System.currentTimeMillis(), periodMs) {
    while (true) {
        value = System.currentTimeMillis()
        delay(periodMs)
    }
}

@Composable
fun groupLabel(g: String): String = when (g) {
    G_FAV -> stringResource(R.string.group_favorites)
    G_RECENT -> stringResource(R.string.group_recent)
    G_ALL -> stringResource(R.string.group_all)
    "" -> stringResource(R.string.group_none)
    else -> g
}

// ------------------------------------------------------------------ focusable row

/**
 * The basic D-pad element. OK = click, long OK or MENU = long click.
 */
@Composable
fun TvRow(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    focusRequester: FocusRequester? = null,
    shape: Shape = RoundedCornerShape(6.dp),
    idleColor: Color = Color.Transparent,
    onFocus: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
    content: @Composable RowScope.(focused: Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    var longFired by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    // Focus: accent darkened 30% + white outline -> white text stays readable even on
    // TVs with boosted saturation/brightness (a plain bright accent washed text out).
    val bg = when {
        focused -> androidx.compose.ui.graphics.lerp(accent, Color.Black, 0.3f)
        selected -> accent.copy(alpha = 0.28f)
        else -> idleColor
    }
    val fr = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier
    Row(
        modifier = modifier
            .then(fr)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus()
            }
            .onPreviewKeyEvent { e ->
                val lc = onLongClick
                if (lc == null) {
                    false
                } else if (e.code() == AKey.KEYCODE_MENU) {
                    if (!e.isDown()) lc()
                    true
                } else if (e.isOk()) {
                    // Long press fires on key-up, so the release can't "click" whatever
                    // the long-press opened (e.g. a context menu that grabs focus).
                    if (e.isDown()) {
                        if (e.nativeKeyEvent.repeatCount > 0) {
                            longFired = true
                            true
                        } else {
                            false
                        }
                    } else if (longFired) {
                        longFired = false
                        lc()
                        true
                    } else {
                        false
                    }
                } else {
                    false
                }
            }
            .clip(shape)
            .background(bg)
            .then(if (focused) Modifier.border(2.dp, Color(0xE6FFFFFF), shape) else Modifier)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        content(focused)
    }
}

@Composable
fun TvButton(
    text: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit,
) {
    TvRow(
        modifier = modifier
            .height(44.dp)
            .border(1.dp, Palette.line, RoundedCornerShape(6.dp)),
        selected = selected,
        focusRequester = focusRequester,
        idleColor = Palette.panel2,
        onClick = onClick,
    ) { focused ->
        Text(
            text,
            color = if (focused) Color.White else Palette.text,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

/**
 * Text field that does not pop the keyboard just by being focused.
 * OK starts editing, IME "Done" or leaving the field ends it.
 */
@Composable
fun TvTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    focusRequester: FocusRequester? = null,
    startEditing: Boolean = false,
) {
    var editing by remember { mutableStateOf(startEditing) }
    var restore by remember { mutableStateOf(false) }
    var editFocused by remember { mutableStateOf(false) }
    val ownFr = remember { FocusRequester() }
    val rowFr = focusRequester ?: ownFr
    val editFr = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val accent = LocalAccent.current

    Column(modifier) {
        Text(label, color = Palette.sub, fontSize = 13.sp, modifier = Modifier.padding(bottom = 4.dp))
        if (!editing) {
            TvRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .border(1.dp, Palette.line, RoundedCornerShape(6.dp)),
                focusRequester = rowFr,
                idleColor = Palette.panel2,
                onClick = { editing = true },
            ) { focused ->
                val shown = if (password) "•".repeat(value.length) else value
                Text(
                    shown,
                    color = if (focused) Color.White else Palette.text,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        } else {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(color = Palette.text, fontSize = 16.sp),
                cursorBrush = SolidColor(accent),
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = {
                    keyboard?.hide()
                    restore = true
                    editing = false
                }),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .border(2.dp, accent, RoundedCornerShape(6.dp))
                    .background(Palette.panel2, RoundedCornerShape(6.dp))
                    .padding(horizontal = 12.dp, vertical = 11.dp)
                    .focusRequester(editFr)
                    .onFocusChanged {
                        if (editFocused && !it.isFocused) editing = false
                        editFocused = it.isFocused
                    },
            )
            LaunchedEffect(Unit) {
                delay(50)
                runCatching { editFr.requestFocus() }
                keyboard?.show()
            }
        }
    }
    LaunchedEffect(editing) {
        if (!editing && restore) {
            restore = false
            rowFr.focusSoon()
        }
    }
}

// ------------------------------------------------------------------ misc widgets

@Composable
fun Logo(url: String, name: String, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Color(0x14FFFFFF)),
        contentAlignment = Alignment.Center,
    ) {
        if (url.isNotBlank()) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(2.dp),
            )
        } else {
            Text(
                name.trim().take(2).uppercase(),
                color = Palette.sub,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
fun ProgressLine(fraction: Float, modifier: Modifier = Modifier, color: Color = LocalAccent.current) {
    Box(
        modifier
            .fillMaxWidth()
            .height(3.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(Palette.line),
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .fillMaxHeight()
                .background(color),
        )
    }
}

@Composable
fun PanelTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = Palette.text,
        fontSize = 22.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier.padding(bottom = 12.dp),
    )
}

/** Brand logo: TV mark with shevitsa strip + "BG IPTV" over a horizontally stretched "PLAYER". */
@Composable
fun AppLogo(modifier: Modifier = Modifier, height: androidx.compose.ui.unit.Dp = 40.dp) {
    val h = height.value
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Image(
            painter = painterResource(R.drawable.logo_mark),
            contentDescription = null,
            modifier = Modifier.height(height).width(height * 54f / 47f),
        )
        Spacer(Modifier.width(height * 0.32f))
        // "PLAYER" is stretched horizontally so it ends exactly under the end of "BG IPTV"
        androidx.compose.ui.layout.Layout(
            content = {
                Row {
                    Text("BG", color = Color(0xFFD62839), fontSize = (h * 0.5f).sp, fontWeight = FontWeight.Bold, lineHeight = (h * 0.52f).sp)
                    Spacer(Modifier.width(height * 0.14f))
                    Text("IPTV", color = Color.White, fontSize = (h * 0.5f).sp, fontWeight = FontWeight.Bold, lineHeight = (h * 0.52f).sp)
                }
                Text(
                    "PLAYER",
                    color = Color(0xFF7FB3FF),
                    fontSize = (h * 0.26f).sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.095.em,
                    lineHeight = (h * 0.3f).sp,
                    maxLines = 1,
                    softWrap = false,
                )
            },
        ) { measurables, _ ->
            val loose = androidx.compose.ui.unit.Constraints()
            val top = measurables[0].measure(loose)
            val bottom = measurables[1].measure(loose)
            val sx = if (bottom.width > 0) top.width.toFloat() / bottom.width else 1f
            val gap = (h * 0.04f).dp.roundToPx()
            layout(top.width, top.height + gap + bottom.height) {
                top.place(0, 0)
                bottom.placeWithLayer(0, top.height + gap) {
                    scaleX = sx
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                }
            }
        }
    }
}

// ------------------------------------------------------------------ context menu

data class MenuAction(val label: String, val onClick: () -> Unit)

/** Centered option list (TiviMate-style long-press menu). */
@Composable
fun ContextMenu(title: String, actions: List<MenuAction>, onDismiss: () -> Unit) {
    val fr = remember { FocusRequester() }
    BackHandler { onDismiss() }
    LaunchedEffect(Unit) { fr.focusSoon() }
    Box(Modifier.fillMaxSize().background(Color(0x99000000)), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .width(420.dp)
                .background(Palette.panel2, RoundedCornerShape(12.dp))
                .padding(20.dp),
        ) {
            Text(
                title,
                color = Palette.text,
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 14.dp),
            )
            actions.forEachIndexed { i, a ->
                TvRow(
                    modifier = Modifier.fillMaxWidth().height(48.dp).padding(bottom = 4.dp),
                    focusRequester = if (i == 0) fr else null,
                    onClick = {
                        onDismiss()
                        a.onClick()
                    },
                ) { f ->
                    Text(
                        a.label,
                        color = if (f) Color.White else Palette.text,
                        fontSize = 16.sp,
                        modifier = Modifier.padding(horizontal = 14.dp),
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------------------ PIN

@Composable
fun PinDialog(title: String, onDone: (String?) -> Unit) {
    var pin by remember { mutableStateOf("") }
    val firstFr = remember { FocusRequester() }
    BackHandler { onDone(null) }
    LaunchedEffect(pin) {
        if (pin.length == 4) {
            delay(150)
            onDone(pin)
        }
    }
    LaunchedEffect(Unit) { firstFr.focusSoon() }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xCC000000))
            .onPreviewKeyEvent { e ->
                val d = e.digit()
                if (d != null) {
                    if (e.isDown() && pin.length < 4) pin += d.toString()
                    true
                } else {
                    false
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(340.dp)
                .background(Palette.panel2, RoundedCornerShape(12.dp))
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(title, color = Palette.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                repeat(4) { i ->
                    Box(
                        Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(if (i < pin.length) LocalAccent.current else Palette.line),
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "⌫", "0", "✕")
            for (r in 0 until 4) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                    for (c in 0 until 3) {
                        val k = keys[r * 3 + c]
                        TvButton(
                            text = k,
                            modifier = Modifier.width(80.dp),
                            focusRequester = if (k == "1") firstFr else null,
                        ) {
                            if (k == "⌫") {
                                pin = pin.dropLast(1)
                            } else if (k == "✕") {
                                onDone(null)
                            } else if (pin.length < 4) {
                                pin += k
                            }
                        }
                    }
                }
            }
        }
    }
}

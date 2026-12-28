package com.yuzaas.iptvplayer.ui

import android.view.KeyEvent as AKey
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yuzaas.iptvplayer.R
import kotlinx.coroutines.launch

enum class LegalDoc(val raw: Int, val title: Int) {
    TERMS(R.raw.terms, R.string.legal_terms),
    PRIVACY(R.raw.privacy, R.string.legal_privacy),
}

/**
 * Shows the terms / privacy text. The text box is focusable so the remote can scroll it (▲/▼).
 * With [onAccept] set (first start) it shows "Accept" / "Exit" and Back exits the app.
 */
@Composable
fun LegalScreen(
    doc: LegalDoc,
    onClose: () -> Unit,
    onAccept: (() -> Unit)? = null,
    onOtherDoc: (() -> Unit)? = null,
) {
    val ctx = LocalContext.current
    val text = remember(doc) {
        runCatching { ctx.resources.openRawResource(doc.raw).bufferedReader(Charsets.UTF_8).use { it.readText() } }
            .getOrDefault("")
    }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val textFr = remember { FocusRequester() }
    val acceptFr = remember { FocusRequester() }
    var textFocused by remember { mutableStateOf(false) }
    val accent = LocalAccent.current

    BackHandler { onClose() }
    LaunchedEffect(doc) {
        scroll.scrollTo(0)
        if (onAccept != null) acceptFr.focusSoon() else textFr.focusSoon()
    }

    Box(Modifier.fillMaxSize().background(Palette.bg), contentAlignment = Alignment.Center) {
        Column(Modifier.width(820.dp).fillMaxHeight().padding(vertical = 20.dp)) {
            if (onAccept != null) {
                AppLogo(height = 36.dp)
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.legal_first_run), color = Palette.sub, fontSize = 15.sp)
                Spacer(Modifier.height(10.dp))
            }
            Text(stringResource(doc.title), color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    // takes whatever height is left, so the buttons below always stay on screen
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Palette.panel2, RoundedCornerShape(8.dp))
                    .border(2.dp, if (textFocused) accent else Palette.line, RoundedCornerShape(8.dp))
                    .onPreviewKeyEvent { e ->
                        if (!e.isDown()) {
                            false
                        } else if (e.code() == AKey.KEYCODE_DPAD_DOWN && scroll.value < scroll.maxValue) {
                            scope.launch { scroll.animateScrollBy(140f) }
                            true
                        } else if (e.code() == AKey.KEYCODE_DPAD_UP && scroll.value > 0) {
                            scope.launch { scroll.animateScrollBy(-140f) }
                            true
                        } else {
                            false
                        }
                    }
                    .onFocusChanged { textFocused = it.isFocused }
                    .focusRequester(textFr)
                    .focusable(),
            ) {
                Text(
                    text,
                    color = Palette.text,
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp).verticalScroll(scroll).padding(vertical = 12.dp),
                )
            }
            Text(stringResource(R.string.legal_scroll_hint), color = Palette.dim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (onAccept != null) {
                    TvButton(stringResource(R.string.legal_accept), modifier = Modifier.width(200.dp), focusRequester = acceptFr, onClick = onAccept)
                }
                if (onOtherDoc != null) {
                    val other = if (doc == LegalDoc.TERMS) R.string.legal_privacy else R.string.legal_terms
                    TvButton(stringResource(other), modifier = Modifier.width(300.dp), onClick = onOtherDoc)
                }
                TvButton(
                    stringResource(if (onAccept != null) R.string.menu_exit else R.string.fb_close),
                    modifier = Modifier.width(160.dp),
                    onClick = onClose,
                )
            }
        }
    }
}

/** Very first screen: language choice (texts in both languages, before anything else). */
@Composable
fun LanguageScreen(onPick: (String) -> Unit, onExit: () -> Unit) {
    val fr = remember { FocusRequester() }
    BackHandler { onExit() }
    LaunchedEffect(Unit) { fr.focusSoon() }
    Box(Modifier.fillMaxSize().background(Palette.bg), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            AppLogo(height = 96.dp)
            Spacer(Modifier.height(48.dp))
            Text("Изберете език", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
            Text("Choose your language", color = Palette.sub, fontSize = 17.sp, modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.height(28.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                TvButton("Български", modifier = Modifier.width(220.dp), focusRequester = fr) { onPick("bg") }
                TvButton("English", modifier = Modifier.width(220.dp)) { onPick("en") }
            }
        }
    }
}

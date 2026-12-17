package com.yuzaas.iptvplayer.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.yuzaas.iptvplayer.AppLog
import com.yuzaas.iptvplayer.AppViewModel
import com.yuzaas.iptvplayer.BuildConfig
import com.yuzaas.iptvplayer.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class FeedbackKind { BUG, IDEA, CONTACT }

@Composable
fun AboutScreen(vm: AppViewModel, onClose: () -> Unit) {
    var feedback by remember { mutableStateOf<FeedbackKind?>(null) }
    var legal by remember { mutableStateOf<LegalDoc?>(null) }
    val openDoc = legal
    if (openDoc != null) {
        LegalScreen(openDoc, onClose = { legal = null })
        return
    }
    val fr = remember { FocusRequester() }
    val cfg = LocalConfiguration.current
    val ctx = LocalContext.current
    BackHandler(enabled = feedback == null) { onClose() }
    LaunchedEffect(feedback, legal) { if (feedback == null) fr.focusSoon() }

    val dm = ctx.resources.displayMetrics
    val built = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(BuildConfig.BUILD_TIME)) }

    Box(Modifier.fillMaxSize().background(Palette.bg)) {
        Row(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 32.dp)) {
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
                    .padding(end = 32.dp),
            ) {
                AppLogo(height = 56.dp)
                Spacer(Modifier.height(14.dp))
                Text(stringResource(R.string.about_tagline), color = Palette.sub, fontSize = 15.sp)
                Spacer(Modifier.height(18.dp))

                InfoLine(stringResource(R.string.about_version), "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · $built")
                InfoLine(stringResource(R.string.about_device), "${Build.MANUFACTURER} ${Build.MODEL}")
                InfoLine("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                InfoLine(
                    stringResource(R.string.about_screen),
                    "${dm.widthPixels}×${dm.heightPixels} px · ${cfg.screenWidthDp}×${cfg.screenHeightDp} dp · ${dm.densityDpi} dpi",
                )
                val pl = vm.active
                if (pl != null) {
                    InfoLine(stringResource(R.string.about_playlist), "${pl.name} · ${pl.type} · ${androidx.compose.ui.res.pluralStringResource(R.plurals.playlist_channels, vm.channels.size, vm.channels.size)}")
                }
                InfoLine(stringResource(R.string.about_log), AppLog.path)

                Spacer(Modifier.height(20.dp))
                Text(stringResource(R.string.about_controls_title), color = Palette.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.about_controls), color = Palette.sub, fontSize = 14.sp, lineHeight = 21.sp)

                Spacer(Modifier.height(20.dp))
                Text(stringResource(R.string.about_licenses_title), color = Palette.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.about_licenses), color = Palette.dim, fontSize = 13.sp, lineHeight = 19.sp)
            }
            Column(Modifier.width(300.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.about_feedback), color = Palette.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                TvButton(stringResource(R.string.fb_bug), modifier = Modifier.fillMaxWidth(), focusRequester = fr) {
                    feedback = FeedbackKind.BUG
                }
                TvButton(stringResource(R.string.fb_idea), modifier = Modifier.fillMaxWidth()) {
                    feedback = FeedbackKind.IDEA
                }
                TvButton(stringResource(R.string.fb_contact), modifier = Modifier.fillMaxWidth()) {
                    feedback = FeedbackKind.CONTACT
                }
                if (com.yuzaas.iptvplayer.data.Updater.enabled) {
                    TvButton(stringResource(R.string.update_check), modifier = Modifier.fillMaxWidth()) { vm.checkForUpdate(manual = true) }
                }
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.legal_title), color = Palette.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                TvButton(stringResource(R.string.legal_terms), modifier = Modifier.fillMaxWidth()) { legal = LegalDoc.TERMS }
                TvButton(stringResource(R.string.legal_privacy), modifier = Modifier.fillMaxWidth()) { legal = LegalDoc.PRIVACY }
            }
        }
    }

    val f = feedback
    if (f != null) FeedbackDialog(vm, f, onDismiss = { feedback = null })
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, color = Palette.dim, fontSize = 14.sp, modifier = Modifier.width(150.dp))
        Text(value, color = Palette.text, fontSize = 14.sp)
    }
}

// ------------------------------------------------------------------ feedback

private fun diagnostics(vm: AppViewModel): String = buildString {
    append("App: BG IPTV Player ").append(BuildConfig.VERSION_NAME).append(" (").append(BuildConfig.VERSION_CODE).append(")\n")
    append("Device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
        .append(", Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n")
    vm.active?.let { append("Playlist: ").append(it.type).append(", ").append(vm.channels.size).append(" ch\n") }
    vm.ctl.error?.let { append("Player error: ").append(it).append('\n') }
}

/** Last warning/error lines, first line of each entry only. */
private fun recentProblems(count: Int): String =
    AppLog.snapshot()
        .filter { it.contains(" E/") || it.contains(" W/") }
        .map { it.lineSequence().first().take(150) }
        .takeLast(count)
        .joinToString("\n")

private class Mail(val subject: String, val body: String)

private fun buildMail(ctx: Context, vm: AppViewModel, kind: FeedbackKind, problems: Int, crash: String = ""): Mail {
    val diag = diagnostics(vm)
    return when (kind) {
        FeedbackKind.BUG -> Mail(
            "[BG IPTV Player] Bug ${BuildConfig.VERSION_NAME}",
            ctx.getString(R.string.fb_bug_template) + "\n\n---\n" + diag +
                (if (crash.isNotBlank()) "Crash:\n$crash\n" else "") +
                (if (problems > 0) "Log:\n" + recentProblems(problems) else ""),
        )
        FeedbackKind.IDEA -> Mail(
            "[BG IPTV Player] Suggestion",
            ctx.getString(R.string.fb_idea_template) + "\n\n---\n" + diag,
        )
        FeedbackKind.CONTACT -> Mail("[BG IPTV Player]", "\n\n---\n" + diag)
    }
}

private fun mailtoUri(email: String, m: Mail): String =
    "mailto:$email?subject=${Uri.encode(m.subject)}&body=${Uri.encode(m.body)}"

private fun qr(text: String, size: Int): ImageBitmap? = try {
    val hints = mapOf(
        EncodeHintType.CHARACTER_SET to "UTF-8",
        EncodeHintType.MARGIN to 2,
        EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L,
    )
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints)
    val w = m.width
    val h = m.height
    val px = IntArray(w * h)
    for (y in 0 until h) {
        for (x in 0 until w) {
            px[y * w + x] = if (m.get(x, y)) android.graphics.Color.BLACK else android.graphics.Color.WHITE
        }
    }
    Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
} catch (e: Exception) {
    null
}

@Composable
fun FeedbackDialog(vm: AppViewModel, kind: FeedbackKind, onDismiss: () -> Unit, crash: String? = null) {
    val ctx = LocalContext.current
    val email = BuildConfig.SUPPORT_EMAIL
    val fr = remember { FocusRequester() }
    BackHandler { onDismiss() }
    LaunchedEffect(Unit) { fr.focusSoon() }

    // Shrink the attached log until the QR code fits comfortably
    val code = remember(kind) {
        if (email.isBlank()) {
            null
        } else {
            var result: ImageBitmap? = null
            // a crash report keeps the crash summary first and drops log lines before shortening it
            val tries = listOf(8 to 600, 5 to 600, 3 to 600, 1 to 400, 0 to 400, 0 to 200)
            for ((n, cl) in tries) {
                val uri = mailtoUri(email, buildMail(ctx, vm, kind, n, crash.orEmpty().take(cl)))
                if (uri.length > 2200) continue
                result = qr(uri, 600)
                if (result != null) break
            }
            result
        }
    }
    val title = stringResource(
        when (kind) {
            FeedbackKind.BUG -> R.string.fb_bug
            FeedbackKind.IDEA -> R.string.fb_idea
            FeedbackKind.CONTACT -> R.string.fb_contact
        }
    )
    val noApp = stringResource(R.string.fb_no_mail_app)

    Box(Modifier.fillMaxSize().background(Color(0xCC000000)), contentAlignment = Alignment.Center) {
        Row(
            Modifier
                .background(Palette.panel2, RoundedCornerShape(14.dp))
                .padding(28.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (code != null) {
                Image(
                    bitmap = code,
                    contentDescription = null,
                    filterQuality = FilterQuality.None,
                    modifier = Modifier
                        .size(260.dp)
                        .background(Color.White, RoundedCornerShape(8.dp))
                        .padding(6.dp),
                )
                Spacer(Modifier.width(28.dp))
            }
            Column(Modifier.width(380.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, color = Palette.text, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                if (email.isBlank()) {
                    Text(stringResource(R.string.fb_not_configured), color = Palette.sub, fontSize = 15.sp)
                } else {
                    Text(stringResource(R.string.fb_scan), color = Palette.sub, fontSize = 15.sp)
                    Text(email, color = LocalAccent.current, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(6.dp))
                    TvButton(stringResource(R.string.fb_open_mail), modifier = Modifier.fillMaxWidth(), focusRequester = fr) {
                        val m = buildMail(ctx, vm, kind, 0, crash.orEmpty())
                        val text = if (kind == FeedbackKind.BUG) {
                            m.body + "\n\nLog:\n" + AppLog.snapshot().takeLast(300).joinToString("\n")
                        } else {
                            m.body
                        }
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "message/rfc822"
                            putExtra(Intent.EXTRA_EMAIL, arrayOf(email))
                            putExtra(Intent.EXTRA_SUBJECT, m.subject)
                            putExtra(Intent.EXTRA_TEXT, text)
                        }
                        try {
                            ctx.startActivity(intent)
                        } catch (e: Exception) {
                            vm.showToast(noApp)
                        }
                    }
                }
                TvButton(
                    stringResource(R.string.fb_close),
                    modifier = Modifier.fillMaxWidth(),
                    focusRequester = if (email.isBlank()) fr else null,
                    onClick = onDismiss,
                )
            }
        }
    }
}

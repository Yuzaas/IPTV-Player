package com.yuzaas.iptvplayer.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.yuzaas.iptvplayer.AppViewModel
import com.yuzaas.iptvplayer.R
import com.yuzaas.iptvplayer.data.PhoneServer

private fun qrCode(text: String): ImageBitmap? = try {
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 512, 512, mapOf(EncodeHintType.MARGIN to 2))
    val px = IntArray(m.width * m.height)
    for (y in 0 until m.height) for (x in 0 until m.width) {
        px[y * m.width + x] = if (m.get(x, y)) android.graphics.Color.BLACK else android.graphics.Color.WHITE
    }
    Bitmap.createBitmap(px, m.width, m.height, Bitmap.Config.ARGB_8888).asImageBitmap()
} catch (e: Exception) {
    null
}

/** Phone access: add playlists and back up / restore from a phone browser in the same network. */
@Composable
fun PhoneScreen(vm: AppViewModel, onClose: () -> Unit) {
    val fr = remember { FocusRequester() }
    var url by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    val server = remember {
        PhoneServer(
            page = { phonePage(vm) },
            backup = { vm.exportBackup() },
            onPlaylist = { vm.addPlaylistFromPhone(it) },
            onRestore = { vm.importBackup(it) },
        )
    }
    DisposableEffect(Unit) {
        val ip = PhoneServer.localIp()
        if (ip != null && server.start()) url = "http://$ip:${server.port}/${server.token}/" else failed = true
        onDispose { server.stop() }
    }
    BackHandler { onClose() }
    LaunchedEffect(Unit) { fr.focusSoon() }
    val code = remember(url) { url?.let { qrCode(it) } }

    Box(Modifier.fillMaxSize().background(Palette.bg), contentAlignment = Alignment.Center) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (code != null) {
                Image(
                    bitmap = code,
                    contentDescription = null,
                    filterQuality = FilterQuality.None,
                    modifier = Modifier.size(280.dp).background(Color.White, RoundedCornerShape(10.dp)).padding(8.dp),
                )
                Spacer(Modifier.width(36.dp))
            }
            Column(Modifier.width(460.dp)) {
                Text(stringResource(R.string.phone_title), color = Palette.text, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                if (failed) {
                    Text(stringResource(R.string.phone_failed), color = Palette.sub, fontSize = 16.sp)
                } else {
                    Text(stringResource(R.string.phone_hint), color = Palette.sub, fontSize = 16.sp, lineHeight = 23.sp)
                    Spacer(Modifier.height(12.dp))
                    Text(url ?: "…", color = LocalAccent.current, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(12.dp))
                    Text(stringResource(R.string.phone_note), color = Palette.dim, fontSize = 13.sp, lineHeight = 19.sp)
                }
                Spacer(Modifier.height(24.dp))
                TvButton(stringResource(R.string.fb_close), modifier = Modifier.width(200.dp), focusRequester = fr, onClick = onClose)
            }
        }
    }
}

private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

/** Self-contained page served to the phone (no external resources). */
private fun phonePage(vm: AppViewModel): String {
    val names = vm.playlists.joinToString("") { "<li>${esc(it.name)} <small>(${it.type})</small></li>" }
    return """<!DOCTYPE html><html lang="bg"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><title>BG IPTV Player</title>
<style>
body{font-family:system-ui,sans-serif;background:#0b0d12;color:#eef1f6;margin:0;padding:18px;max-width:560px;margin:auto}
h1{font-size:22px;margin:4px 0 14px}h2{font-size:17px;margin:22px 0 8px;color:#7fb3ff}
label{display:block;font-size:13px;color:#a3abb9;margin:10px 0 4px}
input,select,textarea{width:100%;box-sizing:border-box;padding:11px;border-radius:8px;border:1px solid #2a3142;background:#171a23;color:#eef1f6;font-size:15px}
button,.btn{display:inline-block;margin-top:14px;padding:12px 18px;border:0;border-radius:8px;background:#2f80ed;color:#fff;font-size:15px;text-decoration:none}
.card{background:#12151d;border-radius:12px;padding:14px 16px;margin-bottom:14px}#msg{margin-top:10px;color:#14c8b0}
small{color:#6b7280}ul{padding-left:18px}
</style></head><body>
<h1>BG IPTV Player</h1>
<div class="card"><h2>Добави плейлиста / Add playlist</h2>
<form id="pl">
<label>Тип / Type</label><select name="type" id="type"><option value="m3u">M3U</option><option value="xtream">Xtream Codes</option></select>
<label>Име / Name</label><input name="name">
<label id="ul">URL на плейлиста / Playlist URL</label><input name="url" required>
<div id="xt" style="display:none"><label>Потребител / Username</label><input name="user"><label>Парола / Password</label><input name="pass" type="password"></div>
<label>EPG URL</label><input name="epg">
<label>User-Agent</label><input name="ua">
<button type="submit">Изпрати / Send</button><div id="msg1"></div>
</form></div>
<div class="card"><h2>Архив / Backup</h2>
<a class="btn" href="backup.json">Изтегли архив / Download backup</a>
<p><small>Архивът съдържа и паролите на плейлистите. Пазете го. / The backup contains playlist passwords.</small></p></div>
<div class="card"><h2>Възстановяване / Restore</h2>
<input type="file" id="file" accept=".json,application/json">
<button id="rs">Възстанови / Restore</button><div id="msg2"></div></div>
<div class="card"><h2>Плейлисти / Playlists</h2><ul>$names</ul></div>
<script>
const t=document.getElementById('type');t.onchange=()=>{const x=t.value==='xtream';
document.getElementById('xt').style.display=x?'block':'none';
document.getElementById('ul').textContent=x?'Сървър / Server (http://host:port)':'URL на плейлиста / Playlist URL';};
document.getElementById('pl').onsubmit=async e=>{e.preventDefault();
const r=await fetch('playlist',{method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded'},body:new URLSearchParams(new FormData(e.target)).toString()});
document.getElementById('msg1').textContent=await r.text();};
document.getElementById('rs').onclick=async()=>{const f=document.getElementById('file').files[0];if(!f)return;
const r=await fetch('restore',{method:'POST',headers:{'Content-Type':'application/json'},body:await f.text()});
document.getElementById('msg2').textContent=await r.text();};
</script></body></html>"""
}

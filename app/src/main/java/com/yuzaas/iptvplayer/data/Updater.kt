package com.yuzaas.iptvplayer.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.yuzaas.iptvplayer.AppLog
import com.yuzaas.iptvplayer.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * SmartTube-style updater for the GitHub (sideload) build:
 * reads the latest release of a public repo, downloads the APK after the user confirms,
 * checks that it is signed with the same key and opens the system installer.
 */
object Updater {

    data class Release(
        val version: String,
        val versionCode: Int,
        val notes: String,
        val apkUrl: String,
        val size: Long,
    )

    val enabled: Boolean get() = BuildConfig.SELF_UPDATE

    private val codeInName = Regex("""-(\d+)\.apk$""")

    /** Newest release if it is newer than this build, otherwise null. */
    suspend fun check(): Release? = withContext(Dispatchers.IO) {
        if (!enabled) return@withContext null
        val url = "https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest"
        val o = JSONObject(Http.getString(url, Http.DEFAULT_UA))
        val assets = o.optJSONArray("assets")
        var apkUrl = ""
        var size = 0L
        var code = 0
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val a = assets.optJSONObject(i) ?: continue
                val name = a.optString("name")
                if (!name.endsWith(".apk")) continue
                apkUrl = a.optString("browser_download_url")
                size = a.optLong("size")
                code = codeInName.find(name)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                break
            }
        }
        val version = o.optString("tag_name").removePrefix("v")
        AppLog.i("Update", "latest release $version (code $code), installed ${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})")
        if (apkUrl.isEmpty() || code <= BuildConfig.VERSION_CODE) return@withContext null
        Release(version, code, o.optString("body").trim(), apkUrl, size)
    }

    private fun dir(ctx: Context) = File(ctx.cacheDir, "updates").also { it.mkdirs() }

    /** Downloads the APK; [progress] gets 0..1. */
    suspend fun download(ctx: Context, r: Release, progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val target = File(dir(ctx), "update-${r.versionCode}.apk")
        val tmp = File(dir(ctx), "update.part")
        dir(ctx).listFiles()?.forEach { it.delete() }
        Http.open(r.apkUrl, Http.DEFAULT_UA).use { resp ->
            val body = resp.body ?: throw IOException("Empty download")
            val total = if (r.size > 0) r.size else body.contentLength()
            body.byteStream().use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) progress((done.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
        }
        if (r.size > 0 && tmp.length() != r.size) throw IOException("Incomplete download")
        tmp.renameTo(target)
        if (!sameSigner(ctx, target)) {
            target.delete()
            throw SecurityException("The downloaded APK is not signed with the app's key")
        }
        AppLog.i("Update", "downloaded ${target.length() / 1024} KB, signature OK")
        target
    }

    @Suppress("DEPRECATION")
    private fun signatures(info: PackageInfo?): Set<String> {
        if (info == null) return emptySet()
        val sigs = if (Build.VERSION.SDK_INT >= 28) {
            info.signingInfo?.let { if (it.hasMultipleSigners()) it.apkContentsSigners else it.signingCertificateHistory }
        } else {
            info.signatures
        } ?: return emptySet()
        val md = MessageDigest.getInstance("SHA-256")
        return sigs.map { s -> md.digest(s.toByteArray()).joinToString("") { "%02x".format(it) } }.toSet()
    }

    @Suppress("DEPRECATION")
    private fun sameSigner(ctx: Context, apk: File): Boolean {
        val pm = ctx.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val mine = signatures(pm.getPackageInfo(ctx.packageName, flags))
        val theirs = signatures(pm.getPackageArchiveInfo(apk.absolutePath, flags))
        return mine.isNotEmpty() && theirs.isNotEmpty() && mine.intersect(theirs).isNotEmpty()
    }

    /** Android 8+: the user must allow this app to install apps. */
    fun canInstall(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 26 || ctx.packageManager.canRequestPackageInstalls()

    /** Opens the "Install unknown apps" switch for this app. Returns false if the box has no such screen. */
    fun openInstallPermission(ctx: Context): Boolean = try {
        ctx.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        true
    } catch (e: Exception) {
        AppLog.w("Update", "no unknown-sources settings screen on this device", e)
        false
    }

    fun install(ctx: Context, apk: File) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.updates", apk)
        AppLog.i("Update", "opening system installer")
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

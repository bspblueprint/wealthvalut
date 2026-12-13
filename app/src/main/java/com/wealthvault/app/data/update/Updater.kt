package com.wealthvault.app.data.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.wealthvault.app.data.kite.KeystoreCipher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** The private repository WealthVault's own builds are published to as GitHub Releases. */
const val UPDATE_REPO = "bspblueprint/wealthvalut"

/** The token works, but no build of main has been published as a release yet. */
class NoReleaseYet : IOException("Nothing is published on GitHub yet. The first release appears after the update pull request is merged and main finishes building.")

/** One published build: its version, notes and the APK file for this kind of build (release or debug). */
data class ReleaseInfo(
    val versionCode: Int,
    val versionName: String,
    val notes: String,
    val assetId: Long,
    val assetName: String,
    val size: Long,
    /** False when the build wasn't signed with the permanent key. */
    val fixedKey: Boolean,
)

/** What the update page shows. The token itself never leaves [Updater]. */
data class UpdateStatus(
    val configured: Boolean = false,
    val maskedToken: String = "",
    val autoCheck: Boolean = true,
    val lastCheckAt: Long = 0L,
)

/** Everything the update page and the Settings tab badge read; shared by every screen. */
data class UpdateUi(
    val status: UpdateStatus = UpdateStatus(),
    val installedVersion: Int = 0,
    val latest: ReleaseInfo? = null,
    val busy: Boolean = false,
    /** 0..1 while an update downloads. */
    val progress: Float? = null,
    val file: String? = null,
    val note: String? = null,
    /** The downloaded file is signed with another key, so Android would refuse it. */
    val keyMismatch: Boolean = false,
    /** The last check found the repository but no published build. */
    val noRelease: Boolean = false,
) {
    val available: Boolean get() = latest != null && latest.versionCode > installedVersion
}

/** Reads GitHub Releases' answers (kept apart from the network so it can be tested). */
object ReleaseParser {
    private val json = Json { ignoreUnknownKeys = true }
    private fun JsonElement?.o(k: String) = (this as? JsonObject)?.get(k)?.takeIf { it !is JsonNull }
    private fun JsonElement?.s() = (this as? JsonPrimitive)?.content

    /** "v1.0.112" → 112; "build-112" → 112. */
    fun buildNumber(tag: String): Int? = Regex("(\\d+)$").find(tag.trim())?.groupValues?.get(1)?.toIntOrNull()

    /**
     * The newest release, with the APK that matches this app: the debug app (…-debug.apk) or
     * the normal one. They are separate apps on the phone, so each only updates itself.
     */
    fun latest(text: String, debug: Boolean = false): ReleaseInfo? {
        val r = runCatching { json.parseToJsonElement(text) }.getOrNull() ?: return null
        val tag = r.o("tag_name").s() ?: return null
        val code = buildNumber(tag) ?: return null
        val apk = (r.o("assets") as? JsonArray).orEmpty().firstOrNull {
            val name = it.o("name").s().orEmpty()
            name.endsWith(".apk", true) && name.contains("-debug", true) == debug
        } ?: return null
        val body = r.o("body").s().orEmpty()
        return ReleaseInfo(
            versionCode = code,
            versionName = tag.removePrefix("v"),
            notes = body.lines().filterNot { it.startsWith("signing:", true) || it.startsWith("certificate", true) }.joinToString("\n").trim(),
            assetId = (apk.o("id") as? JsonPrimitive)?.longOrNull ?: return null,
            assetName = apk.o("name").s().orEmpty(),
            size = (apk.o("size") as? JsonPrimitive)?.longOrNull ?: 0L,
            fixedKey = body.lines().any { it.trim().equals("signing: fixed", true) },
        )
    }
}

/**
 * Finds, downloads and hands the newest build to Android's installer. The repository is
 * private, so GitHub needs a read-only token the user makes and pastes in Settings; it is kept
 * encrypted on the phone (Android Keystore), sent only to api.github.com, and never shown again.
 * Android asks the user to confirm every install.
 */
@Singleton
class Updater @Inject constructor(@ApplicationContext private val context: Context) {
    private val http = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
    private val file = File(context.filesDir, "update.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /** Shared by the Settings page and the tab badge, so both always agree. */
    val ui = MutableStateFlow(UpdateUi())

    /** True for the debug app (com.wealthvault.app.debug), which updates from the …-debug.apk file. */
    private val debugApp = context.packageName.endsWith(".debug")

    @Serializable
    private data class Blob(val token: String? = null, val autoCheck: Boolean = true, val lastCheckAt: Long = 0L)

    private fun load(): Blob = runCatching { json.decodeFromString(Blob.serializer(), file.readText()) }.getOrDefault(Blob())

    @Synchronized
    private fun edit(change: (Blob) -> Blob) {
        file.writeText(json.encodeToString(Blob.serializer(), change(load())))
    }

    private fun token(): String? = KeystoreCipher.decrypt(load().token)

    fun status(): UpdateStatus {
        val b = load()
        val t = KeystoreCipher.decrypt(b.token)
        return UpdateStatus(t != null, t?.let { "…" + it.takeLast(4) }.orEmpty(), b.autoCheck, b.lastCheckAt)
    }

    fun saveToken(token: String) = edit { it.copy(token = KeystoreCipher.encrypt(token.trim())) }
    fun clearToken() = edit { it.copy(token = null) }
    fun setAutoCheck(on: Boolean) = edit { it.copy(autoCheck = on) }

    /** This phone's build number of the app. */
    fun installedVersion(): Int = runCatching {
        PackageInfoCompat.getLongVersionCode(context.packageManager.getPackageInfo(context.packageName, 0)).toInt()
    }.getOrDefault(0)

    private fun request(url: String, accept: String): Request {
        val t = token() ?: throw IOException("Add a GitHub token in Settings › App updates first")
        return Request.Builder().url(url)
            .header("Authorization", "Bearer $t")
            .header("Accept", accept)
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "WealthVault-Android")
            .build()
    }

    /** The newest published build. */
    suspend fun latest(): ReleaseInfo = withContext(Dispatchers.IO) {
        http.newCall(request("https://api.github.com/repos/$UPDATE_REPO/releases/latest", "application/vnd.github+json")).execute().use { r ->
            val body = r.body?.string().orEmpty()
            edit { it.copy(lastCheckAt = System.currentTimeMillis()) }
            when (r.code) {
                200 -> ReleaseParser.latest(body, debugApp) ?: throw IOException("The newest release on GitHub has no app file yet")
                401 -> throw IOException("GitHub didn't accept the token. It may have expired; make a new one and paste it here.")
                // GitHub answers 404 both when the token can't see the repository and when it has no release yet
                403, 404 -> {
                    if (canSeeRepo()) throw NoReleaseYet()
                    throw IOException("The token can't see the wealthvalut repository. Give it read access to Contents for that repository.")
                }
                else -> throw IOException("GitHub answered ${r.code}. Try again later.")
            }
        }
    }

    /** True when the token can read the repository itself (so a 404 on releases means none is published yet). */
    private fun canSeeRepo(): Boolean = runCatching {
        http.newCall(request("https://api.github.com/repos/$UPDATE_REPO", "application/vnd.github+json")).execute().use { it.code == 200 }
    }.getOrDefault(false)

    /**
     * Downloads the build's APK into the app's cache. GitHub sends the file from its storage
     * servers; OkHttp drops the token when it follows that redirect to another host.
     */
    suspend fun download(info: ReleaseInfo, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val out = File(dir, "wealthvault-${info.versionName}.apk")
        http.newCall(request("https://api.github.com/repos/$UPDATE_REPO/releases/assets/${info.assetId}", "application/octet-stream")).execute().use { r ->
            if (!r.isSuccessful) throw IOException("The download stopped (GitHub answered ${r.code})")
            val body = r.body ?: throw IOException("The download was empty")
            val total = body.contentLength().takeIf { it > 0 } ?: info.size
            body.byteStream().use { input ->
                out.outputStream().use { o ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        o.write(buf, 0, n)
                        done += n
                        if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
        }
        out
    }

    /** True when the downloaded APK is signed with the same key as the app on this phone. */
    fun sameKey(apk: File): Boolean? = runCatching {
        val pm = context.packageManager
        val mine = signatures(pm.getPackageInfo(context.packageName, signingFlag()))
        val theirs = signatures(pm.getPackageArchiveInfo(apk.path, signingFlag()) ?: return null)
        if (mine.isEmpty() || theirs.isEmpty()) null else mine == theirs
    }.getOrNull()

    @Suppress("DEPRECATION")
    private fun signingFlag() = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES

    @Suppress("DEPRECATION")
    private fun signatures(p: PackageInfo): Set<String> =
        (if (Build.VERSION.SDK_INT >= 28) p.signingInfo?.apkContentsSigners else p.signatures).orEmpty().map { it.toCharsString() }.toSet()

    /** Android lets an app open its installer only after the user allows it once for this app. */
    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun allowInstallsIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun startActivity(intent: Intent) = context.startActivity(intent)

    /** Opens Android's own installer for the file; the user confirms there. */
    fun installIntent(apk: File): Intent {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".updates", apk)
        return Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

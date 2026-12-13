package com.dele.ascend

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.widget.Toast
import java.io.File

/**
 * Installs new builds of your own apps without the laptop: drop the .apk files into a folder on the
 * tablet (for example Download, from email, Drive or a USB copy), and Novrin finds the newer ones.
 * Android always asks you to confirm each install, and only builds signed with the same key are accepted.
 */
object AppUpdates {
    /** The apps Novrin looks after. */
    val OWN = mapOf(
        "org.aevora.home" to "Novrin",
        "org.aevora.pocket" to "ECHO",
    )
    /** Any app whose package starts with one of these also counts as yours. */
    private val OWN_PREFIXES = listOf("org.aevora.", "org.novrin.", "com.dele.")

    data class Found(val pkg: String, val name: String, val version: String, val code: Long, val installedCode: Long, val file: File)

    private fun isOwn(pkg: String) = pkg in OWN || OWN_PREFIXES.any { pkg.startsWith(it) }

    fun folder(ctx: Context): Uri? = ctx.getSharedPreferences("aevora-updates", Context.MODE_PRIVATE)
        .getString("tree", null)?.let(Uri::parse)

    fun setFolder(ctx: Context, tree: Uri) {
        runCatching {
            ctx.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.getSharedPreferences("aevora-updates", Context.MODE_PRIVATE).edit().putString("tree", tree.toString()).apply()
    }

    private fun installedCode(ctx: Context, pkg: String): Long = runCatching {
        val pi = ctx.packageManager.getPackageInfo(pkg, 0)
        if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()
    }.getOrDefault(-1L)

    /** Copies one .apk into the cache and reads what it is. Null when it isn't one of your apps. */
    fun inspect(ctx: Context, uri: Uri, allowAny: Boolean = false): Found? {
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
        val f = File(dir, "u" + Integer.toHexString(uri.toString().hashCode()) + ".apk")
        ctx.contentResolver.openInputStream(uri)?.use { inp -> f.outputStream().use { inp.copyTo(it) } } ?: return null
        val info = ctx.packageManager.getPackageArchiveInfo(f.path, 0)
        val pkg = info?.packageName
        if (info == null || pkg == null || (!allowAny && !isOwn(pkg))) { f.delete(); return null }
        info.applicationInfo?.let { it.sourceDir = f.path; it.publicSourceDir = f.path }
        val name = OWN[pkg] ?: info.applicationInfo?.loadLabel(ctx.packageManager)?.toString() ?: pkg
        val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
        return Found(pkg, name, info.versionName ?: "?", code, installedCode(ctx, pkg), f)
    }

    /** Looks through the chosen folder for newer builds of your apps (newest file per app). */
    fun scan(ctx: Context): List<Found> {
        val tree = folder(ctx) ?: return emptyList()
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val apks = mutableListOf<Pair<Uri, Long>>()
        ctx.contentResolver.query(children, arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED), null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val name = c.getString(1) ?: continue
                if (name.endsWith(".apk", ignoreCase = true))
                    apks += DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)) to c.getLong(2)
            }
        }
        val best = HashMap<String, Found>()
        apks.sortedByDescending { it.second }.take(30).forEach { (uri, _) ->
            val f = runCatching { inspect(ctx, uri) }.getOrNull() ?: return@forEach
            val cur = best[f.pkg]
            if (f.code > f.installedCode && (cur == null || f.code > cur.code)) { cur?.file?.delete(); best[f.pkg] = f }
            else f.file.delete()
        }
        return best.values.sortedBy { it.name }
    }

    /** Hands the file to Android's installer; Android shows its own confirmation. */
    fun install(ctx: Context, f: Found) {
        if (Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()) {
            Toast.makeText(ctx, "Allow Novrin to install apps, then tap Install again.", Toast.LENGTH_LONG).show()
            runCatching {
                ctx.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            return
        }
        val pi = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply { setAppPackageName(f.pkg) }
        val id = pi.createSession(params)
        pi.openSession(id).use { s ->
            s.openWrite("base.apk", 0, f.file.length()).use { out -> f.file.inputStream().use { it.copyTo(out) }; s.fsync(out) }
            val result = Intent(ctx, InstallResult::class.java).putExtra("name", f.name).putExtra("path", f.file.path)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            s.commit(PendingIntent.getBroadcast(ctx, id, result, flags).intentSender)
        }
    }
}

/** Android's answer to an install: shows the confirm screen, then says how it went. */
class InstallResult : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val name = intent.getStringExtra("name") ?: "App"
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)?.let { runCatching { ctx.startActivity(it) } }
                return
            }
            PackageInstaller.STATUS_SUCCESS -> Toast.makeText(ctx, "$name updated", Toast.LENGTH_LONG).show()
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                Toast.makeText(ctx, "$name: this file was signed with a different key, so Android won't install it over the current one.", Toast.LENGTH_LONG).show()
            PackageInstaller.STATUS_FAILURE_ABORTED -> Toast.makeText(ctx, "$name update cancelled", Toast.LENGTH_SHORT).show()
            else -> Toast.makeText(ctx, "$name couldn't be installed: " +
                (intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "unknown reason"), Toast.LENGTH_LONG).show()
        }
        intent.getStringExtra("path")?.let { runCatching { java.io.File(it).delete() } }
    }
}

/** True when this app is allowed to ask Android to install packages. */
fun canInstallApps(ctx: Context): Boolean = Build.VERSION.SDK_INT < 26 || ctx.packageManager.canRequestPackageInstalls()

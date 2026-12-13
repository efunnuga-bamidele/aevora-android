package com.dele.ascend

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Backup and restore of your Novrin setup: the launcher's settings, layout and My Home devices.
 *
 * Sign-ins (Amazon cookie, Tapo and Smart Life keys) only go into a backup locked with a password you
 * choose, so a backup file lying in Documents never gives anyone your accounts.
 * The automatic backup (Documents/Novrin) leaves sign-ins out.
 */
object Backup {
    private const val FORMAT = 1
    private const val ITER = 120_000
    private const val AUTO_NAME = "Novrin-auto-backup.json"
    private const val AUTO_EVERY_MS = 20L * 3_600_000

    class NeedsPassword : Exception("This backup is locked. Type its password.")

    /** Everything worth keeping, as JSON. Sign-ins are included only when [withSignIns]. */
    fun snapshot(ctx: Context, withSignIns: Boolean): JSONObject {
        val sp = ctx.getSharedPreferences("ascend", Context.MODE_PRIVATE)
        val prefs = JSONObject()
        sp.all.forEach { (k, v) ->
            val e = when (v) {
                is String -> JSONObject().put("t", "s").put("v", v)
                is Int -> JSONObject().put("t", "i").put("v", v)
                is Long -> JSONObject().put("t", "l").put("v", v)
                is Float -> JSONObject().put("t", "f").put("v", v.toDouble())
                is Boolean -> JSONObject().put("t", "b").put("v", v)
                is Set<*> -> JSONObject().put("t", "set").put("v", JSONArray(v.map { it.toString() }))
                else -> null
            }
            if (e != null) prefs.put(k, e)
        }
        val home = SmartHome.exportSetup(ctx, withSignIns)
        return JSONObject().put("aevoraBackup", FORMAT)
            .put("created", System.currentTimeMillis())
            .put("app", BuildConfig.VERSION_NAME)
            .put("signIns", withSignIns)
            .put("launcher", prefs)
            .put("myHome", home)
    }

    /** The file text: plain JSON, or locked with [password] (AES-GCM, key from PBKDF2) when one is given. */
    fun encode(json: JSONObject, password: String?): String {
        if (password.isNullOrEmpty()) return json.toString(2)
        val rnd = SecureRandom()
        val salt = ByteArray(16).also(rnd::nextBytes)
        val iv = ByteArray(12).also(rnd::nextBytes)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key(password, salt), GCMParameterSpec(128, iv))
        val data = c.doFinal(json.toString().toByteArray())
        fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
        return JSONObject().put("aevoraBackup", FORMAT).put("locked", true)
            .put("salt", b64(salt)).put("iv", b64(iv)).put("data", b64(data)).toString(2)
    }

    /** Reads a backup file's text back into JSON. Throws [NeedsPassword] for a locked file without one. */
    fun decode(text: String, password: String?): JSONObject {
        val o = JSONObject(text)
        require(o.has("aevoraBackup")) { "That file isn't an Novrin backup." }
        if (!o.optBoolean("locked")) return o
        if (password.isNullOrEmpty()) throw NeedsPassword()
        fun b(k: String) = Base64.decode(o.getString(k), Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(password, b("salt")), GCMParameterSpec(128, b("iv")))
        val plain = runCatching { c.doFinal(b("data")) }.getOrElse { throw IllegalArgumentException("Wrong password for this backup.") }
        return JSONObject(String(plain))
    }

    private fun key(password: String, salt: ByteArray): SecretKeySpec {
        val f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val raw = f.generateSecret(PBEKeySpec(password.toCharArray(), salt, ITER, 256)).encoded
        return SecretKeySpec(raw, "AES")
    }

    /** Puts a backup back. The launcher must restart afterwards to pick everything up. Returns a summary. */
    fun restore(ctx: Context, json: JSONObject): String {
        val prefs = json.optJSONObject("launcher") ?: JSONObject()
        val ed = ctx.getSharedPreferences("ascend", Context.MODE_PRIVATE).edit().clear()
        prefs.keys().forEach { k ->
            val e = prefs.optJSONObject(k) ?: return@forEach
            when (e.optString("t")) {
                "s" -> ed.putString(k, e.optString("v"))
                "i" -> ed.putInt(k, e.optInt("v"))
                "l" -> ed.putLong(k, e.optLong("v"))
                "f" -> ed.putFloat(k, e.optDouble("v").toFloat())
                "b" -> ed.putBoolean(k, e.optBoolean("v"))
                "set" -> ed.putStringSet(k, e.optJSONArray("v")?.let { a -> (0 until a.length()).map { a.optString(it) }.toSet() } ?: emptySet())
            }
        }
        ed.commit()
        val home = json.optJSONObject("myHome")
        val devices = if (home != null) SmartHome.restoreSetup(ctx, home) else 0
        val when_ = SimpleDateFormat("d MMM yyyy, HH:mm", Locale.UK).format(Date(json.optLong("created")))
        return buildString {
            append("Restored your Novrin setup from $when_")
            if (devices > 0) append(" with $devices My Home devices")
            if (!json.optBoolean("signIns")) append(". Sign-ins weren't in this backup, so add them again in My Home › Settings")
            append(".")
        }
    }

    fun write(ctx: Context, uri: Uri, text: String) {
        ctx.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) } ?: error("Couldn't write the file.")
    }

    fun read(ctx: Context, uri: Uri): String =
        ctx.contentResolver.openInputStream(uri)?.use { it.bufferedReader().readText() } ?: error("Couldn't open the file.")

    fun suggestedName(): String = "Novrin-backup-" + SimpleDateFormat("yyyy-MM-dd", Locale.UK).format(Date()) + ".json"

    /**
     * Keeps Documents/Novrin/Novrin-auto-backup.json up to date (at most once every 20 hours).
     * Survives uninstalling Novrin; restore it from Settings › Home › Backup & restore.
     */
    fun autoBackup(ctx: Context, force: Boolean = false) {
        val sp = ctx.getSharedPreferences("aevora-backup", Context.MODE_PRIVATE)
        val last = sp.getLong("autoAt", 0)
        if (!force && System.currentTimeMillis() - last < AUTO_EVERY_MS) return
        runCatching {
            val text = encode(snapshot(ctx, withSignIns = false), null)
            val cr = ctx.contentResolver
            val files = MediaStore.Files.getContentUri("external")
            val dir = Environment.DIRECTORY_DOCUMENTS + "/Novrin/"
            var uri: Uri? = sp.getString("autoUri", null)?.let(Uri::parse)
            if (uri != null && runCatching { cr.openOutputStream(uri!!, "wt")?.use { it.write(text.toByteArray()) } != null }.getOrDefault(false)) {
                // updated in place
            } else {
                val v = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, AUTO_NAME)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, dir)
                }
                uri = cr.insert(files, v) ?: error("no uri")
                cr.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) }
                sp.edit().putString("autoUri", uri.toString()).apply()
            }
            sp.edit().putLong("autoAt", System.currentTimeMillis()).apply()
        }
    }

    /** When the automatic backup last ran (0 = never). */
    fun lastAuto(ctx: Context): Long = ctx.getSharedPreferences("aevora-backup", Context.MODE_PRIVATE).getLong("autoAt", 0)
}

/** Starts Novrin afresh (used after a restore so every screen reloads the restored settings). */
fun restartLauncher(ctx: Context) {
    val i = android.content.Intent(ctx, MainActivity::class.java)
        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
    val pi = android.app.PendingIntent.getActivity(ctx, 41, i,
        android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_CANCEL_CURRENT)
    val am = ctx.getSystemService(android.app.AlarmManager::class.java)
    runCatching { am?.set(android.app.AlarmManager.RTC, System.currentTimeMillis() + 600, pi) }
    runCatching { ctx.startActivity(i) }
    Runtime.getRuntime().exit(0)
}

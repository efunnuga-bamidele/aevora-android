package com.dele.ascend

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/** Field extras: QR/barcode scanner, Dele's Flange Torque app and the Novrin Hub agent, found by name. */
object FieldApps {
    /** Scans a QR code or barcode with Google's scanner; links open, anything else is copied. */
    fun scan(ctx: Context) {
        runCatching {
            com.google.mlkit.vision.codescanner.GmsBarcodeScanning.getClient(ctx).startScan()
                .addOnSuccessListener { code ->
                    val text = code.rawValue ?: return@addOnSuccessListener
                    if (text.startsWith("http://") || text.startsWith("https://")) {
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(text)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    } else {
                        ctx.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Scanned code", text))
                        Toast.makeText(ctx, "Copied: " + text.take(80), Toast.LENGTH_LONG).show()
                    }
                }
                .addOnFailureListener { Toast.makeText(ctx, "The scanner needs Google Play services.", Toast.LENGTH_LONG).show() }
        }.onFailure { Toast.makeText(ctx, "The scanner isn't available on this device.", Toast.LENGTH_LONG).show() }
    }

    /** An installed app whose package or name matches, e.g. Flange Torque. */
    fun find(ctx: Context, vararg words: String): Intent? {
        val pm = ctx.packageManager
        val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        val hit = apps.firstOrNull { r ->
            val label = r.loadLabel(pm).toString().lowercase()
            val pkg = r.activityInfo.packageName.lowercase()
            words.all { w -> label.contains(w) || pkg.contains(w) }
        } ?: return null
        return pm.getLaunchIntentForPackage(hit.activityInfo.packageName)
    }
}

package com.dele.ascend

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast

/** Opened only by Home Sockets' "Send to Aevora" (aevora://homesockets?d=…): saves the setup privately, then shows Smart home. */
class HomeLinkActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val packed = intent?.data?.takeIf { it.scheme == "aevora" && it.host == "homesockets" }?.getQueryParameter("d")
        val ok = packed != null && SmartHome.importPacked(applicationContext, packed)
        Toast.makeText(this, if (ok) "Home Sockets setup received: ${SmartHome.devices.size} devices"
            else "That link didn't contain a Home Sockets setup", Toast.LENGTH_LONG).show()
        if (ok) {
            SmartHome.openRequested = true
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        }
        finish()
    }
}

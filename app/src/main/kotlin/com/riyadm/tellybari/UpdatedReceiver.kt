package com.riyadm.tellybari

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.riyadm.tellybari.core.data.update.UpdateRelaunch

/**
 * Runs in the new version right after an update. When the update was started from TellyBari's own "Update now"
 * (see [UpdateRelaunch]), the app opens again so the viewer is back watching TV instead of on the launcher.
 *
 * Only on Android 8–9: from Android 10 the system blocks activity starts from the background, and this receiver
 * runs in the background (verified on an Android 16 Google TV emulator: "Background activity launch blocked").
 * There the update popup tells the viewer to open TellyBari again if it does not come back by itself.
 */
class UpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (!UpdateRelaunch.consume(context)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return
        val launch = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        runCatching { context.startActivity(launch) }
            .onSuccess { Log.i("TellyBari/Update", "updated; asked Android to reopen TellyBari") }
            .onFailure { Log.w("TellyBari/Update", "updated; could not reopen TellyBari (${it.javaClass.simpleName})") }
    }
}

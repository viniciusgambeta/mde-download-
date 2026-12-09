package com.medaumexemplo.downloader.clipboard

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings

/** Setup state of the copied-link monitor, read from system settings. */
object WatchSetup {

    fun component(context: Context) = ComponentName(context, ClipboardWatchService::class.java)

    /** The user switched our accessibility service on (it may still be starting). */
    fun isEnabled(context: Context): Boolean {
        val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val ours = component(context)
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == ours }
    }

    fun isBatteryUnrestricted(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    /**
     * HyperOS freezes background processes (SmartPower "background->idle") a few
     * minutes after they leave the screen, accessibility service included; a
     * frozen service gets the copy event but cannot finish reading the clipboard.
     * Apps exempt from battery optimization are not frozen. This asks for the
     * exemption with the system's one-tap dialog (callers fall back to App info).
     */
    @android.annotation.SuppressLint("BatteryLife")
    fun batteryExemption(context: Context): Intent =
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun accessibilitySettings() = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** App info, where sideloaded apps get "Allow restricted settings" (⋮ menu) and the battery option. */
    fun appInfo(context: Context) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

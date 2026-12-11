package com.rigbeat.panel

import android.app.Activity
import android.app.ActivityManager
import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings

/**
 * Turns the phone into a dedicated panel when the app is device owner (provisioned over adb with
 * `dpm set-device-owner`). Without device owner it falls back to a soft lock: full screen,
 * screen on, back ignored, and the app offered as the Home screen.
 */
object Kiosk {
    const val ACTION_RELEASE = "com.rigbeat.panel.action.RELEASE"
    const val ACTION_KIOSK = "com.rigbeat.panel.action.KIOSK"

    fun admin(context: Context) = ComponentName(context, KioskAdminReceiver::class.java)

    private fun policy(context: Context) = context.getSystemService(DevicePolicyManager::class.java)

    fun isDeviceOwner(context: Context): Boolean = policy(context).isDeviceOwnerApp(context.packageName)

    /** `device-owner`, `pinned` or `none`, as reported to the host. */
    fun mode(context: Context): String {
        val lockTask = context.getSystemService(ActivityManager::class.java).lockTaskModeState
        return when {
            lockTask == ActivityManager.LOCK_TASK_MODE_LOCKED && isDeviceOwner(context) -> "device-owner"
            lockTask != ActivityManager.LOCK_TASK_MODE_NONE -> "pinned"
            else -> "none"
        }
    }

    /** Applies device-owner policies and enters lock task mode. Does nothing without device owner. */
    fun enter(activity: Activity): Boolean {
        if (!isDeviceOwner(activity)) return false // the host pins the task over adb instead
        val dpm = policy(activity)
        val admin = admin(activity)
        runCatching {
            dpm.setLockTaskPackages(admin, arrayOf(activity.packageName))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                // No Home, Recents, notifications, status bar info, power menu or global actions.
                dpm.setLockTaskFeatures(admin, DevicePolicyManager.LOCK_TASK_FEATURE_NONE)
            }
            dpm.setKeyguardDisabled(admin, true)
            dpm.setStatusBarDisabled(admin, true)
            // Stay awake on any power source. adb keeps working, so the host can always reach the panel.
            dpm.setGlobalSetting(
                admin, Settings.Global.STAY_ON_WHILE_PLUGGED_IN,
                (BatteryManager.BATTERY_PLUGGED_AC or BatteryManager.BATTERY_PLUGGED_USB or
                    BatteryManager.BATTERY_PLUGGED_WIRELESS).toString(),
            )
            val home = IntentFilter(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                addCategory(Intent.CATEGORY_DEFAULT)
            }
            dpm.addPersistentPreferredActivity(admin, home, ComponentName(activity, PanelActivity::class.java))
        }
        return runCatching { activity.startLockTask(); true }.getOrDefault(false)
    }

    /** Leaves lock task mode, lifts every policy and gives up device owner. */
    fun release(context: Context, activity: Activity? = null) {
        runCatching { activity?.stopLockTask() }
        if (!isDeviceOwner(context)) return
        val dpm = policy(context)
        val admin = admin(context)
        runCatching {
            dpm.setStatusBarDisabled(admin, false)
            dpm.setKeyguardDisabled(admin, false)
            dpm.clearPackagePersistentPreferredActivities(admin, context.packageName)
            dpm.setLockTaskPackages(admin, emptyArray())
            dpm.setGlobalSetting(admin, Settings.Global.STAY_ON_WHILE_PLUGGED_IN, "0")
        }
        @Suppress("DEPRECATION")
        runCatching { dpm.clearDeviceOwnerApp(context.packageName) }
    }
}

/** Device admin component named in `dpm set-device-owner`. */
class KioskAdminReceiver : DeviceAdminReceiver()

/**
 * Lets the adb shell release or re-enter kiosk mode even when no host is connected.
 * Protected by android.permission.DUMP, which the shell holds and ordinary apps cannot get.
 */
class ControlReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Kiosk.ACTION_RELEASE -> {
                PanelActivity.active?.let { it.runOnUiThread { it.releaseKiosk() } } ?: Kiosk.release(context)
            }
            Kiosk.ACTION_KIOSK -> {
                PanelActivity.active?.let { it.runOnUiThread { it.enterKiosk() } }
                    ?: context.startActivity(
                        Intent(context, PanelActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
            }
        }
    }
}

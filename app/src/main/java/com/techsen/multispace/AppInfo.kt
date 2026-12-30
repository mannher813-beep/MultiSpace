package com.techsen.multispace

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class AppInfo(
    val label: String,
    val packageName: String,
    val icon: Bitmap
)

suspend fun loadLaunchableApps(context: Context, iconSizePx: Int = 96): List<AppInfo> =
    withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        }

        resolved
            .mapNotNull { resolve ->
                val activity = resolve.activityInfo ?: return@mapNotNull null
                if (activity.packageName == context.packageName) return@mapNotNull null
                try {
                    val label = resolve.loadLabel(pm)?.toString().orEmpty().ifBlank { activity.packageName }
                    val bitmap = resolve.loadIcon(pm).toBitmap(iconSizePx, iconSizePx)
                    AppInfo(
                        label = label,
                        packageName = activity.packageName,
                        icon = bitmap
                    )
                } catch (_: Exception) {
                    null
                }
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

fun launchApp(
    context: Context,
    packageName: String,
    displayLabel: String = packageName,
    adjacent: Boolean = MultiSpacePrefs.current(context).adjacentLaunch
): Boolean {
    val intent = context.packageManager.getLaunchIntentForPackage(packageName)
    if (intent == null) {
        showLaunchError(context, displayLabel)
        return false
    }
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (adjacent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
    }
    return try {
        context.startActivity(intent)
        MultiSpacePrefs.recordRecent(context, packageName)
        true
    } catch (_: ActivityNotFoundException) {
        showLaunchError(context, displayLabel)
        false
    } catch (_: SecurityException) {
        showLaunchError(context, displayLabel)
        false
    } catch (_: IllegalArgumentException) {
        showLaunchError(context, displayLabel)
        false
    }
}

private fun showLaunchError(context: Context, label: String) {
    Toast.makeText(
        context,
        context.getString(R.string.error_launch_app, label),
        Toast.LENGTH_SHORT
    ).show()
}

fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    val pm = context.getSystemService(PowerManager::class.java) ?: return true
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

fun openBatteryOptimizationSettings(context: Context) {
    val direct = Intent(
        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
        Uri.parse("package:${context.packageName}")
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(direct)
    } catch (_: Exception) {
        val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(fallback)
        } catch (_: Exception) {
            // No compatible settings screen on this device.
        }
    }
}

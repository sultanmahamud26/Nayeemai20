package com.nayeem.aiagent.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

/**
 * Lists launchable apps installed on the device as a label->packageName map.
 * This is passed to the AI as context so it can return correct package names
 * for OPEN_APP instead of guessing, and is also used to resolve a
 * human-given app label (e.g. "Chrome") to a package id at execution time.
 */
object InstalledAppsHelper {

    fun getLaunchableApps(context: Context): Map<String, String> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolveInfos = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        val map = LinkedHashMap<String, String>()
        for (info in resolveInfos) {
            val label = info.loadLabel(pm).toString()
            val pkg = info.activityInfo.packageName
            if (label.isNotBlank()) map[label] = pkg
        }
        return map
    }

    /** Best-effort resolve: exact package match, then label match (case-insensitive contains). */
    fun resolvePackage(context: Context, label: String?, packageHint: String?): String? {
        val apps = getLaunchableApps(context)
        if (!packageHint.isNullOrBlank() && apps.containsValue(packageHint)) return packageHint
        if (!packageHint.isNullOrBlank()) {
            // even if not in launchable list, it might still be a valid installed package
            try {
                context.packageManager.getPackageInfo(packageHint, 0)
                return packageHint
            } catch (e: Exception) { /* fall through */ }
        }
        if (!label.isNullOrBlank()) {
            apps.entries.firstOrNull { it.key.equals(label, ignoreCase = true) }?.let { return it.value }
            apps.entries.firstOrNull { it.key.contains(label, ignoreCase = true) }?.let { return it.value }
        }
        return null
    }
}

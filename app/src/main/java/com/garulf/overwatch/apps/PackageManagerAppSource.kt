package com.garulf.overwatch.apps

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo

class PackageManagerAppSource(private val context: Context) : AppSource {
    private val packageManager: PackageManager get() = context.packageManager

    override fun query(): List<LaunchableApp> = mergeLaunchables(
        leanback = queryCategory(Intent.CATEGORY_LEANBACK_LAUNCHER, isLeanback = true),
        launcher = queryCategory(Intent.CATEGORY_LAUNCHER, isLeanback = false),
        selfPackage = context.packageName,
    )

    private fun queryCategory(category: String, isLeanback: Boolean): List<LaunchableApp> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(category)
        return packageManager.queryIntentActivities(intent, 0).map { it.toApp(isLeanback) }
    }

    private fun ResolveInfo.toApp(isLeanback: Boolean) = LaunchableApp(
        packageName = activityInfo.packageName,
        activityName = activityInfo.name,
        label = loadLabel(packageManager).toString(),
        isLeanback = isLeanback,
        lastUpdateTime = lastUpdateTime(activityInfo.packageName),
    )

    private fun lastUpdateTime(packageName: String): Long =
        try {
            packageManager.getPackageInfo(packageName, 0).lastUpdateTime
        } catch (_: PackageManager.NameNotFoundException) {
            0L
        }
}

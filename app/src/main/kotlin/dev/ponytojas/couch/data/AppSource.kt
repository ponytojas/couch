package dev.ponytojas.couch.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

class AppEntry(
    val pkg: String,
    val label: String,
    val component: ComponentName,
    val hasBanner: Boolean,
) {
    fun launchIntent(): Intent =
        Intent(Intent.ACTION_MAIN)
            .setComponent(component)
            .addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
}

object AppSource {
    /**
     * MAIN + LEANBACK_LAUNCHER activities, one per package; plain LAUNCHER activities only when the
     * device has no leanback app at all. Couch itself is left out. Sorted by label.
     */
    fun load(context: Context): List<AppEntry> {
        val pm = context.packageManager
        var found = query(pm, Intent.CATEGORY_LEANBACK_LAUNCHER)
        if (found.isEmpty()) found = query(pm, Intent.CATEGORY_LAUNCHER)
        return found
            .filter { it.activityInfo.packageName != context.packageName }
            .distinctBy { it.activityInfo.packageName }
            .map { ri ->
                val ai = ri.activityInfo
                AppEntry(
                    pkg = ai.packageName,
                    label = ri.loadLabel(pm).toString(),
                    component = ComponentName(ai.packageName, ai.name),
                    hasBanner = ai.banner != 0 || ai.applicationInfo.banner != 0,
                )
            }
            .sortedBy { it.label.lowercase() }
    }

    private fun query(pm: PackageManager, category: String) =
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(category), 0)
}

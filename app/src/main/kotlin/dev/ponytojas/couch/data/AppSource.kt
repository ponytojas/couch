package dev.ponytojas.couch.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import dev.ponytojas.couch.img.ImageSrc

class AppEntry(
    val pkg: String,
    val label: String,
    val component: ComponentName,
    val hasBanner: Boolean,
    /** The installed APK's path: it changes with every update of the app. */
    val apk: String,
) {
    /** Everything that identifies this entry as shown; differs after an update. */
    val stamp: String
        get() = "$pkg|${component.className}|$label|$hasBanner|$apk"

    /** The banner image, keyed by the APK so an update draws it anew. */
    val banner: ImageSrc.App
        get() = ImageSrc.App(component, apk.hashCode().toString(HEX))

    fun launchIntent(): Intent =
        Intent(Intent.ACTION_MAIN)
            .setComponent(component)
            .addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
}

private const val HEX = 16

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
                    apk = ai.applicationInfo.sourceDir.orEmpty(),
                )
            }
            .sortedBy { it.label.lowercase() }
    }

    /** The list as saved text (one app per line), for the next start's first frame. */
    fun encode(apps: List<AppEntry>): String =
        apps.joinToString("\n") { a ->
            listOf(a.pkg, a.component.className, clean(a.label), a.hasBanner.toString(), a.apk)
                .joinToString(SEP)
        }

    /** [encode]'s text back, or null when it is unreadable (a scan then runs). */
    fun decode(text: String): List<AppEntry>? {
        if (text.isEmpty()) return null
        return text.split('\n').map { line ->
            val f = line.split(SEP)
            if (f.size != FIELDS) return null
            AppEntry(f[0], f[2], ComponentName(f[0], f[1]), f[3].toBoolean(), f[4])
        }
    }

    private fun clean(s: String) = s.replace('\n', ' ').replace(SEP, " ")

    private const val SEP = "\u001f"
    private const val FIELDS = 5

    private fun query(pm: PackageManager, category: String) =
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(category), 0)
}

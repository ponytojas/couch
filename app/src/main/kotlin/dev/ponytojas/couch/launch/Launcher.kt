package dev.ponytojas.couch.launch

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import dev.ponytojas.couch.core.InputLaunch
import dev.ponytojas.couch.core.LaunchPolicy
import dev.ponytojas.couch.core.LinkClassifier
import dev.ponytojas.couch.core.LinkKind
import dev.ponytojas.couch.core.TvInput
import dev.ponytojas.couch.core.WatchNextItem
import dev.ponytojas.couch.data.AppEntry

/** Starts apps and content. Every call is guarded: a bad link never crashes the launcher. */
class Launcher(private val context: Context) {
    fun openApp(app: AppEntry): Boolean = guarded {
        killBackground(app.pkg)
        context.startActivity(app.launchIntent().addFlags(LaunchPolicy.APP_FLAGS))
        true
    }

    /**
     * Opens a Continue Watching item; falls back to launching the app when the link is unusable.
     */
    fun openContent(item: WatchNextItem, installedApps: Map<String, AppEntry>): Boolean {
        val target = LaunchPolicy.targetPackage(item.pkg, installedApps.keys)
        val started = guarded {
            val intent = buildIntent(item, target) ?: return@guarded false
            val resolved =
                context.packageManager.resolveActivity(intent, 0)?.activityInfo?.packageName
            if (!LaunchPolicy.mayLaunch(resolved, target)) return@guarded false
            intent.selector = null
            intent.flags = LaunchPolicy.CONTENT_FLAGS
            // Measured in Phase 0: a running target ignores the link, so kill it first.
            killBackground(target)
            context.startActivity(intent)
            true
        }
        if (started) return true
        return installedApps[target]?.let { openApp(it) } ?: false
    }

    private fun killBackground(pkg: String) {
        try {
            (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager)
                .killBackgroundProcesses(pkg)
        } catch (_: Throwable) {}
    }

    private fun buildIntent(item: WatchNextItem, target: String): Intent? {
        val link = item.link?.trim()
        return when (LinkClassifier.classify(link)) {
            LinkKind.INTENT_SCHEME -> {
                val parsed = Intent.parseUri(link, Intent.URI_INTENT_SCHEME)
                parsed.selector = null
                parsed.flags = LaunchPolicy.stripGrantFlags(parsed.flags)
                if (target != item.pkg) {
                    parsed.component = null
                    parsed.`package` = target
                }
                parsed
            }
            LinkKind.HTTP -> Intent(Intent.ACTION_VIEW, Uri.parse(link)).setPackage(target)
            LinkKind.OTHER,
            LinkKind.EMPTY -> null
        }
    }

    /** The TV's own settings (the first entry of the pill panel). */
    fun openTvSettings(): Boolean = guarded {
        context.startActivity(
            Intent(android.provider.Settings.ACTION_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        true
    }

    /**
     * Switches the TV to an input: ACTION_VIEW on its passthrough URI (ports) or channel URI
     * (tuner, [channelId] from the system's channel list). Resolved first; a tuner without a
     * channel falls back to opening the Live TV app itself. False when nothing handles it.
     */
    fun openInput(input: TvInput, channelId: Long?): Boolean = guarded {
        val uri = InputLaunch.uriFor(input.kind, input.id, channelId)
        val intent =
            if (uri != null) {
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri.toUri(), InputLaunch.CHANNEL_TYPE)
                    .addFlags(InputLaunch.FLAGS)
            } else {
                context.packageManager
                    .getLeanbackLaunchIntentForPackage(InputLaunch.LIVE_TV_PACKAGE)
                    ?.addFlags(InputLaunch.FLAGS)
            }
        if (intent == null || context.packageManager.resolveActivity(intent, 0) == null) {
            return@guarded false
        }
        context.startActivity(intent)
        true
    }

    /** Clears our preferred-HOME choice and fires HOME so the system chooser can appear. */
    fun switchLauncher(): Boolean = guarded {
        context.packageManager.clearPackagePreferredActivities(context.packageName)
        context.startActivity(
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        true
    }

    private inline fun guarded(block: () -> Boolean): Boolean =
        try {
            block()
        } catch (_: Throwable) {
            false
        }
}

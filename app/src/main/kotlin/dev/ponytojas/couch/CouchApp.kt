package dev.ponytojas.couch

import android.app.Application
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import dev.ponytojas.couch.core.CrashTracker
import dev.ponytojas.couch.data.Prefs
import dev.ponytojas.couch.data.Secrets
import dev.ponytojas.couch.img.ImageLoader

class CouchApp : Application() {
    lateinit var prefs: Prefs
        private set

    /** True when the previous runs crashed early and this run must stay minimal. */
    var safeMode = false
        private set

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        safeMode = CrashTracker.safeMode(prefs.crashCount)
        ImageLoader.init(this)
        Secrets.init(this)
        val started = SystemClock.elapsedRealtime()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                prefs.crashCount =
                    CrashTracker.afterCrash(
                        prefs.crashCount,
                        SystemClock.elapsedRealtime() - started,
                    )
            } catch (_: Throwable) {}
            previous?.uncaughtException(t, e)
        }
        // A run that survives the window clears the counter.
        Handler(Looper.getMainLooper())
            .postDelayed({ if (!safeMode) prefs.crashCount = 0 }, CrashTracker.WINDOW_MS)
    }

    fun leaveSafeMode() {
        prefs.crashCount = 0
        safeMode = false
    }
}

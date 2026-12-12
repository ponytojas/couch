package dev.ponytojas.couch

import android.annotation.SuppressLint
import android.content.pm.ApplicationInfo
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import dev.ponytojas.couch.data.Secrets
import dev.ponytojas.couch.data.WatchNextSource
import dev.ponytojas.couch.img.ImageLoader
import dev.ponytojas.couch.launch.Launcher
import dev.ponytojas.couch.ui.HomeScreen
import dev.ponytojas.couch.ui.HomeState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

class HomeActivity : ComponentActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var state: HomeState
    private val debug by lazy { applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0 }

    private val permission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            state.onPermissionResult(it)
        }

    private val observer =
        object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = state.scheduleReload()
        }

    /** Apps installed, updated or removed while couch rests: the dock and grid follow at once. */
    private val packages =
        object : android.content.BroadcastReceiver() {
            override fun onReceive(
                context: android.content.Context,
                intent: android.content.Intent,
            ) {
                state.refreshApps()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as CouchApp
        state =
            HomeState(
                context = this,
                prefs = app.prefs,
                launcher = Launcher(this),
                tmdb = app.tmdb,
                scope = scope,
                safeMode = app.safeMode,
                requestPermission = { permission.launch(WatchNextSource.PERMISSION) },
                exitSafeMode = {
                    app.leaveSafeMode()
                    recreate()
                },
            )
        state.refreshAccess()
        // The app list loads in HomeState's constructor, so refreshApps() in onResume may find
        // nothing
        // new and never bind the shelf: bind it to the first app here.
        state.goHome()
        // BACK never finishes the launcher; HomeState handles it as a key first.
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() = Unit
            },
        )
        if (debug && intent.getBooleanExtra("crash", false)) error("forced crash (debug)")
        setContent {
            HomeScreen(state)
            // Providers start after the first frame, never before the grid has rendered.
            LaunchedEffect(Unit) {
                androidx.compose.runtime.withFrameNanos {}
                state.reloadWatchNext()
            }
            LaunchedEffect(Unit) {
                androidx.compose.runtime.withFrameNanos {}
                if (!app.safeMode) state.startInputs()
            }
            LaunchedEffect(Secrets.version) {
                androidx.compose.runtime.withFrameNanos {}
                state.reloadTmdb()
            }
        }
        try {
            registerReceiver(
                packages,
                android.content.IntentFilter().apply {
                    addAction(android.content.Intent.ACTION_PACKAGE_ADDED)
                    addAction(android.content.Intent.ACTION_PACKAGE_REMOVED)
                    addAction(android.content.Intent.ACTION_PACKAGE_REPLACED)
                    addDataScheme("package")
                },
            )
        } catch (_: Throwable) {}
        if (!app.safeMode) {
            try {
                contentResolver.registerContentObserver(
                    WatchNextSource.observeUri(),
                    true,
                    observer,
                )
            } catch (_: Throwable) {}
        }
    }

    override fun onResume() {
        super.onResume()
        state.refreshApps()
        state.refreshAccess()
        state.reloadIfStale()
        state.onResumedChanged(true)
    }

    override fun onPause() {
        state.onResumedChanged(false)
        super.onPause()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        // HOME while home: back to the first app.
        if (intent.hasCategory(android.content.Intent.CATEGORY_HOME)) state.goHome()
    }

    // androidx marks ComponentActivity.dispatchKeyEvent @RestrictTo; overriding Activity's is
    // legitimate.
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (debug) {
            Log.d(
                "couch.keys",
                "key=${event.keyCode} (${KeyEvent.keyCodeToString(event.keyCode)}) scan=${event.scanCode} " +
                    "action=${event.action} repeat=${event.repeatCount} device=${event.device?.name}",
            )
        }
        return state.onKey(event) || super.dispatchKeyEvent(event)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        ImageLoader.onTrimMemory(level)
    }

    override fun onDestroy() {
        contentResolver.unregisterContentObserver(observer)
        try {
            unregisterReceiver(packages)
        } catch (_: Throwable) {}
        state.stopInputs()
        scope.cancel()
        super.onDestroy()
    }
}

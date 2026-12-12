package dev.ponytojas.couch.ui

import android.content.Context
import android.content.pm.PackageManager
import android.view.KeyEvent
import androidx.annotation.StringRes
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.ponytojas.couch.R
import dev.ponytojas.couch.core.Dir
import dev.ponytojas.couch.core.DockOrder
import dev.ponytojas.couch.core.FocusNav
import dev.ponytojas.couch.core.FocusState
import dev.ponytojas.couch.core.LaunchPolicy
import dev.ponytojas.couch.core.WatchNextItem
import dev.ponytojas.couch.core.Zone
import dev.ponytojas.couch.data.AppEntry
import dev.ponytojas.couch.data.AppSource
import dev.ponytojas.couch.data.Prefs
import dev.ponytojas.couch.data.WatchNextSource
import dev.ponytojas.couch.gen.Tokens
import dev.ponytojas.couch.launch.Launcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Screen {
    HOME,
    SETTINGS,
}

enum class Access {
    GRANTED,
    NOT_GRANTED,
    DENIED,
}

enum class CardAction {
    REQUEST_PERMISSION,
    SWITCH_LAUNCHER,
    EXIT_SAFE_MODE,
}

sealed interface ShelfCard {
    data class Content(val item: WatchNextItem) : ShelfCard

    /**
     * Copy is given as string resources; [focusedText] replaces [text] while the card has focus.
     */
    data class Action(
        val action: CardAction,
        @StringRes val title: Int,
        @StringRes val text: Int,
        @StringRes val focusedText: Int = text,
    ) : ShelfCard
}

sealed interface Tile {
    data class App(val app: AppEntry) : Tile

    data object Settings : Tile
}

sealed interface SettingsRow {
    data class Unhide(val app: AppEntry) : SettingsRow

    data object SwitchLauncher : SettingsRow
}

/** Everything the home screen shows and how keys change it. Main-thread only. */
@Stable
class HomeState(
    private val context: Context,
    private val prefs: Prefs,
    private val launcher: Launcher,
    private val scope: CoroutineScope,
    val safeMode: Boolean,
    private val requestPermission: () -> Unit,
    private val exitSafeMode: () -> Unit,
) {
    private val nav = FocusNav(Tokens.Layout.columns)

    var allApps by mutableStateOf(AppSource.load(context))
        private set

    private var order by mutableStateOf(prefs.mergedOrder(allApps.map { it.pkg }))
    var hidden by mutableStateOf(prefs.hidden)
        private set

    var focus by mutableStateOf(FocusState())
        private set

    var editing by mutableStateOf(false)
        private set

    var screen by mutableStateOf(Screen.HOME)
        private set

    var settingsIndex by mutableStateOf(0)
        private set

    var watchNext by mutableStateOf<Map<String, List<WatchNextItem>>>(emptyMap())
        private set

    var access by mutableStateOf(Access.NOT_GRANTED)
        private set

    /** App whose content the shelf shows; follows focus after a short pause. */
    var shelfPkg by mutableStateOf<String?>(null)
        private set

    private var editBackup: List<String>? = null
    private var okLong = false
    private var lastLoad = mutableLongStateOf(0L)
    private var reloadJob: Job? = null
    private var shelfJob: Job? = null

    private val installed: Set<String>
        get() = allApps.mapTo(HashSet()) { it.pkg }

    val visibleApps: List<AppEntry> by derivedStateOf {
        val byPkg = allApps.associateBy { it.pkg }
        val inst = byPkg.keys
        order
            .mapNotNull { byPkg[it] }
            .filter { it.pkg !in hidden && !LaunchPolicy.hiddenByPolicy(it.pkg, inst) }
    }

    val tiles: List<Tile> by derivedStateOf { visibleApps.map { Tile.App(it) } + Tile.Settings }

    val hiddenApps: List<AppEntry> by derivedStateOf {
        val inst = allApps.mapTo(HashSet()) { it.pkg }
        allApps.filter { it.pkg in hidden && !LaunchPolicy.hiddenByPolicy(it.pkg, inst) }
    }

    val settingsRows: List<SettingsRow> by derivedStateOf {
        hiddenApps.map { SettingsRow.Unhide(it) } + SettingsRow.SwitchLauncher
    }

    val focusedTile: Tile?
        get() = tiles.getOrNull(focus.index)

    /** Cards of the Top Shelf for the focused app (honest: nothing is invented). */
    val shelfCards: List<ShelfCard>
        get() = cardsFor(focusedTile)

    /** Tile whose content the shelf currently shows. */
    val shelfTile: Tile?
        get() =
            if (shelfPkg == SETTINGS_KEY) Tile.Settings
            else tiles.firstOrNull { it is Tile.App && it.app.pkg == shelfPkg }

    /**
     * Item whose art fills the screen and whose title heads it: the focused card while the focus is
     * in the cards row, else the first Continue Watching item of the shelf app.
     */
    val heroItem: WatchNextItem?
        get() {
            val cards = cardsFor(shelfTile).filterIsInstance<ShelfCard.Content>()
            val at = if (focus.zone == Zone.SHELF) focus.shelfIndex else 0
            return (cards.getOrNull(at) ?: cards.firstOrNull())?.item
        }

    fun cardsFor(tile: Tile?): List<ShelfCard> {
        if (safeMode) {
            return listOf(
                ShelfCard.Action(
                    CardAction.SWITCH_LAUNCHER,
                    R.string.card_switch_title,
                    R.string.card_switch_text,
                ),
                ShelfCard.Action(
                    CardAction.EXIT_SAFE_MODE,
                    R.string.card_normal_title,
                    R.string.card_normal_text,
                ),
            )
        }
        val app = (tile as? Tile.App)?.app ?: return emptyList()
        if (access != Access.GRANTED) {
            val denied = access == Access.DENIED
            return listOf(
                ShelfCard.Action(
                    CardAction.REQUEST_PERMISSION,
                    if (denied) R.string.card_denied_title else R.string.card_perm_title,
                    if (denied) R.string.card_denied_text else R.string.card_perm_hint_grid,
                    if (denied) R.string.card_denied_text else R.string.card_perm_hint_focus,
                )
            )
        }
        val target = LaunchPolicy.targetPackage(app.pkg, installed)
        val items =
            watchNext[app.pkg].orEmpty() +
                if (target != app.pkg) watchNext[target].orEmpty() else emptyList()
        return items.map { ShelfCard.Content(it) }
    }

    // ---- data -------------------------------------------------------------------------------

    fun refreshAccess() {
        access =
            when {
                context.checkSelfPermission(WatchNextSource.PERMISSION) ==
                    PackageManager.PERMISSION_GRANTED -> Access.GRANTED
                prefs.permissionAsked -> Access.DENIED
                else -> Access.NOT_GRANTED
            }
    }

    fun onPermissionResult(granted: Boolean) {
        prefs.permissionAsked = true
        refreshAccess()
        if (granted) scope.launch { reloadWatchNext() }
    }

    fun refreshApps() {
        val fresh = AppSource.load(context)
        if (fresh.map { it.pkg } == allApps.map { it.pkg }) return
        allApps = fresh
        order = prefs.mergedOrder(fresh.map { it.pkg })
        clampFocus()
    }

    suspend fun reloadWatchNext() {
        if (safeMode) return
        refreshAccess()
        if (access != Access.GRANTED) {
            watchNext = emptyMap()
            return
        }
        val loaded =
            try {
                withContext(Dispatchers.IO) { WatchNextSource.load(context) }
            } catch (_: Throwable) {
                emptyMap()
            }
        watchNext = loaded
        lastLoad.longValue = System.currentTimeMillis()
        clampFocus()
    }

    fun scheduleReload() {
        reloadJob?.cancel()
        reloadJob = scope.launch {
            delay(DEBOUNCE_MS)
            reloadWatchNext()
        }
    }

    fun reloadIfStale() {
        if (System.currentTimeMillis() - lastLoad.longValue > STALE_MS)
            scope.launch { reloadWatchNext() }
    }

    // ---- focus ------------------------------------------------------------------------------

    private fun clampFocus() {
        focus = nav.clamp(focus, tiles.size, shelfCards.size)
        syncShelf(immediate = true)
    }

    /**
     * The shelf follows the focused app (rows 0 and 1 show it; deeper rows scroll it away), after a
     * pause so fast scrolls stay cheap.
     */
    private fun syncShelf(immediate: Boolean = false) {
        val key = (focusedTile as? Tile.App)?.app?.pkg ?: SETTINGS_KEY
        if (nav.row(focus.index) != 0 || key == shelfPkg) return
        shelfJob?.cancel()
        if (immediate || shelfPkg == null) {
            shelfPkg = key
            return
        }
        shelfJob = scope.launch {
            delay(Tokens.Motion.fast.toLong())
            shelfPkg = key
        }
    }

    fun goHome() {
        screen = Screen.HOME
        if (editing) cancelEdit()
        focus = FocusState()
        syncShelf(immediate = true)
    }

    private fun isDefaultFocus() = focus == FocusState() && screen == Screen.HOME && !editing

    // ---- keys -------------------------------------------------------------------------------

    /** Returns true when the key was consumed. */
    fun onKey(e: KeyEvent): Boolean {
        val down = e.action == KeyEvent.ACTION_DOWN
        val first = down && e.repeatCount == 0
        return when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> dir(Dir.UP, down)
            KeyEvent.KEYCODE_DPAD_DOWN -> dir(Dir.DOWN, down)
            KeyEvent.KEYCODE_DPAD_LEFT -> dir(Dir.LEFT, down)
            KeyEvent.KEYCODE_DPAD_RIGHT -> dir(Dir.RIGHT, down)
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                if (first) okLong = false
                if (down && e.repeatCount == 1 && !okLong) {
                    okLong = true
                    longOk()
                }
                if (!down && !okLong) activate()
                true
            }
            KeyEvent.KEYCODE_MENU -> {
                if (first) menu()
                true
            }
            KeyEvent.KEYCODE_BACK -> {
                if (first) back()
                true
            }
            else -> false
        }
    }

    private fun dir(d: Dir, down: Boolean): Boolean {
        if (!down) return true
        when {
            screen == Screen.SETTINGS -> moveSettings(d)
            editing -> moveInEdit(d)
            else -> {
                val before = focus
                focus = nav.move(focus, d, tiles.size, shelfCards.size)
                if (focus.index != before.index) syncShelf()
            }
        }
        return true
    }

    private fun moveSettings(d: Dir) {
        val last = settingsRows.size - 1
        settingsIndex =
            when (d) {
                Dir.UP -> maxOf(settingsIndex - 1, 0)
                Dir.DOWN -> minOf(settingsIndex + 1, last)
                else -> settingsIndex
            }
    }

    private fun moveInEdit(d: Dir) {
        val delta =
            when (d) {
                Dir.LEFT -> -1
                Dir.RIGHT -> 1
                Dir.UP -> -Tokens.Layout.columns
                Dir.DOWN -> Tokens.Layout.columns
            }
        val keys = visibleApps.map { it.pkg }
        val (moved, newIndex) = DockOrder.moveBy(keys, focus.index, delta)
        if (newIndex == focus.index) return
        order = DockOrder.withHidden(moved, order, hidden)
        focus = focus.copy(index = newIndex, desiredCol = nav.col(newIndex))
    }

    private fun activate() {
        when {
            screen == Screen.SETTINGS -> activateSettings()
            editing -> confirmEdit()
            focus.zone == Zone.SHELF -> activateCard()
            else ->
                when (val t = focusedTile) {
                    is Tile.App -> launcher.openApp(t.app)
                    Tile.Settings -> {
                        screen = Screen.SETTINGS
                        settingsIndex = 0
                    }
                    null -> Unit
                }
        }
    }

    private fun activateCard() {
        when (val card = shelfCards.getOrNull(focus.shelfIndex)) {
            is ShelfCard.Content -> launcher.openContent(card.item, allApps.associateBy { it.pkg })
            is ShelfCard.Action ->
                when (card.action) {
                    CardAction.REQUEST_PERMISSION -> requestPermission()
                    CardAction.SWITCH_LAUNCHER -> launcher.switchLauncher()
                    CardAction.EXIT_SAFE_MODE -> exitSafeMode()
                }
            null -> Unit
        }
    }

    private fun activateSettings() {
        when (val row = settingsRows.getOrNull(settingsIndex)) {
            is SettingsRow.Unhide -> {
                hidden = hidden - row.app.pkg
                prefs.hidden = hidden
                settingsIndex = settingsIndex.coerceIn(0, settingsRows.size - 1)
            }
            SettingsRow.SwitchLauncher -> launcher.switchLauncher()
            null -> Unit
        }
    }

    private fun longOk() {
        if (
            screen == Screen.HOME && !editing && focus.zone == Zone.GRID && focusedTile is Tile.App
        ) {
            enterEdit()
        }
    }

    private fun menu() {
        when {
            screen != Screen.HOME -> Unit
            editing -> hideFocused()
            focus.zone == Zone.GRID && focusedTile is Tile.App -> enterEdit()
        }
    }

    private fun enterEdit() {
        editBackup = order
        editing = true
    }

    private fun confirmEdit() {
        prefs.order = order
        editBackup = null
        editing = false
    }

    private fun cancelEdit() {
        editBackup?.let { order = it }
        editBackup = null
        editing = false
        clampFocus()
    }

    private fun hideFocused() {
        val app = (focusedTile as? Tile.App)?.app ?: return
        hidden = hidden + app.pkg
        prefs.hidden = hidden
        prefs.order = order
        editBackup = null
        editing = false
        clampFocus()
    }

    private fun back() {
        when {
            screen == Screen.SETTINGS -> screen = Screen.HOME
            editing -> cancelEdit()
            focus.zone == Zone.SHELF -> focus = focus.copy(zone = Zone.GRID)
            !isDefaultFocus() -> goHome()
        }
    }

    private companion object {
        const val DEBOUNCE_MS = 2_000L
        const val STALE_MS = 60_000L
        const val SETTINGS_KEY = "couch:settings"
    }
}

package dev.ponytojas.couch.ui

import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import androidx.annotation.StringRes
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.ponytojas.couch.R
import dev.ponytojas.couch.core.ArtPolicy
import dev.ponytojas.couch.core.ConsoleCard
import dev.ponytojas.couch.core.ConsoleWatch
import dev.ponytojas.couch.core.ContinueWatching
import dev.ponytojas.couch.core.DailyMix
import dev.ponytojas.couch.core.Dir
import dev.ponytojas.couch.core.DockOrder
import dev.ponytojas.couch.core.Episodes
import dev.ponytojas.couch.core.FocusNav
import dev.ponytojas.couch.core.FocusState
import dev.ponytojas.couch.core.HeroRotation
import dev.ponytojas.couch.core.IdleGate
import dev.ponytojas.couch.core.IdleMode
import dev.ponytojas.couch.core.InputKind
import dev.ponytojas.couch.core.InputList
import dev.ponytojas.couch.core.InputOverride
import dev.ponytojas.couch.core.InputOverrides
import dev.ponytojas.couch.core.LaunchPolicy
import dev.ponytojas.couch.core.OkAction
import dev.ponytojas.couch.core.OkPress
import dev.ponytojas.couch.core.OkRoute
import dev.ponytojas.couch.core.RefreshPolicy
import dev.ponytojas.couch.core.RotationMemory
import dev.ponytojas.couch.core.RotationTimer
import dev.ponytojas.couch.core.SheetNav
import dev.ponytojas.couch.core.SystemInput
import dev.ponytojas.couch.core.TvInput
import dev.ponytojas.couch.core.WatchNextItem
import dev.ponytojas.couch.core.Zone
import dev.ponytojas.couch.data.AppEntry
import dev.ponytojas.couch.data.AppSource
import dev.ponytojas.couch.data.Mark
import dev.ponytojas.couch.data.MarkBook
import dev.ponytojas.couch.data.MarkKind
import dev.ponytojas.couch.data.Marks
import dev.ponytojas.couch.data.Prefs
import dev.ponytojas.couch.data.Secrets
import dev.ponytojas.couch.data.TitleId
import dev.ponytojas.couch.data.TitleLinkSource
import dev.ponytojas.couch.data.TvInputSource
import dev.ponytojas.couch.data.WatchNextSource
import dev.ponytojas.couch.gen.Tokens
import dev.ponytojas.couch.img.ImageLoader
import dev.ponytojas.couch.img.ImageSrc
import dev.ponytojas.couch.launch.Launcher
import dev.ponytojas.couch.tmdb.Enrichment
import dev.ponytojas.couch.tmdb.KeyState
import dev.ponytojas.couch.tmdb.MediaType
import dev.ponytojas.couch.tmdb.ProviderMap
import dev.ponytojas.couch.tmdb.TitleDetails
import dev.ponytojas.couch.tmdb.TitleLink
import dev.ponytojas.couch.tmdb.TitleLinks
import dev.ponytojas.couch.tmdb.Tmdb
import dev.ponytojas.couch.tmdb.TmdbService
import dev.ponytojas.couch.tmdb.queryFor
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class Screen {
    HOME,
    SETTINGS,

    /** "Mi lista" and the search. */
    BROWSE,
}

enum class Access {
    GRANTED,
    NOT_GRANTED,
    DENIED,
}

enum class CardAction {
    REQUEST_PERMISSION,
    EXIT_SAFE_MODE,
}

/**
 * A title that plays in an app installed on this TV; [note]: why it is here, when there is a why.
 */
data class Recommendation(val e: Enrichment, val app: AppEntry, val note: String? = null)

sealed interface ShelfCard {
    /** The same card before and after the row changed. */
    val id: String

    data class Content(val item: WatchNextItem) : ShelfCard {
        override val id
            get() = "wn${item.id}"
    }

    data class Recommended(val rec: Recommendation) : ShelfCard {
        override val id
            get() = "rec${rec.e.type}${rec.e.id}"
    }

    /** A console or other HDMI device that just turned on: OK switches the TV to its input. */
    data class Console(val input: TvInput, val since: Long) : ShelfCard {
        override val id
            get() = "console${input.id}"
    }

    /**
     * A card that asks for something, drawn like a Continue Watching card over the app's banner:
     * one line, [title] at rest and [focusedText] (what pressing it does) while it has focus.
     */
    data class Action(
        val action: CardAction,
        @StringRes val title: Int,
        @StringRes val focusedText: Int,
    ) : ShelfCard {
        override val id
            get() = action.name
    }
}

sealed interface Tile {
    data class App(val app: AppEntry) : Tile
}

sealed interface SettingsRow {
    data class Unhide(val app: AppEntry) : SettingsRow

    /** A streaming app: OK turns its recommendations on or off. */
    data class Recommend(val app: AppEntry, val on: Boolean) : SettingsRow

    /** Forgets every "seen" and "not interested". */
    data class Restore(val count: Int) : SettingsRow

    data object TmdbKey : SettingsRow

    /** Seconds between rest-hero rotations; OK cycles 30 / 45 / 60 / off. */
    data object Rotation : SettingsRow

    /** Minutes without a key before idle mode; OK cycles 1 / 2 / 5 / off. */
    data object Idle : SettingsRow

    /** One TV input: OK renames it, MENU hides or shows it in the pill panel. */
    data class Input(val input: TvInput) : SettingsRow
}

private data class LinkKey(val pkg: String, val type: MediaType, val id: Int)

/** One item of a dock app's rest-hero rotation. */
private sealed interface RotItem {
    data class Content(val item: WatchNextItem) : RotItem

    data class Rec(val rec: Recommendation) : RotItem
}

/** Where the rotation is: the dock app it belongs to and the item shown. */
private data class RotPos(val scope: String?, val index: Int)

/** An entry of the panel under the pill: the two settings, then the TV inputs. */
sealed interface PanelEntry {
    data object TvSettings : PanelEntry

    data object CouchSettings : PanelEntry

    data object Library : PanelEntry

    data class Input(val input: TvInput) : PanelEntry
}

sealed interface BrowseRow {
    data object Search : BrowseRow

    /** [app]: the user's app that plays it, or null. */
    data class Title(val e: Enrichment, val app: AppEntry?) : BrowseRow
}

/** A search under way ([results] null) or answered. */
data class SearchState(
    val query: String,
    val results: List<Enrichment>? = null,
    val failed: Boolean = false,
)

enum class SheetAction {
    OPEN,
    SAVE,
    SEEN,
    DISMISS,
    CLOSE,
}

/** What the long-pressed card is: what the detail sheet knows before (or without) TMDB. */
class DetailTarget(
    val title: String,
    val art: ImageSrc?,
    val logo: ImageSrc.Uri?,
    /** The app that plays it ("Abrir en <app>"), when known. */
    val app: AppEntry?,
    val e: Enrichment?,
    /** "T5 E2 · 56 %" for something being watched. */
    val progressLine: String?,
)

sealed interface DetailLoad {
    data object Loading : DetailLoad

    data class Ready(val details: TitleDetails) : DetailLoad

    /** No details: no key, no match or no network (the sheet says which and shows what it has). */
    data object Unavailable : DetailLoad
}

/**
 * The open detail sheet. [card] is what "open" opens, even when the row changed under the sheet;
 * null for a title none of the user's apps plays.
 */
data class DetailState(
    val target: DetailTarget,
    val load: DetailLoad,
    val card: ShelfCard?,
    val button: SheetAction,
)

/** The result of a TMDB lookup for one item; a failed lookup is retried after [RETRY_MS]. */
class Looked(val e: Enrichment?, val at: Long) {
    companion object {
        const val RETRY_MS = 60_000L
    }
}

/**
 * What heads the screen. [waiting]: a TMDB lookup is under way, the art and the heading stay as
 * they are until it answers. [textFree]: the art is a TMDB backdrop (no title in it), so the logo
 * or the name is drawn over it.
 */
data class HeroSpec(
    val title: String? = null,
    val meta: String? = null,
    val line: String? = null,
    val progress: Float? = null,
    val art: ImageSrc.Uri? = null,
    val logo: ImageSrc.Uri? = null,
    val banner: ImageSrc.App? = null,
    val textFree: Boolean = false,
    val waiting: Boolean = false,
    /** No art of its own: the picture on screen stays and only the heading changes. */
    val keepArt: Boolean = false,
)

/** Everything the home screen shows and how keys change it. Main-thread only. */
@Stable
class HomeState(
    private val context: Context,
    private val prefs: Prefs,
    private val launcher: Launcher,
    private val tmdb: TmdbService,
    private val scope: CoroutineScope,
    val safeMode: Boolean,
    private val requestPermission: () -> Unit,
    private val exitSafeMode: () -> Unit,
) {
    private val nav = FocusNav(Tokens.Layout.columns)

    /**
     * The apps as last seen (saved list, so the first frame does not wait for the package scan; the
     * scan in onResume corrects it). Only the very first run scans here.
     */
    var allApps by mutableStateOf(prefs.apps ?: AppSource.load(context).also { prefs.apps = it })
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

    var panelOpen by mutableStateOf(false)
        private set

    var panelIndex by mutableStateOf(0)
        private set

    private val inputSource = TvInputSource(context)
    private var systemInputs by mutableStateOf<List<SystemInput>>(emptyList())
    private var inputOverrides by mutableStateOf(prefs.inputOverrides)
    private var inputWatch: (() -> Unit)? = null
    private var inputsJob: Job? = null

    /** Every input the system lists with the user's names and hidden flags (couch settings). */
    val allInputs: List<TvInput> by derivedStateOf {
        InputList.merge(systemInputs, inputOverrides)
    }

    /** The panel's entries: TV settings, couch settings, then the inputs not hidden. */
    val panelEntries: List<PanelEntry> by derivedStateOf {
        listOf(PanelEntry.TvSettings, PanelEntry.CouchSettings, PanelEntry.Library) +
            InputList.visible(allInputs).map { PanelEntry.Input(it) }
    }

    private val consoleWatch = ConsoleWatch()
    private var consoles by mutableStateOf<List<ConsoleCard>>(emptyList())

    private val consoleCards: List<ShelfCard.Console> by derivedStateOf {
        consoles.mapNotNull { c ->
            allInputs.firstOrNull { it.id == c.inputId }?.let { ShelfCard.Console(it, c.since) }
        }
    }

    /** When the oldest console card expires (elapsed realtime ms), or null. */
    val consoleDeadline: Long?
        get() = if (consoles.isEmpty()) null else consoles.minOf { it.since } + ConsoleWatch.TTL_MS

    /**
     * Applies a [change] of what the content row holds: focus stays on its card while it exists.
     */
    private fun keepingCard(change: () -> Unit) {
        val id = if (focus.zone == Zone.SHELF) shelfCards.getOrNull(focus.shelfIndex)?.id else null
        change()
        if (id != null) {
            val now = shelfCards.indexOfFirst { it.id == id }
            if (now >= 0 && now != focus.shelfIndex) focus = focus.copy(shelfIndex = now)
        }
        clampFocus()
    }

    private fun changeConsoles(change: () -> List<ConsoleCard>) = keepingCard {
        consoles = change()
    }

    fun expireConsoles() = changeConsoles { consoleWatch.expire(SystemClock.elapsedRealtime()) }

    /** True for a moment after an input could not be opened. */
    var inputError by mutableStateOf(false)
        private set

    /** null while a key is being checked. */
    var tmdbState by mutableStateOf<KeyState?>(KeyState.NONE)
        private set

    private var enrichments by mutableStateOf<Map<String, Looked>>(emptyMap())
    private var trending by mutableStateOf<List<Enrichment>>(emptyList())

    /** Per provider app: its most popular titles in Spain (movies and series), best first. */
    private var providerTops by mutableStateOf<Map<String, List<Enrichment>>>(emptyMap())

    /** Titles recommended for what is being watched, today's share. */
    private var forYou by mutableStateOf<List<Pair<Enrichment, String>>>(emptyList())
    private val forYouLock = Mutex()

    /** Links into the apps for the titles they publish themselves; read when a card is opened. */
    private var titleLinks = TitleLinks(emptyList())

    /** The same for titles that came from an app's own list, by app and TMDB id. */
    private var knownLinks = emptyMap<LinkKey, TitleLink>()

    /** What the user said about titles (saved, seen, not interested), and which apps stay quiet. */
    private var marks by mutableStateOf(prefs.marks)
    private var muted by mutableStateOf(prefs.mutedApps)

    /** Details of the saved titles, by id. */
    private var savedTitles by mutableStateOf<Map<TitleId, Enrichment>>(emptyMap())

    var search by mutableStateOf<SearchState?>(null)
        private set

    private var searchJob: Job? = null
    var browseIndex by mutableStateOf(0)
        private set

    /** Last key (elapsed realtime): pictures are only prepared while the remote rests. */
    private var lastKeyAt = 0L

    /** TMDB provider id to the packages that play it (runtime list over the fallback ids). */
    private var providerTable by mutableStateOf(ProviderMap.FALLBACK)

    /** Items whose enrichment did not arrive within the wait: their own art shows meanwhile. */
    private var waitOver by mutableStateOf<Set<String>>(emptySet())
    private val asked = HashSet<String>()

    /** App whose content the rest hero shows; follows the dock focus after a short pause. */
    var shelfPkg by mutableStateOf<String?>(null)
        private set

    /** Seconds between rest-hero rotations, 0 = off (persisted). */
    var rotationSeconds by mutableStateOf(prefs.rotationSeconds)
        private set

    /** False while another app is on top or the screensaver runs: the rotation pauses. */
    var resumed by mutableStateOf(false)
        private set

    private var rotPos by mutableStateOf(RotPos(null, 0))
    private val rotMemory = RotationMemory()
    private val timer = RotationTimer()

    private var leftFirstApp by mutableStateOf(false)
    private var editBackup: List<String>? = null
    var detail by mutableStateOf<DetailState?>(null)
        private set

    private var detailJob: Job? = null
    private val ok = OkPress()
    private val idleGate = IdleGate()

    /** Minutes without a key before idle mode, 0 = off (persisted). */
    var idleMinutes by mutableStateOf(prefs.idleMinutes)
        private set

    /** True while idle mode shows only the hero art; any key wakes it (and is consumed). */
    var idle by mutableStateOf(false)
        private set

    private var lastLoad = mutableLongStateOf(0L)

    /** Watch Next changed while another app was on top: reloaded on the next resume. */
    private var watchNextDirty = false

    /** When TMDB's lists are loaded again; [refreshJob] waits for it while couch is on top. */
    private val refresh = RefreshPolicy()
    private var refreshJob: Job? = null
    private var tmdbLoading = false
    private var tmdbAgain = false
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

    /** The apps titles are recommended from. */
    private val recApps: Map<String, AppEntry> by derivedStateOf {
        visibleApps.filter { it.pkg !in muted }.associateBy { it.pkg }
    }

    private fun Enrichment.ref() = TitleId(type, id)

    private fun wanted(e: Enrichment) = !MarkBook.rejected(marks, e.ref())

    /** The user's app that plays [e], or null. */
    private fun appFor(e: Enrichment): AppEntry? =
        ProviderMap.resolve(e.providers, recApps.keys, providerTable)?.let { recApps[it] }

    val tiles: List<Tile> by derivedStateOf { visibleApps.map { Tile.App(it) } }

    val hiddenApps: List<AppEntry> by derivedStateOf {
        val inst = allApps.mapTo(HashSet()) { it.pkg }
        allApps.filter { it.pkg in hidden && !LaunchPolicy.hiddenByPolicy(it.pkg, inst) }
    }

    val settingsRows: List<SettingsRow> by derivedStateOf {
        hiddenApps.map { SettingsRow.Unhide(it) } +
            visibleApps
                .filter { ProviderMap.isProviderApp(it.pkg) }
                .map { SettingsRow.Recommend(it, it.pkg !in muted) } +
            listOfNotNull(
                marks.values
                    .count { it.kind != MarkKind.SAVED }
                    .takeIf { it > 0 }
                    ?.let { SettingsRow.Restore(it) }
            ) +
            SettingsRow.TmdbKey +
            SettingsRow.Rotation +
            SettingsRow.Idle +
            allInputs.map { SettingsRow.Input(it) }
    }

    val focusedTile: Tile?
        get() = tiles.getOrNull(focus.index)

    /** The dock app the rest hero follows (the first row only; deeper rows keep it). */
    val dockApp: AppEntry?
        get() = (tiles.firstOrNull { it is Tile.App && it.app.pkg == shelfPkg } as? Tile.App)?.app

    /** Everything started in the visible apps, finished or not, most recent first. */
    private val watched: List<WatchNextItem> by derivedStateOf {
        val inst = installed
        val shown = visibleApps.mapTo(HashSet()) { it.pkg }
        ContinueWatching.merge(watchNext, { LaunchPolicy.targetPackage(it, inst) in shown })
    }

    /** Continue Watching across all visible apps: what is not finished, most recent first. */
    private val continueWatching: List<WatchNextItem> by derivedStateOf {
        watched
            .filterNot { Episodes.finished(it, latestAired(it)) || rejected(it) }
            .take(ContinueWatching.SHOWN)
    }

    private fun rejected(item: WatchNextItem): Boolean {
        val e = looked(item)?.e ?: return false
        return MarkBook.hidesWatching(marks, e.ref(), item.engagedAt)
    }

    private fun latestAired(item: WatchNextItem) =
        Episodes.latestAired(looked(item)?.e?.episodes.orEmpty(), LocalDate.now())

    /** "Nuevo episodio: T3 E9" when one aired lately after the one being watched. */
    private fun newEpisodeLine(item: WatchNextItem): String? =
        Episodes.newSince(item, latestAired(item), LocalDate.now())?.let {
            context.getString(R.string.new_episode, it.code)
        }

    /**
     * Titles playable in the user's apps, not started yet nor turned down: the saved ones, picks
     * for what is being watched, then trending, then each provider's popular ones.
     */
    private val recommendations: List<Recommendation> by derivedStateOf {
        if (safeMode) return@derivedStateOf emptyList()
        val byPkg = recApps
        val watching = watched.mapTo(HashSet()) { Tmdb.normalize(it.title) }
        fun playable(e: Enrichment, note: (String) -> String? = { null }): Recommendation? =
            appFor(e)?.let { Recommendation(e, it, note(it.label)) }
        val saved = savedRows.mapNotNull { row ->
            playable(row.e) {
                context.getString(
                    if (isNews(row.e)) R.string.rec_saved_new else R.string.rec_saved,
                    it,
                )
            }
        }
        val personal = forYou.mapNotNull { (e, because) ->
            playable(e) { context.getString(R.string.rec_because, because, it) }
        }
        val fromTrending = trending.mapNotNull { playable(it) }
        // Trending is worldwide and short, so a provider with little in it (Apple TV+) gets its
        // own popular titles in Spain too, one app after another.
        val fromProviders =
            DailyMix.interleave(
                providerTops.mapNotNull { (pkg, list) ->
                    byPkg[pkg]?.let { app -> list.map { Recommendation(it, app) } }
                }
            )
        (saved + personal + fromTrending + fromProviders)
            .filter {
                wanted(it.e) && it.e.backdrop != null && Tmdb.normalize(it.e.title) !in watching
            }
            .distinctBy { it.e.type to it.e.id }
    }

    private fun isNews(e: Enrichment) = marks[e.ref()]?.isNews(System.currentTimeMillis()) == true

    /** "Mi lista", last saved first; a title not loaded yet still has its name. */
    private val savedRows: List<BrowseRow.Title> by derivedStateOf {
        marks.entries
            .filter { it.value.kind == MarkKind.SAVED }
            .sortedByDescending { it.value.at }
            .map { (id, m) ->
                val e =
                    savedTitles[id]
                        ?: Enrichment(
                            id.id,
                            id.type,
                            m.title,
                            backdrop = null,
                            logo = null,
                            year = null,
                            genre = null,
                            rating = null,
                            providers = emptyList(),
                        )
                BrowseRow.Title(e, appFor(e))
            }
    }

    /** The search entry, then the results or the saved titles. */
    val browseRows: List<BrowseRow> by derivedStateOf {
        val found = search
        listOf(BrowseRow.Search) +
            if (found == null) savedRows
            else found.results.orEmpty().map { BrowseRow.Title(it, appFor(it)) }
    }

    /** TMDB is needed to search; offline still lets the user try. */
    val canSearch: Boolean
        get() = enrichActive

    /** Backdrops the row and the dock will want today (see the home screen's prefetch). */
    val upcomingArt: List<String> by derivedStateOf {
        recommendations.take(PREPARED_ART).mapNotNull { it.e.backdrop }
    }

    /** True while the remote has been resting for a moment. */
    fun quiet() = SystemClock.elapsedRealtime() - lastKeyAt > QUIET_MS

    /**
     * The content row above the dock: a saved title that just became available, what asks for
     * something, Continue Watching, then trending.
     */
    val shelfCards: List<ShelfCard> by derivedStateOf {
        if (safeMode) {
            return@derivedStateOf listOf(
                ShelfCard.Action(
                    CardAction.EXIT_SAFE_MODE,
                    R.string.card_normal_title,
                    R.string.card_normal_text,
                )
            )
        }
        val out = ArrayList<ShelfCard>(consoleCards)
        val (news, rest) = recommendations.partition { isNews(it.e) }
        news.forEach { out += ShelfCard.Recommended(it) }
        if (access != Access.GRANTED) {
            val denied = access == Access.DENIED
            out +=
                ShelfCard.Action(
                    CardAction.REQUEST_PERMISSION,
                    if (denied) R.string.card_denied_title else R.string.card_perm_title,
                    if (denied) R.string.card_denied_text else R.string.card_perm_hint_focus,
                )
        } else {
            continueWatching.forEach { out += ShelfCard.Content(it) }
        }
        rest.forEach { out += ShelfCard.Recommended(it) }
        out
    }

    /** True while the content row is out and the dock has stepped down one row. */
    val revealed: Boolean
        get() = nav.revealed(focus, shelfCards.size)

    /**
     * The Continue Watching item the rest hero follows: the dock app's, or (first app) the latest.
     */
    private fun restItem(): WatchNextItem? {
        val app = dockApp ?: return null
        // Opening the home screen on the first app shows the latest item of any app; once focus
        // has been elsewhere the first app shows its own content (or its provider hero).
        if (app.pkg == visibleApps.firstOrNull()?.pkg && !leftFirstApp)
            return continueWatching.firstOrNull()
        val inst = installed
        return continueWatching.firstOrNull { LaunchPolicy.targetPackage(it.pkg, inst) == app.pkg }
    }

    private fun looked(item: WatchNextItem): Looked? {
        val l = enrichments[item.key()] ?: return null
        return if (l.e == null && System.currentTimeMillis() - l.at > Looked.RETRY_MS) null else l
    }

    private fun WatchNextItem.key() = "wn:$id"

    private val enrichActive: Boolean
        get() = tmdbState != KeyState.NONE && tmdbState != KeyState.INVALID && !safeMode

    private fun bannerOf(app: AppEntry?) = app?.banner

    /** What heads the screen for the current focus. */
    val hero: HeroSpec by derivedStateOf {
        val card =
            if (focus.zone == Zone.SHELF || (focus.zone == Zone.PILL && shelfCards.isNotEmpty()))
                shelfCards.getOrNull(focus.shelfIndex)
            else null
        when (card) {
            is ShelfCard.Recommended -> heroOf(card.rec)
            is ShelfCard.Content -> heroOf(card.item)
            is ShelfCard.Console ->
                HeroSpec(
                    title = card.input.display,
                    meta = context.getString(R.string.console_on),
                    banner = bannerOf(dockApp),
                    keepArt = true,
                )
            else -> restHero()
        }
    }

    private fun isLowRes(item: WatchNextItem, inst: Set<String> = installed) =
        ArtPolicy.lowRes(LaunchPolicy.targetPackage(item.pkg, inst)) || ArtPolicy.lowRes(item.pkg)

    /**
     * The hero at rest in the dock: the rotation's current item, else the app's own item. A
     * low-resolution app (YouTube) shows only its name over the picture already on screen.
     */
    private fun restHero(): HeroSpec {
        val i = rotationIndex
        if (i > 0)
            rotationCandidates.getOrNull(i)?.let {
                return heroOf(it)
            }
        val item = restItem()?.takeUnless { isLowRes(it) }
        return item?.let { heroOf(it) } ?: dockHero()
    }

    private fun heroOf(r: RotItem): HeroSpec =
        when (r) {
            is RotItem.Content -> heroOf(r.item)
            is RotItem.Rec -> heroOf(r.rec)
        }

    // ---- rest-hero rotation -----------------------------------------------------------------

    /** The dock app's items in rotation order (see [HeroRotation.candidates]). */
    private val rotationCandidates: List<RotItem> by derivedStateOf {
        val app = dockApp ?: return@derivedStateOf emptyList()
        if (safeMode || ArtPolicy.lowRes(app.pkg)) return@derivedStateOf emptyList()
        val inst = installed
        val first = restItem()?.takeUnless { isLowRes(it) }?.let { listOf(RotItem.Content(it)) }
        val own =
            continueWatching
                .filter {
                    LaunchPolicy.targetPackage(it.pkg, inst) == app.pkg && !isLowRes(it, inst)
                }
                .map { RotItem.Content(it) }
        val tops =
            if (!enrichActive || app.pkg in muted) emptyList()
            else
                (providerTops[app.pkg]
                        .orEmpty()
                        .filter { it.backdrop != null && wanted(it) }
                        .ifEmpty {
                            trending.filter {
                                it.backdrop != null &&
                                    wanted(it) &&
                                    ProviderMap.plays(it.providers, app.pkg, providerTable)
                            }
                        })
                    .map { RotItem.Rec(Recommendation(it, app)) }
        HeroRotation.candidates(first.orEmpty(), own, tops, ::rotKey)
    }

    /** The dock app whose hero is rotating, or null (off, nothing to rotate, not at rest). */
    val rotationScope: String? by derivedStateOf {
        if (screen != Screen.HOME || editing || panelOpen || safeMode) return@derivedStateOf null
        if (focus.zone != Zone.GRID || nav.row(focus.index) != 0) return@derivedStateOf null
        val app = dockApp ?: return@derivedStateOf null
        if ((focusedTile as? Tile.App)?.app?.pkg != app.pkg) return@derivedStateOf null
        if (!HeroRotation.rotates(rotationCandidates.size, rotationSeconds))
            return@derivedStateOf null
        app.pkg
    }

    private fun rotKey(r: RotItem): String =
        "t:" +
            when (r) {
                is RotItem.Content -> Tmdb.normalize(r.item.title)
                is RotItem.Rec -> Tmdb.normalize(r.rec.e.title)
            }

    /** Where this dock app's rotation stands; remembered per app while couch runs. */
    private val rotationIndex: Int
        get() {
            rotPos // read: advancing the rotation recomposes
            val scope = rotationScope ?: return 0
            return rotMemory.resolve(scope, rotationCandidates.map(::rotKey))
        }

    /** Page dots for the rotating set: (count, current), or null when nothing rotates. */
    val rotationDots: Pair<Int, Int>?
        get() = if (rotationScope == null) null else rotationCandidates.size to rotationIndex

    /** Keeps the timer in step with where focus and the app are; call when its inputs change. */
    fun syncRotation() {
        val now = SystemClock.elapsedRealtime()
        timer.setIntervalSeconds(rotationSeconds, now)
        timer.setActive(rotationScope != null && resumed, now)
    }

    fun onResumedChanged(on: Boolean) {
        resumed = on
        // Another app on top, or the system's own screensaver: couch yields, awake and counting
        // anew.
        idleGate.wake(SystemClock.elapsedRealtime())
        idle = false
        syncRotation()
        if (on) refresh.resumed(SystemClock.elapsedRealtime())
        scheduleRefresh()
    }

    /**
     * Idle mode may run: couch on top, the home screen at rest (no panel, sheet, dialog or edit).
     */
    private val idleEligible: Boolean
        get() =
            resumed &&
                !safeMode &&
                screen == Screen.HOME &&
                !editing &&
                !panelOpen &&
                detail == null &&
                nav.row(focus.index) == 0

    /** Call about once a second while idle mode is enabled. */
    fun idleTick() {
        val now = SystemClock.elapsedRealtime()
        val next = idleGate.tick(now, idleMinutes, idleEligible)
        if (next != idle) idle = next
    }

    /** HOME pressed. While idle it only wakes the screen; otherwise back to the first app. */
    fun onHome() {
        if (idleGate.wake(SystemClock.elapsedRealtime())) idle = false else goHome()
    }

    private fun nextRotItem(): RotItem? {
        val list = rotationCandidates
        if (list.size < 2) return null
        return list[(rotationIndex + 1) % list.size]
    }

    /** One timer step (call about twice a second while rotating). */
    suspend fun rotationTick() {
        val now = SystemClock.elapsedRealtime()
        if (timer.prefetchDue(now)) {
            // Only the next item is prepared: its lookup and its picture on disk, not in memory.
            val next = nextRotItem() ?: return
            if (next is RotItem.Content) ensureEnriched(next.item)
            heroOf(next).art?.let { ImageLoader.prefetchHero(it) }
        }
        if (timer.due(now)) advanceRotation()
    }

    private fun advanceRotation() {
        val scope = rotationScope ?: return
        val next = nextRotItem() ?: return
        if (next is RotItem.Content) stopWaiting(next.item)
        val n = rotationCandidates.size
        val index = (rotationIndex + 1) % n
        rotMemory.remember(scope, index, rotKey(rotationCandidates[index]))
        rotPos = RotPos(scope, index)
    }

    /**
     * A dock app with nothing to continue. Its streaming provider's top trending title in Spain
     * heads the screen; any other app keeps the picture already on screen and only names itself
     * (its blurred banner is the art only when there is no picture yet).
     */
    private fun dockHero(): HeroSpec {
        val app = dockApp
        if (app != null && enrichActive && app.pkg !in muted) {
            val top =
                providerTops[app.pkg]?.firstOrNull { it.backdrop != null && wanted(it) }
                    ?: trending.firstOrNull {
                        it.backdrop != null &&
                            wanted(it) &&
                            ProviderMap.plays(it.providers, app.pkg, providerTable)
                    }
            if (top != null) return heroOf(Recommendation(top, app))
        }
        // Low-resolution apps (YouTube) show no heading at rest: only the kept picture (user
        // decision).
        val title = app?.label?.takeUnless { ArtPolicy.lowRes(app.pkg) }
        return HeroSpec(title, banner = bannerOf(app), keepArt = true)
    }

    private fun heroOf(rec: Recommendation): HeroSpec {
        val e = rec.e
        return HeroSpec(
            title = e.title,
            meta = e.metaLine,
            line = rec.note ?: context.getString(R.string.rec_available, rec.app.label),
            art = e.backdrop?.let { ImageSrc.Uri(Tmdb.backdropUrl(it)) },
            logo = e.logo?.let { ImageSrc.Uri(Tmdb.logoUrl(it)) },
            banner = bannerOf(rec.app),
            textFree = e.backdrop != null,
        )
    }

    private fun heroOf(item: WatchNextItem): HeroSpec {
        val target = LaunchPolicy.targetPackage(item.pkg, installed)
        val owner = allApps.firstOrNull { it.pkg == target }
        val banner = bannerOf(owner ?: dockApp)
        if (ArtPolicy.lowRes(owner?.pkg ?: item.pkg)) {
            return HeroSpec(item.title, meta = item.episodeLine, banner = banner, keepArt = true)
        }
        val own = item.artUri?.let { ImageSrc.Uri(it) }
        if (!enrichActive) {
            return HeroSpec(
                item.title,
                meta = item.episodeLine,
                line = item.percentLine,
                progress = item.started,
                art = own,
                banner = banner,
            )
        }
        val l = looked(item)
        // Cached answers arrive within a frame or two; for a slower one the art and heading stay
        // as they are until [stopWaiting], then the item's own art shows and the TMDB art
        // crossfades in once when it arrives.
        if (l == null && item.key() !in waitOver) return HeroSpec(waiting = true)
        val e = l?.e
        if (e == null) {
            return HeroSpec(
                item.title,
                meta = item.episodeLine,
                line = item.percentLine,
                progress = item.started,
                art = own,
                banner = banner,
            )
        }
        val backdrop = e.backdrop?.let { ImageSrc.Uri(Tmdb.backdropUrl(it)) }
        return HeroSpec(
            title = e.title,
            meta = e.metaLine,
            line =
                listOfNotNull(item.progressLine, newEpisodeLine(item)).joinToString(" · ").ifEmpty {
                    null
                },
            progress = item.started,
            art = backdrop ?: own,
            logo = e.logo?.let { ImageSrc.Uri(Tmdb.logoUrl(it)) },
            banner = banner,
            textFree = backdrop != null,
        )
    }

    /** The wait for [item]'s enrichment is over: show what there is. */
    fun stopWaiting(item: WatchNextItem) {
        if (item.key() !in waitOver) waitOver = waitOver + item.key()
    }

    /** Picks for the latest titles being watched; cached like everything else from TMDB. */
    private suspend fun loadForYou() {
        if (!enrichActive) return
        // What was turned down says nothing about the user's taste; what was finished does.
        val items =
            watched
                .filterNot { item ->
                    ArtPolicy.lowRes(item.pkg) ||
                        looked(item)?.e?.let { marks[it.ref()]?.kind == MarkKind.DISMISSED } == true
                }
                .take(FOR_YOU_SEEDS)
        val apps = recApps.keys
        val turnedDown = marks
        val table = providerTable
        val day = LocalDate.now().toEpochDay()
        // One at a time: a second caller then finds the first one's answers in the cache.
        val found = forYouLock.withLock {
            withContext(Dispatchers.IO) {
                try {
                    val seeds =
                        items
                            .mapNotNull { tmdb.enrich(queryFor(it)) }
                            .distinctBy { it.type to it.id }
                    tmdb.forYou(seeds, day) {
                        !MarkBook.rejected(turnedDown, it.ref()) &&
                            ProviderMap.resolve(it.providers, apps, table) != null
                    }
                } catch (_: Throwable) {
                    emptyList()
                }
            }
        }
        keepingCard { forYou = found }
    }

    /** Looks up the whole Continue Watching row in the background (small JSON, cache first). */
    suspend fun prefetchRow() {
        if (!enrichActive) return
        for (item in watched) ensureEnriched(item)
        loadForYou()
    }

    /** Ids of the Continue Watching row, to restart [prefetchRow] when it changes. */
    val rowKey: String
        get() = watched.joinToString(",") { it.id.toString() }

    /** Backdrop URIs of the cards next to the focused one (images only for the neighbours). */
    val neighbourArt: List<ImageSrc.Uri>
        get() {
            if (focus.zone != Zone.SHELF) return emptyList()
            return listOf(focus.shelfIndex - 1, focus.shelfIndex + 1).mapNotNull { i ->
                val path =
                    when (val c = shelfCards.getOrNull(i)) {
                        is ShelfCard.Content -> looked(c.item)?.e?.backdrop
                        is ShelfCard.Recommended -> c.rec.e.backdrop
                        else -> null
                    }
                path?.let { ImageSrc.Uri(Tmdb.backdropUrl(it)) }
            }
        }

    /** Looks up [item] on TMDB once (and again after a failure), off the main thread. */
    suspend fun ensureEnriched(item: WatchNextItem?) {
        if (item == null || !enrichActive || ArtPolicy.lowRes(item.pkg) || looked(item) != null)
            return
        if (!asked.add(item.key())) return
        try {
            val e =
                withTimeoutOrNull(LOOKUP_TIMEOUT_MS) {
                    withContext(Dispatchers.IO) { tmdb.enrich(queryFor(item)) }
                }
            keepingCard {
                enrichments = enrichments + (item.key() to Looked(e, System.currentTimeMillis()))
            }
        } finally {
            asked.remove(item.key())
        }
    }

    /** The Continue Watching item a hero lookup is for right now (null for recommendations). */
    val heroItem: WatchNextItem?
        get() {
            val card =
                if (
                    focus.zone == Zone.SHELF || (focus.zone == Zone.PILL && shelfCards.isNotEmpty())
                )
                    shelfCards.getOrNull(focus.shelfIndex)
                else null
            return when (card) {
                is ShelfCard.Content -> card.item
                is ShelfCard.Recommended -> null
                else -> restItem()
            }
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

    /**
     * The package scan (query and labels) runs off the main thread: it used to cost frames on every
     * resume.
     */
    fun refreshApps() {
        scope.launch {
            val fresh =
                try {
                    withContext(Dispatchers.IO) { AppSource.load(context) }
                } catch (_: Throwable) {
                    return@launch
                }
            applyApps(fresh)
        }
    }

    private fun applyApps(fresh: List<AppEntry>) {
        // An update can rename the launch activity or change label and banner: compare all of it.
        if (fresh.map { it.stamp } == allApps.map { it.stamp }) return
        allApps = fresh
        prefs.apps = fresh
        order = prefs.mergedOrder(fresh.map { it.pkg })
        clampFocus()
    }

    suspend fun reloadWatchNext() {
        if (safeMode) return
        watchNextDirty = false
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
        keepingCard { watchNext = loaded }
        lastLoad.longValue = System.currentTimeMillis()
    }

    /**
     * Reads the key, checks it with TMDB (at most once per 12 h) and loads the trending row. Run
     * again whenever [refresh] says so; a fresh disk cache makes that a few small file reads.
     */
    suspend fun reloadTmdb() {
        if (safeMode) return
        // A reload asked for while one runs (the key changed) runs again right after it.
        if (tmdbLoading) {
            tmdbAgain = true
            return
        }
        tmdbLoading = true
        try {
            do {
                tmdbAgain = false
                loadTmdb()
            } while (tmdbAgain)
        } finally {
            tmdbLoading = false
            scheduleRefresh()
        }
    }

    /** Waits for the next planned load of the TMDB lists, only while couch is on top. */
    private fun scheduleRefresh() {
        refreshJob?.cancel()
        if (!resumed || tmdbLoading) return
        val wait = refresh.dueIn(SystemClock.elapsedRealtime()) ?: return
        refreshJob = scope.launch {
            delay(wait)
            // Its own job: leaving couch cancels the wait, never a load under way.
            scope.launch { reloadTmdb() }
        }
    }

    private suspend fun loadTmdb() {
        if (withContext(Dispatchers.IO) { Secrets.tmdbKey() } == null) {
            tmdbState = KeyState.NONE
            trending = emptyList()
            providerTops = emptyMap()
            forYou = emptyList()
            enrichments = emptyMap()
            refresh.stop()
            return
        }
        // "Checking" only for a key not known to work yet: a refresh keeps the screen as it is.
        if (tmdbState == KeyState.NONE || tmdbState == KeyState.INVALID) tmdbState = null
        val missesBefore = tmdb.unreachable
        val st = withContext(Dispatchers.IO) { tmdb.validateCached() }
        tmdbState = st
        if (st == KeyState.INVALID) {
            trending = emptyList()
            providerTops = emptyMap()
            forYou = emptyList()
            refresh.stop()
            return
        }
        withContext(Dispatchers.IO) {
                try {
                    tmdb.providers()
                } catch (_: Throwable) {
                    emptyList()
                }
            }
            .let { providerTable = ProviderMap.table(it) }
        val table = providerTable
        val day = LocalDate.now().toEpochDay()
        val turnedDown = marks
        val providerApps = recApps.keys.filter { ProviderMap.isProviderApp(it) }
        // Every provider's top list and the trending list at once (each fetches its details in
        // parallel too): on a cold cache this used to be dozens of calls in a row.
        loadTitleLinks()
        val links = titleLinks
        coroutineScope {
            val own = providerApps.map { pkg ->
                async(Dispatchers.IO) {
                    pkg to
                        try {
                            tmdb.published(links.of(pkg), day) {
                                !MarkBook.rejected(turnedDown, it.ref()) &&
                                    ProviderMap.plays(it.providers, pkg, table)
                            }
                        } catch (_: Throwable) {
                            emptyList()
                        }
                }
            }
            val tops = providerApps.map { pkg ->
                async(Dispatchers.IO) {
                    pkg to
                        try {
                            tmdb.providerTop(ProviderMap.idsOf(pkg, table), day) { type, id ->
                                MarkBook.rejected(turnedDown, TitleId(type, id))
                            }
                        } catch (_: Throwable) {
                            emptyList()
                        }
                }
            }
            val trend =
                async(Dispatchers.IO) {
                    try {
                        tmdb.trending()
                    } catch (_: Throwable) {
                        emptyList()
                    }
                }
            // What the app offers itself (and can open directly) takes turns with what is popular.
            val published = own.awaitAll().toMap()
            val newTops =
                tops
                    .awaitAll()
                    .associate { (pkg, popular) ->
                        val offered = published[pkg].orEmpty().map { it.first }
                        pkg to
                            DailyMix.interleave(listOf(offered, popular))
                                .distinctBy { it.type to it.id }
                                .take(Tmdb.PROVIDER_TOP_COUNT)
                    }
                    .filterValues { it.isNotEmpty() }
            knownLinks =
                published
                    .flatMap { (pkg, l) ->
                        l.map { (e, link) -> LinkKey(pkg, e.type, e.id) to link }
                    }
                    .toMap()
            val newTrending = trend.await()
            keepingCard {
                providerTops = newTops
                trending = newTrending
            }
        }
        loadForYou()
        loadSaved(news = true)
        // Out of reach (often: the TV woke up before its Wi-Fi) means what is shown is old, even
        // though the lists are not empty: try again soon.
        val complete = st != KeyState.OFFLINE && tmdb.unreachable == missesBefore
        refresh.loaded(complete, SystemClock.elapsedRealtime())
        Log.i(
            "couch.tmdb",
            "lists loaded: complete=$complete trending=${trending.size} " +
                "providers=${providerTops.mapValues { it.value.size }} forYou=${forYou.size} " +
                "linked=${linkedCounts()}",
        )
    }

    /** Looks the saved titles up again; [news]: announce the ones that just became available. */
    private suspend fun loadSaved(news: Boolean) {
        val ids = marks.filterValues { it.kind == MarkKind.SAVED }.keys
        if (ids.isEmpty()) return
        val found =
            withContext(Dispatchers.IO) {
                ids.mapNotNull { id ->
                    try {
                        tmdb.title(id.type, id.id)?.let { id to it }
                    } catch (_: Throwable) {
                        null
                    }
                }
            }
        keepingCard {
            savedTitles = savedTitles + found
            val plays = found.associate { (id, e) -> id to (appFor(e) != null) }
            changeMarks(MarkBook.settle(marks, plays, System.currentTimeMillis(), news))
        }
    }

    private fun changeMarks(next: Marks) {
        if (next == marks) return
        marks = next
        prefs.marks = next
    }

    private suspend fun loadTitleLinks() {
        if (access != Access.GRANTED) return
        val inst = installed
        titleLinks =
            withContext(Dispatchers.IO) {
                try {
                    TitleLinks(TitleLinkSource.load(context)) {
                        LaunchPolicy.targetPackage(it, inst)
                    }
                } catch (_: Throwable) {
                    TitleLinks(emptyList())
                }
            }
    }

    /** The link that opens [rec]'s title in its app, when the app publishes one. */
    private fun linkOf(rec: Recommendation): TitleLink? =
        knownLinks[LinkKey(rec.app.pkg, rec.e.type, rec.e.id)]
            ?: titleLinks.find(rec.app.pkg, rec.e)

    /** For the log: per app, how many recommendations open their title and how many there are. */
    private fun linkedCounts() =
        recommendations
            .groupBy { it.app.pkg }
            .mapValues { (_, l) -> "${l.count { linkOf(it) != null }}/${l.size}" }

    /** Watch Next changed. While another app is on top (playback) only noted, read on resume. */
    fun scheduleReload() {
        if (!resumed) {
            watchNextDirty = true
            return
        }
        reloadJob?.cancel()
        reloadJob = scope.launch {
            delay(DEBOUNCE_MS)
            reloadWatchNext()
        }
    }

    fun reloadIfStale() {
        val now = System.currentTimeMillis()
        if (watchNextDirty || now - lastLoad.longValue > STALE_MS)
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
        val key = (focusedTile as? Tile.App)?.app?.pkg ?: return
        if (nav.row(focus.index) != 0 || key == shelfPkg) return
        if (key != visibleApps.firstOrNull()?.pkg) leftFirstApp = true
        shelfJob?.cancel()
        if (immediate || shelfPkg == null) {
            shelfPkg = key
            return
        }
        shelfJob = scope.launch {
            delay(Tokens.Motion.normal.toLong())
            shelfPkg = key
        }
    }

    fun goHome() {
        closeDetail()
        screen = Screen.HOME
        panelOpen = false
        if (editing) cancelEdit()
        focus = FocusState()
        rotMemory.clear()
        rotPos = RotPos(null, 0)
        syncShelf(immediate = true)
    }

    private fun isDefaultFocus() = focus == FocusState() && screen == Screen.HOME && !editing

    // ---- keys -------------------------------------------------------------------------------

    /** Returns true when the key was consumed. */
    fun onKey(e: KeyEvent): Boolean {
        val down = e.action == KeyEvent.ACTION_DOWN
        val first = down && e.repeatCount == 0
        lastKeyAt = SystemClock.elapsedRealtime()
        if (!IdleMode.passesThrough(e.keyCode)) {
            val now = SystemClock.elapsedRealtime()
            // The key that wakes the idle screen (press and release) is consumed: it does nothing.
            val consumed = idleGate.onKey(e.keyCode, down, now)
            if (idle && !idleGate.idle) idle = false
            if (consumed) return true
        }
        if (down) timer.reset(SystemClock.elapsedRealtime())
        return when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> dir(Dir.UP, down)
            KeyEvent.KEYCODE_DPAD_DOWN -> dir(Dir.DOWN, down)
            KeyEvent.KEYCODE_DPAD_LEFT -> dir(Dir.LEFT, down)
            KeyEvent.KEYCODE_DPAD_RIGHT -> dir(Dir.RIGHT, down)
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                when (ok.onKey(down, e.repeatCount)) {
                    OkPress.Result.LONG -> longOk()
                    OkPress.Result.SHORT -> activate()
                    OkPress.Result.NONE -> Unit
                }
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
            detail != null -> moveDetail(d)
            panelOpen -> movePanel(d)
            screen == Screen.SETTINGS -> moveSettings(d)
            screen == Screen.BROWSE -> moveBrowse(d)
            editing -> moveInEdit(d)
            else -> {
                val before = focus
                focus = nav.move(focus, d, tiles.size, shelfCards.size)
                if (focus.index != before.index) syncShelf()
            }
        }
        return true
    }

    private fun movePanel(d: Dir) {
        val last = panelEntries.size - 1
        inputError = false
        when (d) {
            Dir.UP -> panelIndex = maxOf(panelIndex - 1, 0)
            // Down past the last entry closes the panel and carries on down.
            Dir.DOWN ->
                if (panelIndex < last) panelIndex++
                else {
                    panelOpen = false
                    focus = nav.move(focus, Dir.DOWN, tiles.size, shelfCards.size)
                }
            else -> Unit
        }
    }

    private fun activatePanel() {
        when (val entry = panelEntries.getOrNull(panelIndex)) {
            PanelEntry.TvSettings -> {
                panelOpen = false
                launcher.openTvSettings()
            }
            PanelEntry.CouchSettings -> {
                panelOpen = false
                screen = Screen.SETTINGS
                settingsIndex = 0
            }
            PanelEntry.Library -> {
                panelOpen = false
                search = null
                browseIndex = 0
                screen = Screen.BROWSE
            }
            is PanelEntry.Input -> openInput(entry.input)
            null -> Unit
        }
    }

    private fun openInput(input: TvInput) {
        scope.launch {
            val channel =
                if (input.kind == InputKind.LIVE_TV) {
                    withContext(Dispatchers.IO) { inputSource.firstChannel(input.id) }
                } else null
            if (launcher.openInput(input, channel)) {
                panelOpen = false
            } else {
                inputError = true
                delay(ERROR_MS)
                inputError = false
            }
        }
    }

    /** Starts following the TV's inputs (call once the first frame is out). */
    fun startInputs() {
        if (inputWatch != null) return
        inputWatch = inputSource.watch { reloadInputs() }
        reloadInputs()
    }

    fun stopInputs() {
        inputWatch?.invoke()
        inputWatch = null
        inputsJob?.cancel()
    }

    /** Reads the system's input list off the main thread; bursts of changes are merged. */
    fun reloadInputs(delayMs: Long = INPUT_DEBOUNCE_MS) {
        inputsJob?.cancel()
        inputsJob = scope.launch {
            delay(delayMs)
            val list = withContext(Dispatchers.IO) { inputSource.load() }
            if (list != systemInputs) systemInputs = list
            changeConsoles { consoleWatch.update(allInputs, SystemClock.elapsedRealtime()) }
            panelIndex = panelIndex.coerceIn(0, panelEntries.size - 1)
        }
    }

    private fun setOverride(id: String, change: (InputOverride) -> InputOverride) {
        val next = HashMap(inputOverrides)
        val o = change(next[id] ?: InputOverride())
        if (o.isDefault) next.remove(id) else next[id] = o
        inputOverrides = next
        prefs.inputOverrides = next
        changeConsoles { consoleWatch.update(allInputs, SystemClock.elapsedRealtime()) }
        panelIndex = panelIndex.coerceIn(0, panelEntries.size - 1)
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

    // ---- my list and search -----------------------------------------------------------------

    private fun moveBrowse(d: Dir) {
        val last = browseRows.size - 1
        when (d) {
            Dir.UP -> browseIndex = maxOf(browseIndex - 1, 0)
            Dir.DOWN -> browseIndex = minOf(browseIndex + 1, last)
            else -> Unit
        }
    }

    private fun activateBrowse() {
        when (val row = browseRows.getOrNull(browseIndex)) {
            BrowseRow.Search ->
                if (canSearch)
                    TextDialog.show(
                        context,
                        title = context.getString(R.string.browse_search),
                        hint = context.getString(R.string.browse_search_hint),
                        initial = search?.query.orEmpty(),
                        masked = false,
                        onDone = ::startSearch,
                    )
            is BrowseRow.Title -> openTitle(row)
            null -> Unit
        }
    }

    private fun startSearch(text: String) {
        val query = text.trim()
        searchJob?.cancel()
        browseIndex = 0
        search = if (query.isEmpty()) null else SearchState(query)
        if (query.isEmpty()) return
        searchJob = scope.launch {
            val found =
                withContext(Dispatchers.IO) {
                    try {
                        tmdb.search(query)
                    } catch (_: Throwable) {
                        null
                    }
                }
            search = SearchState(query, found, failed = found == null)
            // Straight to the best match, unless the user moved meanwhile.
            if (browseIndex == 0 && !found.isNullOrEmpty()) browseIndex = 1
        }
    }

    private fun openTitle(row: BrowseRow.Title) {
        val card = row.app?.let { ShelfCard.Recommended(Recommendation(row.e, it)) }
        showDetail(targetOf(row.e, row.app), card, item = null)
    }

    private fun activate() {
        if (screen == Screen.BROWSE && detail == null) {
            activateBrowse()
            return
        }
        // Where focus is decides what OK does, never what the hero shows: a dock or grid tile is
        // launched like any launcher does; only a card in the content row opens an item.
        when (
            OkRoute.route(
                panelOpen,
                screen == Screen.SETTINGS,
                editing,
                focus.zone,
                sheetOpen = detail != null,
            )
        ) {
            OkAction.SHEET_BUTTON -> activateSheet()
            OkAction.PANEL_ITEM -> activatePanel()
            OkAction.SETTINGS_ROW -> activateSettings()
            OkAction.CONFIRM_EDIT -> confirmEdit()
            OkAction.OPEN_PANEL -> {
                panelOpen = true
                panelIndex = 0
                inputError = false
                reloadInputs(delayMs = 0L)
            }
            OkAction.OPEN_CARD -> activateCard()
            OkAction.LAUNCH_APP ->
                when (val t = focusedTile) {
                    is Tile.App -> launcher.openApp(t.app)
                    null -> Unit
                }
        }
    }

    private fun activateCard(card: ShelfCard? = shelfCards.getOrNull(focus.shelfIndex)) {
        when (card) {
            is ShelfCard.Content -> launcher.openContent(card.item, allApps.associateBy { it.pkg })
            is ShelfCard.Recommended -> {
                changeMarks(MarkBook.read(marks, card.rec.e.ref()))
                // The title itself when its app publishes a link to it, else the app.
                val link = linkOf(card.rec)
                if (link == null) launcher.openApp(card.rec.app)
                else launcher.openLink(link.pkg, link.link, allApps.associateBy { it.pkg })
            }
            is ShelfCard.Console ->
                if (launcher.openInput(card.input, null)) {
                    changeConsoles { consoleWatch.dismiss(card.input.id) }
                }
            is ShelfCard.Action ->
                when (card.action) {
                    CardAction.REQUEST_PERMISSION -> requestPermission()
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
            is SettingsRow.Recommend -> {
                val pkg = row.app.pkg
                keepingCard { muted = if (row.on) muted + pkg else muted - pkg }
                prefs.mutedApps = muted
                scope.launch {
                    // The user's own change of apps is no news about the saved titles.
                    loadSaved(news = false)
                    reloadTmdb()
                }
            }
            is SettingsRow.Restore -> {
                keepingCard { changeMarks(marks.filterValues { it.kind == MarkKind.SAVED }) }
                settingsIndex = settingsIndex.coerceIn(0, settingsRows.size - 1)
                scope.launch { reloadTmdb() }
            }
            SettingsRow.TmdbKey -> KeyDialog.show(context) { Secrets.setTmdbKey(it) }
            SettingsRow.Rotation -> {
                rotationSeconds = HeroRotation.next(rotationSeconds)
                prefs.rotationSeconds = rotationSeconds
                syncRotation()
            }
            SettingsRow.Idle -> {
                idleMinutes = IdleMode.next(idleMinutes)
                prefs.idleMinutes = idleMinutes
            }
            is SettingsRow.Input -> {
                val input = row.input
                TextDialog.show(
                    context,
                    title = context.getString(R.string.input_rename_title, input.systemLabel),
                    hint = context.getString(R.string.input_rename_hint),
                    initial = input.name,
                    masked = false,
                ) { text ->
                    setOverride(input.id) { it.copy(name = InputOverrides.clean(text)) }
                }
            }
            null -> Unit
        }
    }

    // ---- detail sheet -----------------------------------------------------------------------

    private fun moveDetail(d: Dir) {
        val cur = detail ?: return
        val button = SheetNav.move(sheetRows(cur), cur.button, d)
        if (button != cur.button) detail = cur.copy(button = button)
    }

    /**
     * The sheet's buttons. Marks need to know which title it is; saving, that it is not started.
     */
    fun sheetRows(d: DetailState): List<List<SheetAction>> {
        val open = if (d.card != null) listOf(SheetAction.OPEN) else emptyList()
        if (d.target.e == null) return listOf(open + SheetAction.CLOSE)
        val save = if (d.card is ShelfCard.Content) emptyList() else listOf(SheetAction.SAVE)
        return listOf(
            open + save,
            listOf(SheetAction.SEEN, SheetAction.DISMISS),
            listOf(SheetAction.CLOSE),
        )
    }

    fun markOf(t: DetailTarget): MarkKind? = t.e?.let { marks[it.ref()]?.kind }

    private fun activateSheet() {
        val cur = detail ?: return
        when (cur.button) {
            SheetAction.OPEN -> {
                closeDetail()
                activateCard(cur.card)
            }
            SheetAction.CLOSE -> closeDetail()
            // The sheet stays: the same button takes the mark back.
            SheetAction.SAVE -> toggleMark(cur, MarkKind.SAVED)
            SheetAction.SEEN -> toggleMark(cur, MarkKind.SEEN)
            SheetAction.DISMISS -> toggleMark(cur, MarkKind.DISMISSED)
        }
    }

    private fun toggleMark(d: DetailState, kind: MarkKind) {
        val e = d.target.e ?: return
        val mark = Mark(e.title, kind, System.currentTimeMillis(), available = appFor(e) != null)
        keepingCard {
            if (kind == MarkKind.SAVED) savedTitles = savedTitles + (e.ref() to e)
            changeMarks(MarkBook.toggle(marks, e.ref(), mark))
        }
        browseIndex = browseIndex.coerceIn(0, browseRows.size - 1)
    }

    private fun closeDetail() {
        detailJob?.cancel()
        detail = null
    }

    private fun targetOf(e: Enrichment, app: AppEntry?) =
        DetailTarget(
            title = e.title,
            art = e.backdrop?.let { ImageSrc.Uri(Tmdb.cardUrl(it)) },
            logo = e.logo?.let { ImageSrc.Uri(Tmdb.logoUrl(it)) },
            app = app,
            e = e,
            progressLine = null,
        )

    /** Long OK on a Continue Watching or recommendation card. */
    private fun openDetail() {
        when (val card = shelfCards.getOrNull(focus.shelfIndex)) {
            is ShelfCard.Content -> {
                val apps = allApps.associateBy { it.pkg }
                val e = looked(card.item)?.e
                val target =
                    DetailTarget(
                        title = e?.title ?: card.item.title,
                        art =
                            e?.backdrop?.let { ImageSrc.Uri(Tmdb.cardUrl(it)) }
                                ?: card.item.artUri?.let { ImageSrc.Uri(it) },
                        logo = e?.logo?.let { ImageSrc.Uri(Tmdb.logoUrl(it)) },
                        app = apps[LaunchPolicy.targetPackage(card.item.pkg, apps.keys)],
                        e = e,
                        progressLine = card.item.progressLine,
                    )
                showDetail(target, card, card.item)
            }
            is ShelfCard.Recommended -> {
                changeMarks(MarkBook.read(marks, card.rec.e.ref()))
                showDetail(targetOf(card.rec.e, card.rec.app), card, item = null)
            }
            else -> Unit
        }
    }

    /** Opens the sheet on [target], filled in as TMDB answers. */
    private fun showDetail(target: DetailTarget, card: ShelfCard?, item: WatchNextItem?) {
        detailJob?.cancel()
        detail =
            DetailState(
                target,
                DetailLoad.Loading,
                card,
                button = if (card != null) SheetAction.OPEN else SheetAction.SAVE,
            )
        detailJob = scope.launch {
            // A Continue Watching item not looked up yet is looked up now (cached: instant).
            var e = target.e
            if (e == null && item != null) {
                ensureEnriched(item)
                e = looked(item)?.e
            }
            val found = e?.let { withContext(Dispatchers.IO) { tmdb.titleDetails(it.type, it.id) } }
            val cur = detail ?: return@launch
            if (cur.target !== target) return@launch
            val shown = if (found == null) DetailLoad.Unavailable else DetailLoad.Ready(found)
            // A late lookup may bring the logo and backdrop the card did not have.
            val richer =
                if (e != null && target.e == null)
                    DetailTarget(
                        e.title,
                        e.backdrop?.let { ImageSrc.Uri(Tmdb.cardUrl(it)) } ?: target.art,
                        e.logo?.let { ImageSrc.Uri(Tmdb.logoUrl(it)) },
                        target.app,
                        e,
                        target.progressLine,
                    )
                else target
            detail = cur.copy(target = richer, load = shown)
        }
    }

    private fun longOk() {
        if (detail != null) return
        if (screen == Screen.HOME && !editing && focus.zone == Zone.SHELF) {
            openDetail()
            return
        }
        if (
            screen == Screen.HOME && !editing && focus.zone == Zone.GRID && focusedTile is Tile.App
        ) {
            enterEdit()
        }
    }

    private fun menu() {
        when {
            screen == Screen.SETTINGS -> {
                val row = settingsRows.getOrNull(settingsIndex) as? SettingsRow.Input ?: return
                setOverride(row.input.id) { it.copy(hidden = !row.input.hidden) }
            }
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
            detail != null -> closeDetail()
            panelOpen -> panelOpen = false
            screen == Screen.SETTINGS -> screen = Screen.HOME
            screen == Screen.BROWSE && search != null -> {
                searchJob?.cancel()
                search = null
                browseIndex = 0
            }
            screen == Screen.BROWSE -> screen = Screen.HOME
            focus.zone == Zone.PILL -> focus = focus.copy(zone = Zone.GRID)
            editing -> cancelEdit()
            focus.zone == Zone.SHELF -> focus = focus.copy(zone = Zone.GRID)
            !isDefaultFocus() -> goHome()
        }
    }

    private companion object {
        const val INPUT_DEBOUNCE_MS = 300L
        const val ERROR_MS = 4_000L
        const val DEBOUNCE_MS = 2_000L
        const val STALE_MS = 60_000L
        const val LOOKUP_TIMEOUT_MS = 4_000L
        const val FOR_YOU_SEEDS = 6

        /** Recommendations whose pictures are prepared ahead (hero and card, about 200 KB each). */
        const val PREPARED_ART = 60
        const val QUIET_MS = 10_000L
    }
}

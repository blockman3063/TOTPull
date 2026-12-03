package io.blockman.totpull.ui

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.unit.dp
import io.blockman.totpull.TotpEntry

/**
 * Bridge between the legacy Java activity (business logic, store, dialogs) and the
 * Compose/miuix UI. All shared UI state lives here as Compose state objects so both
 * languages can read and write it, and recomposition is driven automatically.
 */
object UiBridge {
    /** Callbacks implemented by [MainActivity]. Business logic stays on the Java side. */
    interface Host {
        /** Snapshot of the vault list; may be mutated between calls, so always re-read. */
        fun entries(): List<TotpEntry>

        /** Card body tap: copy the code (HOTP advances its counter). */
        fun onEntryTap(entry: TotpEntry)

        /** Card body long-press: open the entry editor. */
        fun onEntryEdit(entry: TotpEntry)

        /** Three-bar handle tap: share menu for a single entry. */
        fun onEntryShareMenu(entry: TotpEntry)

        /** Group header long-press: open the group editor. */
        fun onGroupEdit(packageName: String)

        /** Floating "+" button. */
        fun onAdd()

        /** Bottom navigation tab change; keeps first-run / setup-done side effects on Java. */
        fun onTabChanged(tab: Int)

        /** Drag reorder: move {@code entry} to where {@code target} currently sits. */
        fun moveEntry(entry: TotpEntry, target: TotpEntry)

        /** Drag finished with at least one move: persist the vault order. */
        fun persistOrder()

        /** Long-press on the drag handle while a sort other than custom is active. */
        fun onReorderBlocked()

        /** Bake the current sort and grouping into the vault order, then switch to custom. */
        fun applyDisplayedOrder()

        /** Folder-header long-press: rename that folder on every entry in it. */
        fun onFolderEdit(folderName: String)

        // ---- InfoPage listener callbacks (re-exported by the Compose wrapper) ----

        fun onRedetect()
        fun onOpenRootManager()
        fun onFastPathChanged(enabled: Boolean)

        /** InfoPage "start" button: finish first-run setup and land on the codes page. */
        fun onSetupStart()
        fun onExportAll()
        fun onPickLanguage()
    }

    @Volatile
    var host: Host? = null

    // ---------------------------------------------------------- drag reorder

    /**
     * Drag-reorder state shared between the codes page (which owns the list and the
     * swap logic) and the root-level gesture/overlay (which must see events even when
     * the finger leaves the list, and render the card above everything). All screen
     * coordinates here are in LIST-CONTAINER space unless noted; [containerTopInRoot]
     * is the conversion offset into root coordinates for the overlay.
     */
    val drag = DragVisualState()

    /** Bumped by the Java side whenever the vault list content or order changed. */
    val dataVersion = mutableIntStateOf(0)

    /** 0 = codes page, 1 = info page. */
    val tab = mutableIntStateOf(0)

    /** Search text; blank means no filter. */
    val query = mutableStateOf("")

    /**
     * Filter dimensions, multi-select: empty = unrestricted.
     * - [filterSources]: source package names ("" = hand-added entries).
     * - [filterFolders]: trimmed folder names ("" = ungrouped entries).
     * - [filterTypes]: supported TotpEntry types (TOTP / HOTP / STEAM).
     */
    val filterSources = mutableStateOf<Set<String>>(emptySet())
    val filterFolders = mutableStateOf<Set<String>>(emptySet())
    val filterTypes = mutableStateOf<Set<String>>(emptySet())

    /**
     * Sort modes for the codes page. Custom is the vault order and the only one that
     * can be drag-adjusted. The transfer manager keeps its own alphabetical order.
     */
    const val SORT_CUSTOM = "custom"
    const val SORT_NAME = "name"
    const val SORT_ACCOUNT = "account"
    const val SORT_RECENT = "recent"
    const val SORT_USAGE = "usage"
    const val SORT_GROUP = "group"

    /** How the codes page is sectioned. */
    const val GROUP_SOURCE = "source"
    const val GROUP_FOLDER = "folder"
    const val GROUP_NONE = "none"

    /**
     * How entries are ordered inside their section (or globally in [GROUP_NONE]):
     * vault order, issuer/name, account, last use, usage frequency, or folder name.
     */
    val sortMode = mutableStateOf(SORT_CUSTOM)

    /** Direction for non-custom sorts: false = ascending, true = descending. */
    val sortDescending = mutableStateOf(false)

    /** Source-app sections, user folder sections, or a single flat list. */
    val groupMode = mutableStateOf(GROUP_SOURCE)

    /** Id of the entry whose code was just copied; the card flashes until cleared. */
    val copiedId = mutableStateOf<String?>(null)

    /** Group keys the user folded; survives rebuilds and filters. Prefixed per mode. */
    val collapsed = mutableStateListOf<String>()

    /** Last known module readiness; null = not determined yet. Read by the info page. */
    val moduleReady = mutableStateOf<Boolean?>(null)

    /** Whether the first-run setup was finished. Read by the info page. */
    val setupDone = mutableStateOf(false)

    /**
     * Bumped to force the info page to re-read Capabilities (root state changed without
     * moduleReady flipping, so its own states would not trigger a repaint).
     */
    val infoVersion = mutableIntStateOf(0)

    // ---------------------------------------------------------- Java-facing helpers

    /** Call after any change to the vault list (load, add, reorder, import). */
    fun notifyDataChanged() {
        dataVersion.intValue++
    }

    fun showTab(value: Int) {
        tab.intValue = value
    }

    fun readFilterSources(): Set<String> = filterSources.value

    fun setFilterSources(value: Set<String>) {
        filterSources.value = value
    }

    fun readFilterFolders(): Set<String> = filterFolders.value

    fun setFilterFolders(value: Set<String>) {
        filterFolders.value = value
    }

    fun readFilterTypes(): Set<String> = filterTypes.value

    fun setFilterTypes(value: Set<String>) {
        filterTypes.value = value
    }

    fun readSortMode(): String = sortMode.value

    fun setSortMode(value: String) {
        sortMode.value = value
    }

    fun readSortDescending(): Boolean = sortDescending.value

    fun setSortDescending(value: Boolean) {
        sortDescending.value = value
    }

    fun readGroupMode(): String = groupMode.value

    fun setGroupMode(value: String) {
        groupMode.value = value
    }

    fun clearFilters() {
        query.value = ""
        filterSources.value = emptySet()
        filterFolders.value = emptySet()
        filterTypes.value = emptySet()
    }

    fun markCopied(id: String) {
        copiedId.value = id
    }

    fun clearCopied(id: String) {
        if (copiedId.value == id) {
            copiedId.value = null
        }
    }

    fun setModuleReady(value: Boolean?) {
        moduleReady.value = value
    }

    fun setSetupDone(value: Boolean) {
        setupDone.value = value
    }

    /** Java asks for an info-page repaint after re-detecting root / module state. */
    fun refreshInfo() {
        infoVersion.intValue++
    }

    /** Count of active structured filter selections (excluding search text). */
    fun activeFilterCount(): Int {
        return filterSources.value.size + filterFolders.value.size + filterTypes.value.size
    }

    /** True when any filter dimension or a non-blank query is set. */
    fun isFiltering(): Boolean {
        return query.value.isNotBlank() || activeFilterCount() > 0
    }
}

/**
 * State of an in-flight drag reorder. The root-level long-press gesture (MainScreen)
 * calls [probe], [moved] and [finish]; the codes page installs their implementations
 * (it owns the list) plus [slotOffset] and [containerTopInRoot] for the overlay.
 */
class DragVisualState {
    var activeKey by mutableStateOf<String?>(null)

    /** Accumulated finger movement relative to the grab point, in list coordinates. */
    var dy by mutableFloatStateOf(0f)

    /** The dragged item's slot offset at grab time (list coordinates). */
    var baseOffset by mutableFloatStateOf(0f)

    /**
     * Finger Y in list coordinates, kept between pointer events so the auto-scroll
     * loop keeps swapping rows while the finger rests in an edge zone. -1 when idle.
     */
    var lastFingerY by mutableFloatStateOf(-1f)

    /** Entry being dragged, for the floating overlay card. */
    var overlayEntry by mutableStateOf<TotpEntry?>(null)

    /** The list container's top edge in root coordinates (overlay placement). */
    var containerTopInRoot by mutableFloatStateOf(0f)

    /**
     * Top padding of the dragged item's list wrapper (4dp for the first row, else 0).
     * The overlay must mirror it or the handover after the fly-back jumps vertically.
     */
    var overlayTopPad by mutableStateOf(0.dp)

    /**
     * Card offset relative to its final slot at release time; the in-list card springs
     * from here back to 0 to match where the overlay card was when it vanished.
     */
    var releaseOffset by mutableFloatStateOf(0f)

    /**
     * True between finger-up and the overlay card finishing its fly-back into the slot.
     * The overlay stays visible (and topmost) through the flight; [settled] hands the
     * card over to the in-list twin, which is already in place by then.
     */
    var settling by mutableStateOf(false)

    /** Fly-back progress 0→1; drives the floating card's scale/shadow blend-down. */
    var settleProgress by mutableFloatStateOf(0f)

    /** Called by the overlay when its fly-back animation completes. */
    fun settled() {
        settling = false
        activeKey = null
        overlayEntry = null
    }

    /**
     * FAB animation phase: true from drag start, false the moment the finger lifts —
     * the pop-back starts at release, NOT when the fly-back finishes. Interaction
     * locking uses [settling] / [activeKey] separately and still ends at the handover.
     */
    var fabGone by mutableStateOf(false)

    // Installed by CodesPage; invoked from the root-level gesture in MainScreen.
    var probe: (x: Float, y: Float) -> Boolean = { _, _ -> false }
    var moved: (dy: Float, y: Float) -> Unit = { _, _ -> }
    var finish: () -> Unit = {}

    /** Live slot offset of the dragged item in list coordinates (set by CodesPage). */
    var slotOffset: () -> Float = { 0f }
}

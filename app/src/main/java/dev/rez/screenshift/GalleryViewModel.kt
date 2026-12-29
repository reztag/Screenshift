package dev.rez.screenshift

import android.app.Application
import android.content.IntentSender
import android.net.Uri
import kotlinx.serialization.json.Json
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

private const val SELECTION_LIMIT = 2000
internal const val SELECTION_LIMIT_MESSAGE = "Android allows up to 2,000 items per request."

data class TrashOutcome(val moved: Int, val requested: Int)
data class MoveOutcome(val moved: Int, val destinations: List<String>, val skipped: Int)

data class GalleryState(
    val access: Access = Access.Denied,
    val loading: Boolean = true,
    val hasSavedRoot: Boolean = false,
    val root: Root? = null,
    val picking: Boolean = false,
    val choices: List<Choice> = emptyList(),
    val items: List<Shot> = emptyList(),
    val selected: Set<String> = emptySet(),
    val destinationOpen: Boolean = false,
    val plan: Plan? = null,
    val awaiting: Boolean = false,
    val activity: String? = null,
    val org: Org = Org(),
    val filter: String? = null,
    val editing: List<Shot> = emptyList(),
    val trashBatch: List<Shot> = emptyList(),
    val trashOutcome: TrashOutcome? = null,
    val restoring: Restore? = null,
    val progress: Pair<Int, Int>? = null,
    val message: String? = null,
    val moveOutcome: MoveOutcome? = null
) {
    val busy get() = activity != null || awaiting
}

class GalleryViewModel(app: Application) : AndroidViewModel(app) {
    private val store by lazy { (app as ScreenshiftApp).store }
    private var loaded: Root? = null
    private var index = emptyMap<String, Shot>()
    val requests = kotlinx.coroutines.channels.Channel<String>(kotlinx.coroutines.channels.Channel.BUFFERED)
    private val repo = MediaRepository(app)
    private val data = MutableStateFlow(GalleryState())
    val state = data.asStateFlow()
    private val current get() = data.value
    private var scan: Job? = null
    private var watch: Job? = null

    @OptIn(FlowPreview::class)
    fun resume() {
        val access = getApplication<Application>().access()
        if (access != current.access) {
            scan?.cancel()
            watch?.cancel()
            watch = null
            loaded = null
            val old = current
            data.value = GalleryState(access = access, loading = access != Access.Denied,
                activity = old.activity, message = if (old.awaiting) "Photo access changed. Move cancelled." else null)
        }
        if (access == Access.Denied) {
            scan?.cancel()
            scan = viewModelScope.launch {
                val returning = runCatching { withContext(Dispatchers.IO) { repo.savedRoot() != null } }.getOrDefault(false)
                data.update { it.copy(loading = false, hasSavedRoot = returning) }
            }
            return
        }
        if (watch == null) {
            watch = viewModelScope.launch {
                repo.changes.debounce(650).catch { }.collect { refresh() }
            }
        }
        refresh()
    }

    fun pause() {
        watch?.cancel()
        watch = null
    }

    fun refresh(pick: Boolean = current.picking) {
        if (current.busy || current.access == Access.Denied || current.plan != null) return
        scan?.cancel()
        data.update { it.copy(loading = true, picking = pick) }
        scan = viewModelScope.launch {
            try {
                val root = current.root ?: repo.savedRoot()
                val choosing = pick || root == null
                val choices = if (choosing) withContext(Dispatchers.IO) { repo.discover() } else emptyList()
                val snapshot = if (!choosing) withContext(Dispatchers.IO) {
                    val items = repo.list(root)
                    items to items.associateBy(Shot::key)
                } else null
                val metadata = if (!choosing && root != loaded) store.load(root) else null
                ensureActive()
                if (metadata != null) loaded = root
                if (snapshot != null) index = snapshot.second
                val keys = index.keys
                data.update {
                    val selected = it.selected.intersect(keys)
                    it.copy(org = metadata ?: it.org, root = root, picking = choosing, choices = choices,
                        items = snapshot?.first ?: it.items,
                        selected = selected, loading = false,
                        destinationOpen = it.destinationOpen && selected.isNotEmpty())
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                data.update { it.copy(loading = false, picking = pick || it.root == null,
                    message = "Couldn’t read this folder. Check photo access or choose another folder.") }
            }
        }
    }

    private fun work(label: String, block: suspend () -> Unit) {
        if (current.busy) return
        scan?.cancel()
        data.update { it.copy(activity = label, loading = false) }
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                data.update { it.copy(message = "Couldn’t complete the action (${e.javaClass.simpleName}). Check access and retry.",
                    plan = null, awaiting = false, destinationOpen = false, trashBatch = emptyList()) }
            } finally {
                data.update { it.copy(activity = null, progress = null) }
                if (current.plan == null) refresh()
            }
        }
    }

    fun choose(root: Root) = work("Opening folder…") {
        val metadata = store.load(root)
        repo.choose(root)
        loaded = root
        index = emptyMap()
        data.update { GalleryState(root = root, org = metadata, access = it.access, activity = it.activity) }
    }

    fun select(shot: Shot) {
        data.update {
            when {
                shot.key in it.selected -> it.copy(selected = it.selected - shot.key)
                it.selected.size >= SELECTION_LIMIT -> it.copy(message = SELECTION_LIMIT_MESSAGE)
                else -> it.copy(selected = it.selected + shot.key)
            }
        }
    }

    fun deselect(shot: Shot) = data.update { it.copy(selected = it.selected - shot.key) }

    fun selectRange(original: Set<String>, items: List<Shot>, range: IntProgression, adding: Boolean): Boolean {
        val next = original.filterTo(linkedSetOf()) { it in index }
        var limited = false
        for (i in range) {
            val key = items[i].key
            if (!adding) {
                if (next.remove(key) && next.isEmpty()) break
            } else if (key in index && key !in next) {
                if (next.size >= SELECTION_LIMIT) {
                    limited = true
                    break
                }
                next.add(key)
            }
        }
        data.update { it.copy(selected = next) }
        return limited
    }

    fun clear() = data.update { it.copy(selected = emptySet()) }
    fun dismissMessage() = data.update { it.copy(message = null) }
    fun dismissMoveOutcome() = data.update { it.copy(moveOutcome = null) }
    fun dismissTrashOutcome() = data.update { it.copy(trashOutcome = null) }
    fun destinations(open: Boolean) = data.update { it.copy(destinationOpen = open && it.selected.isNotEmpty(), plan = null) }

    fun prepare(target: String) {
        val s = current
        val root = s.root ?: return
        work("Checking filenames…") {
            val plan = withContext(Dispatchers.IO) {
                repo.plan(root, target, s.items.filter { it.key in s.selected })
            }
            data.update { it.copy(plan = plan, destinationOpen = false) }
        }
    }

    fun authorize(launch: (IntentSender) -> Unit) {
        val plan = current.plan ?: return
        if (plan.ready.isEmpty()) return
        work("Requesting access…") {
            val sender = withContext(Dispatchers.IO) { repo.permissionRequest(plan) }
            if (current.plan === plan) {
                data.update { it.copy(awaiting = true) }
                launch(sender)
            }
        }
    }

    fun onAuthorization(granted: Boolean) {
        val plan = current.plan ?: return
        if (!current.awaiting) return
        data.update { it.copy(awaiting = false, plan = null) }
        if (!granted) {
            data.update { it.copy(message = "Move cancelled. No files changed.") }
            refresh()
            return
        }
        work("Moving…") {
            val checks = withContext(Dispatchers.IO) {
                plan.ready.mapIndexed { index, shot ->
                    ensureActive()
                    data.update { it.copy(progress = index to plan.ready.size) }
                    val result = repo.move(plan.copy(target = plan.destinations[shot.key] ?: plan.target), shot)
                    data.update { it.copy(progress = (index + 1) to plan.ready.size) }
                    shot.key to result
                }
            }
            val moved = checks.mapNotNull { (key, result) -> result.moved?.let { key to it } }.toMap()
            if (current.access == Access.Full) {
                index = index + moved
                val movedAt = System.currentTimeMillis()
                change { org ->
                    val updated = org.copy(moves = org.moves - moved.keys,
                        identities = org.identities + moved.filterKeys { it in org.identities },
                        folders = org.folders + moved.values.map { it.path }.filter { it != plan.root.path },
                        collectionActivity = org.collectionActivity + moved.values.associate { it.path to movedAt })
                    if (plan.renameFrom != null && plan.conflicts.isEmpty() && moved.size == plan.ready.size)
                        updated.renamed(plan.renameFrom, plan.target, plan.root) else updated
                }
            }
            val issue = checks.firstOrNull { it.second.moved == null }?.second?.warning
                ?: checks.firstNotNullOfOrNull { it.second.warning }
            val unverified = checks.size - moved.size
            val warning = if (unverified > 1) "Couldn’t verify $unverified screenshots. ${issue.orEmpty()}".trimEnd()
                else issue
            data.update {
                it.copy(selected = if (it.access == Access.Full) emptySet() else it.selected,
                    moveOutcome = if (warning == null && moved.isNotEmpty())
                        MoveOutcome(moved.size, moved.values.map(Shot::path).distinct(), plan.conflicts.size)
                    else null,
                    message = if (warning != null && moved.isNotEmpty())
                        "Moved ${moved.size} of ${checks.size}. $warning" else warning ?: it.message)
            }
        }
    }

    fun change(transform: (Org) -> Org) {
        val root = current.root ?: return
        if (loaded != root) return
        val before = current.org
        val changed = transform(before)
        if (changed == before) return
        val next = if (changed.tags === before.tags && changed.notes === before.notes &&
            changed.trash === before.trash && changed.moves === before.moves) changed
        else changed.withIdentities(index)
        data.update { it.copy(org = next) }
        store.save(root, next) { notifyUser("Storage error. Your latest changes may not be saved.") }
    }

    fun notifyUser(text: String) = data.update { it.copy(message = text) }
    fun columns(n: Int) = change { it.copy(columns = n.coerceIn(3, 6)) }
    fun editTags(items: List<Shot>) {
        if (items.isNotEmpty() && current.access != Access.Full) return notifyUser("Allow all photos to edit tags.")
        data.update { it.copy(editing = items) }
    }
    fun browse(filter: String) = data.update { it.copy(filter = filter) }
    fun consumeFilter() = data.update { it.copy(filter = null) }

    fun mark(items: List<Shot>, marked: Boolean) {
        val keys = items.mapTo(hashSetOf()) { it.key }
        change {
            if (marked) it.copy(trash = it.trash + keys, moves = it.moves - keys)
            else it.copy(trash = it.trash - keys)
        }
    }

    fun renameFolder(path: String, target: String) {
        val root = current.root ?: return
        if (current.access != Access.Full || !root.allows(path) || path == root.path || !root.allows(target)) return
        val images = current.items.filter { it.path == path }
        if (images.isEmpty()) {
            change { it.renamed(path, target, root) }
            return
        }
        if (images.size > 2000) return notifyUser("Move some images in smaller groups first. Android allows 2,000 per request.")
        work("Checking collection…") {
            val plan = withContext(Dispatchers.IO) { repo.plan(root, target, images) }
            data.update { it.copy(plan = plan.copy(renameFrom = path)) }
        }
    }

    private fun queued(keys: Collection<String>): List<Shot> = keys.mapNotNull { key ->
        index[key]?.takeIf { item -> current.org.identities[key]?.matchesSource(item) == true }
    }.take(2000)

    fun applyMoves(keys: List<String>) {
        val root = current.root ?: return
        val moves = current.org.moves
        val items = queued(keys.filter { it in moves && it !in current.org.trash })
        if (items.isEmpty() || items.size != keys.size)
            return notifyUser("The queued images changed or are unavailable. Review the queue again.")
        work("Checking destinations…") {
            val plans = withContext(Dispatchers.IO) {
                items.groupBy { moves.getValue(it.key) }.map { (path, shots) -> repo.plan(root, path, shots) }
            }
            val plan = plans.first().copy(ready = plans.flatMap { it.ready }, conflicts = plans.flatMap { it.conflicts },
                alreadyHere = plans.sumOf { it.alreadyHere }, destinations = moves)
            data.update { it.copy(plan = plan) }
        }
    }

    fun confirmTrash(keys: Set<String>) {
        val batch = queued(keys.intersect(current.org.trash))
        if (batch.size != keys.size) return notifyUser("Some screenshots changed. Review the selection again.")
        if (batch.isEmpty() || current.access != Access.Full)
            return notifyUser("Check full photo access. Changed or unavailable files must be selected again.")
        data.update { it.copy(trashBatch = batch) }
    }

    fun trash(launch: (IntentSender) -> Unit) {
        val batch = current.trashBatch
        work("Checking images…") {
            val sender = withContext(Dispatchers.IO) { repo.trashRequest(batch) }
            data.update { it.copy(awaiting = true) }
            launch(sender)
        }
    }

    fun trashResult(ok: Boolean) {
        val batch = current.trashBatch
        data.update { it.copy(trashBatch = emptyList(), awaiting = false) }
        if (!ok || batch.isEmpty()) return
        work("Verifying trash…") {
            val verified = withContext(Dispatchers.IO) { repo.trashed(batch) }
            change { it.copy(trash = it.trash - verified, moves = it.moves - verified) }
            data.update { it.copy(trashOutcome = TrashOutcome(verified.size, batch.size)) }
        }
    }

    fun backup() { requests.trySend("backup") }
    fun restore() { requests.trySend("restore") }
    fun export(uri: Uri) {
        val root = current.root ?: return
        val org = current.org
        work("Saving metadata…") {
            withContext(Dispatchers.IO) {
                checkNotNull(getApplication<Application>().contentResolver.openOutputStream(uri, "wt"))
                    .bufferedWriter().use { it.write(Json.encodeToString(archive(root, org))) }
            }
            notifyUser("Saved tags, notes, folders, pins and settings. The backup contains no image files.")
        }
    }

    fun importBackup(uri: Uri) {
        val root = current.root ?: return
        val s = current
        work("Matching screenshots…") {
            val restore = withContext(Dispatchers.IO) {
                val bytes = checkNotNull(getApplication<Application>().contentResolver.openInputStream(uri)).use {
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(16384)
                    while (true) {
                        val n = it.read(buffer)
                        if (n < 0) break
                        require(out.size() + n <= 16 * 1024 * 1024)
                        out.write(buffer, 0, n)
                    }
                    out.toByteArray()
                }
                restoreArchive(Json.decodeFromString<Archive>(bytes.decodeToString()), root, s.org, s.items)
            }
            data.update { it.copy(restoring = restore) }
        }
    }
    fun finishRestore(org: Org?) {
        if (org != null) change { org }
        data.update { it.copy(restoring = null) }
    }
}

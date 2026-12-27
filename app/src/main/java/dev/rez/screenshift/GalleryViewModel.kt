package dev.rez.screenshift

import android.app.Application
import android.content.IntentSender
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

data class GalleryState(
    val access: Access = Access.Denied,
    val loading: Boolean = true,
    val root: Root? = null,
    val picking: Boolean = false,
    val choices: List<Choice> = emptyList(),
    val items: List<Shot> = emptyList(),
    val selected: Set<String> = emptySet(),
    val destinationOpen: Boolean = false,
    val plan: Plan? = null,
    val awaiting: Boolean = false,
    val activity: String? = null,
    val report: Report? = null,
    val showingReport: Boolean = false,
    val message: String? = null
) {
    val busy get() = activity != null || awaiting
}

class GalleryViewModel(app: Application) : AndroidViewModel(app) {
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
            val old = current
            data.value = GalleryState(access = access, loading = access != Access.Denied,
                activity = old.activity, message = if (old.awaiting) "Photo access changed. Move cancelled." else null)
        }
        if (access == Access.Denied) {
            data.update { it.copy(loading = false) }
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
                val report = if (current.access == Access.Full) current.report ?: withContext(Dispatchers.IO) {
                    runCatching { repo.lastReport() }.getOrNull()
                } else null
                val choices = if (choosing) withContext(Dispatchers.IO) { repo.discover() } else emptyList()
                val items = if (!choosing) withContext(Dispatchers.IO) { repo.list(root) } else current.items
                val keys = items.mapTo(hashSetOf()) { it.key }
                data.update {
                    val selected = it.selected.intersect(keys)
                    it.copy(root = root, picking = choosing, choices = choices, items = items,
                        selected = selected, loading = false, report = report,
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
                    plan = null, awaiting = false, destinationOpen = false) }
            } finally {
                data.update { it.copy(activity = null) }
                if (current.plan == null) refresh()
            }
        }
    }

    fun choose(root: Root) = work("Opening folder…") {
        repo.choose(root)
        data.update { it.copy(root = root, picking = false, items = emptyList(), selected = emptySet()) }
    }

    fun select(shot: Shot) {
        data.update {
            when {
                shot.key in it.selected -> it.copy(selected = it.selected - shot.key)
                it.selected.size >= 2000 -> it.copy(message = "Android allows up to 2,000 items per request.")
                else -> it.copy(selected = it.selected + shot.key)
            }
        }
    }

    fun clear() = data.update { it.copy(selected = emptySet()) }
    fun dismissMessage() = data.update { it.copy(message = null) }
    fun showReport(open: Boolean) = data.update { it.copy(showingReport = open) }
    fun destinations(open: Boolean) = data.update { it.copy(destinationOpen = open, plan = null) }

    fun prepare(target: String, checksum: Boolean) {
        val s = current
        val root = s.root ?: return
        work("Checking filenames…") {
            val plan = withContext(Dispatchers.IO) {
                repo.plan(root, target, s.items.filter { it.key in s.selected }, checksum)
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
            val checks = mutableListOf<Comparison>()
            withContext(Dispatchers.IO) {
                for ((index, shot) in plan.ready.withIndex()) {
                    ensureActive()
                    data.update { it.copy(activity = "Moving ${index + 1} of ${plan.ready.size}") }
                    checks += repo.move(plan, shot)
                }
            }
            val report = Report(System.currentTimeMillis(), checks, plan.conflicts.size + plan.alreadyHere)
            val saved = withContext(Dispatchers.IO) { runCatching { repo.save(report) }.isSuccess }
            if (current.access == Access.Full) {
                data.update { it.copy(selected = emptySet(), showingReport = true, report = report,
                    message = if (saved) null else "This report could not be saved for later.") }
            }
        }
    }
}

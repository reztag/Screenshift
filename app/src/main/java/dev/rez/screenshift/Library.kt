package dev.rez.screenshift

import kotlinx.serialization.Serializable

@Serializable
data class Root(val volume: String, val path: String) {
    init {
        require(volume.isNotBlank() && supported(path))
    }

    fun contains(shot: Shot) = shot.volume == volume && shot.path.startsWith(path)
    fun allows(target: String) = target.startsWith(path) && supported(target) &&
        target.removePrefix(path).trimEnd('/').indexOf('/') < 0

    fun label(folder: String) = if (folder == path) "Unsorted" else folder.removePrefix(path).trimEnd('/')

    companion object {
        fun supported(path: String): Boolean {
            if (!path.endsWith('/')) return false
            val parts = path.dropLast(1).split('/')
            return parts.size >= 2 && parts.first() in listOf("Pictures", "DCIM") &&
                parts.all { it.isNotBlank() && !it.startsWith('.') && '\\' !in it }
        }
    }
}

fun validName(name: String) = name.isNotBlank() && name == name.trim() &&
    !name.startsWith('.') && !name.endsWith('.') && name.toByteArray().size <= 255 &&
    name.none { it.isISOControl() || it in "\\/:*?\"<>|" }

data class Choice(val root: Root, val count: Int, val suggested: Boolean)

fun choices(paths: Map<Root, Int>): List<Choice> {
    val totals = mutableMapOf<Root, Int>()
    for ((folder, count) in paths) {
        var path = folder.path
        while (Root.supported(path)) {
            val candidate = folder.copy(path = path)
            totals[candidate] = totals.getOrDefault(candidate, 0) + count
            path = path.dropLast(1).substringBeforeLast('/') + "/"
        }
    }
    return totals.map { (root, count) ->
        val name = root.path.dropLast(1).substringAfterLast('/').lowercase()
        Choice(root, count, name.replace(" ", "") in setOf("screenshot", "screenshots", "截屏", "截图"))
    }.sortedWith(compareByDescending<Choice> { it.suggested }.thenByDescending { it.count }.thenBy { it.root.path })
}

@Serializable
data class Shot(
    val volume: String, val id: Long, val path: String, val name: String,
    val taken: Long?, val added: Long?, val modified: Long?, val generation: Long?,
    val bytes: Long?, val width: Int?, val height: Int?
) {
    val time get() = taken?.takeIf { it > 0 } ?: ((modified ?: 0L) * 1000)
    val key get() = "$volume/$id"

    fun matchesSource(other: Shot?) = other == this
}

val latestFirst = compareByDescending<Shot> { it.time }.thenByDescending { it.id }

data class Plan(
    val root: Root, val target: String, val ready: List<Shot>,
    val conflicts: List<Shot>, val alreadyHere: Int, val checksum: Boolean,
    val destinations: Map<String, String> = emptyMap(), val renameFrom: String? = null
)

fun planMove(root: Root, target: String, selected: List<Shot>, occupied: Collection<String>, hash: Boolean): Plan {
    require(root.allows(target) && selected.isNotEmpty() && selected.all(root::contains))
    require(selected.distinctBy { it.key }.size == selected.size)
    val moving = selected.filter { it.path != target }
    val names = occupied.mapTo(hashSetOf()) { it.lowercase() }
    val counts = moving.groupingBy { it.name.lowercase() }.eachCount()
    val (conflicts, ready) = moving.partition {
        val name = it.name.lowercase()
        name in names || counts.getValue(name) > 1
    }
    return Plan(root, target, ready, conflicts, selected.size - moving.size, hash && selected.size == 1)
}

@Serializable
data class Comparison(
    val before: Shot, val after: Shot?, val target: String,
    val beforeHash: String? = null, val afterHash: String? = null, val issue: String? = null
) {
    val moved get() = after != null && after.key == before.key && after.path == target && after.name == before.name
    val datesChanged get() = after != null && (after.taken != before.taken ||
        after.added != before.added || after.modified != before.modified)
    val contentWarning get() = after != null && (after.bytes != before.bytes ||
        after.width != before.width || after.height != before.height ||
        (beforeHash != null && beforeHash != afterHash))
}

@Serializable
data class Report(val created: Long, val items: List<Comparison>, val skipped: Int)

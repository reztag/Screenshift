package dev.rez.screenshift

import kotlinx.serialization.Serializable

@Serializable
enum class ReviewMode(val title: String) {
    Shuffle("Shuffle unsorted"),
    Newest("Newest first"),
    Oldest("Oldest first"),
    Selected("Review selected")
}

@Serializable
data class ReviewUndo(
    val index: Int,
    val previousMove: String? = null,
    val wasMarked: Boolean = false,
    val queuedMove: String? = null,
    val marked: Boolean = false
)

@Serializable
data class ReviewState(
    val mode: ReviewMode? = null,
    val queue: List<String> = emptyList(),
    val cursor: Int = 0,
    val undo: ReviewUndo? = null,
    val active: Boolean = false
) {
    fun include(items: List<Shot>): ReviewState {
        val order = mode ?: return this
        if (order == ReviewMode.Selected) return this
        val existing = queue.toHashSet()
        val additions = items.filter { it.key !in existing }
        return if (additions.isEmpty()) this else copy(queue = queue + ordered(order, additions))
    }

    companion object {
        fun start(mode: ReviewMode, items: List<Shot>) =
            ReviewState(mode = mode, queue = ordered(mode, items), active = true)

        fun selected(items: List<Shot>) = start(ReviewMode.Selected, items)

        private fun ordered(mode: ReviewMode, items: List<Shot>): List<String> = when (mode) {
            ReviewMode.Shuffle -> items.shuffled()
            ReviewMode.Oldest -> items.sortedWith(compareBy<Shot> { it.time }.thenBy { it.id })
            ReviewMode.Newest, ReviewMode.Selected -> items.sortedWith(latestFirst)
        }.map { it.key }
    }
}

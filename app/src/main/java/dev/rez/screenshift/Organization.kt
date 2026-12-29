package dev.rez.screenshift

import android.app.Application
import androidx.room.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

@Serializable
data class Org(
    val columns: Int = 4,
    val hue: Int? = null,
    val black: Boolean = false,
    // Read snapshots from earlier builds cleanly.
    private val floatingTabs: Boolean = false,
    private val reviewBarGrid: Boolean = false,
    val notes: Map<String, List<PhotoNote>> = emptyMap(),
    val tags: Map<String, Set<String>> = emptyMap(),
    val tagColors: Map<String, Int> = emptyMap(),
    val recent: List<String> = emptyList(),
    val pins: List<String> = emptyList(),
    val folders: Set<String> = emptySet(),
    val trash: Set<String> = emptySet(),
    val moves: Map<String, String> = emptyMap(),
    val review: ReviewState = ReviewState(),
    val identities: Map<String, Shot> = emptyMap(),
    val collectionActivity: Map<String, Long> = emptyMap()
)

@Entity
data class Snapshot(@PrimaryKey val folder: String, val payload: ByteArray)

@Dao
interface Metadata {
    @Query("SELECT * FROM Snapshot WHERE folder = :folder")
    suspend fun get(folder: String): Snapshot?
    @Upsert suspend fun save(row: Snapshot)
}

@Database(entities = [Snapshot::class], version = 1, exportSchema = false)
abstract class OrganizerDatabase : RoomDatabase() {
    abstract fun metadata(): Metadata
}

// Serialize writes and reads even across fast root changes or Activity recreation.
// One compressed record per library keeps the review cursor and decisions atomic.
class OrganizationStore(app: Application) {
    private val dao = Room.databaseBuilder(app, OrganizerDatabase::class.java, "organizer.db").build().metadata()
    private val tasks = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    init { scope.launch { for (task in tasks) task() } }

    private fun id(root: Root) = root.volume + "/" + root.path

    suspend fun load(root: Root): Org {
        val reply = CompletableDeferred<Org>()
        tasks.send {
            try {
                val row = dao.get(id(root))
                reply.complete(if (row == null) Org() else GZIPInputStream(row.payload.inputStream())
                    .bufferedReader().use { Json.decodeFromString<Org>(it.readText()) })
            } catch (e: Exception) { reply.completeExceptionally(e) }
        }
        return reply.await()
    }

    fun save(root: Root, org: Org, failure: () -> Unit) {
        tasks.trySend {
            try {
                val bytes = ByteArrayOutputStream()
                GZIPOutputStream(bytes).bufferedWriter().use { it.write(Json.encodeToString(org)) }
                dao.save(Snapshot(id(root), bytes.toByteArray()))
            } catch (_: Exception) { failure() }
        }
    }
}

fun Org.withIdentities(index: Map<String, Shot>): Org {
    val needed = tags.keys + notes.keys + trash + moves.keys
    if (needed == identities.keys) return this
    return copy(identities = needed.mapNotNull { key ->
        (identities[key] ?: index[key])?.let { key to it }
    }.toMap())
}

fun Org.renamed(old: String, target: String, root: Root): Org {
    val replacement = target.takeUnless { it == root.path }
    val activity = collectionActivity - old
    val lastUsed = collectionActivity[old]
    return copy(
        pins = pins.mapNotNull { if (it == old) replacement else it }.distinct(),
        folders = (folders - old) + listOfNotNull(replacement),
        moves = moves.mapValues { if (it.value == old) target else it.value },
        collectionActivity = if (replacement != null && lastUsed != null && replacement !in activity)
            activity + (replacement to lastUsed) else activity
    )
}

@Serializable
data class Archive(
    val root: Root, val columns: Int, val pins: List<String>, val folders: Set<String>,
    val tagColors: Map<String, Int>, val tagged: List<Tagged>, val version: Int = 1,
    val hue: Int? = null, val black: Boolean = false, private val floatingTabs: Boolean = false
)
@Serializable
data class PhotoNote(val x: Float, val y: Float, val text: String)
@Serializable
data class Tagged(val shot: Shot, val labels: Set<String>, val notes: List<PhotoNote> = emptyList())
data class Ambiguous(val labels: Set<String>, val candidates: List<Shot>, val notes: List<PhotoNote>)
data class Restore(val merged: Org, val choices: List<Ambiguous>, val missing: Int, val matched: Int)

fun archive(root: Root, org: Org) = Archive(root, org.columns, org.pins, org.folders, org.tagColors,
    (org.tags.keys + org.notes.keys).mapNotNull { key ->
        org.identities[key]?.let { Tagged(it, org.tags[key].orEmpty(), org.notes[key].orEmpty()) }
    }, hue = org.hue, black = org.black)

fun restoreArchive(file: Archive, root: Root, org: Org, items: List<Shot>): Restore {
    require(file.version == 1 && file.columns in 3..6)
    fun folder(path: String): String {
        require(path.startsWith(file.root.path) && path != file.root.path && Root.supported(path))
        val name = path.removePrefix(file.root.path).removeSuffix("/")
        require(name.split('/').all(::validName))
        return root.path + name + "/"
    }
    val byName = items.groupBy { it.name to it.bytes }
    val result = org.tags.toMutableMap()
    val mergedNotes = org.notes.toMutableMap()
    val uncertain = mutableListOf<Ambiguous>()
    var missing = 0
    var matched = 0
    for ((source, tags, notes) in file.tagged) {
        require(notes.all { it.x in 0f..1f && it.y in 0f..1f && it.text.isNotBlank() && it.text.length <= 2000 })
        val options = byName[source.name to source.bytes].orEmpty()
        val same = options.filter { it.time == source.time && it.path.removePrefix(root.path) ==
            source.path.removePrefix(file.root.path) }
        val match = same.singleOrNull() ?: options.singleOrNull()?.takeIf { it.time > 0 && it.time == source.time }
        when {
            match != null -> {
                if (tags.isNotEmpty()) result[match.key] = result[match.key].orEmpty() + tags
                if (notes.isNotEmpty()) mergedNotes[match.key] = (mergedNotes[match.key].orEmpty() + notes).distinct()
                matched++
            }
            options.isEmpty() -> missing++
            else -> uncertain.add(Ambiguous(tags, options, notes))
        }
    }
    return Restore(org.copy(tags = result, tagColors = file.tagColors + org.tagColors,
        hue = file.hue?.coerceIn(0,359), black = file.black,
        notes = mergedNotes,
        columns = file.columns, pins = (file.pins.map(::folder) + org.pins).distinct().take(5),
        folders = org.folders + file.folders.map(::folder)), uncertain, missing, matched)
}

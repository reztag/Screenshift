package dev.rez.screenshift

import android.Manifest.permission.*
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.database.ContentObserver
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns as C
import androidx.datastore.core.DataMigration
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import java.security.MessageDigest

enum class Access { Denied, Selected, Full }

fun readPermissions() = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(READ_MEDIA_IMAGES, READ_MEDIA_VISUAL_USER_SELECTED)
    Build.VERSION.SDK_INT >= 33 -> arrayOf(READ_MEDIA_IMAGES)
    else -> arrayOf(READ_EXTERNAL_STORAGE)
}

fun Context.access(): Access = when {
    checkSelfPermission(readPermissions().first()) == PERMISSION_GRANTED -> Access.Full
    Build.VERSION.SDK_INT >= 34 &&
        checkSelfPermission(READ_MEDIA_VISUAL_USER_SELECTED) == PERMISSION_GRANTED -> Access.Selected
    else -> Access.Denied
}

private val Context.store by preferencesDataStore("screenshift", produceMigrations = {
    listOf(object : DataMigration<Preferences> {
        private val obsoleteKey = stringPreferencesKey("lastMove")

        override suspend fun shouldMigrate(currentData: Preferences) = obsoleteKey in currentData

        override suspend fun migrate(currentData: Preferences): Preferences =
            currentData.toMutablePreferences().apply { remove(obsoleteKey) }

        override suspend fun cleanUp() = Unit
    })
})
private val rootKey = stringPreferencesKey("root")
private fun images(volume: String) = MediaStore.Images.Media.getContentUri(volume)
val Shot.uri: Uri get() = ContentUris.withAppendedId(images(volume), id)

class MediaRepository(private val context: Context) {
    private val resolver = context.contentResolver
    private val columns = arrayOf(C._ID, C.RELATIVE_PATH, C.DISPLAY_NAME, C.DATE_TAKEN,
        C.DATE_ADDED, C.DATE_MODIFIED, C.GENERATION_MODIFIED, C.SIZE, C.WIDTH, C.HEIGHT)

    suspend fun savedRoot(): Root? = context.store.data.first()[rootKey]?.let { Json.decodeFromString<Root>(it) }
    suspend fun choose(root: Root) {
        context.store.edit { it[rootKey] = Json.encodeToString(root) }
    }

    val changes = callbackFlow {
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) { trySend(Unit) }
        }
        resolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer)
        awaitClose { resolver.unregisterContentObserver(observer) }
    }

    private fun query(uri: Uri, projection: Array<String>, where: String? = null, args: Array<String>? = null) =
        checkNotNull(resolver.query(uri, projection, where, args, null)) { "Android could not read the media index." }

    fun discover(): List<Choice> {
        val counts = mutableMapOf<Root, Int>()
        for (volume in MediaStore.getExternalVolumeNames(context)) {
            query(images(volume), arrayOf(C.RELATIVE_PATH)).use { rows ->
                while (rows.moveToNext()) {
                    val path = rows.getString(0) ?: continue
                    if (Root.supported(path)) {
                        val root = Root(volume, path)
                        counts[root] = counts.getOrDefault(root, 0) + 1
                    }
                }
            }
        }
        return choices(counts)
    }

    private fun Cursor.number(i: Int) = if (isNull(i)) null else getLong(i)
    private fun Cursor.shot(volume: String) = Shot(volume, getLong(0), getString(1), getString(2),
        number(3), number(4), number(5), number(6), number(7), number(8)?.toInt(), number(9)?.toInt())

    fun list(root: Root): List<Shot> {
        check(root.volume in MediaStore.getExternalVolumeNames(context)) { "Storage is disconnected." }
        val result = mutableListOf<Shot>()
        query(images(root.volume), columns, "${C.RELATIVE_PATH} LIKE ?", arrayOf(root.path + "%")).use { rows ->
            while (rows.moveToNext()) {
                // LIKE can match extra rows for folder names containing _ or %.
                if (rows.getString(1)?.startsWith(root.path) == true && !rows.isNull(2)) {
                    result += rows.shot(root.volume)
                }
            }
        }
        return result.sortedWith(latestFirst)
    }

    private fun read(item: Shot) = query(item.uri, columns).use {
        if (it.moveToFirst() && !it.isNull(1) && !it.isNull(2)) it.shot(item.volume) else null
    }

    fun plan(root: Root, target: String, selected: List<Shot>, hash: Boolean): Plan {
        check(context.access() == Access.Full) { "Allow all photos to check for duplicate filenames." }
        require(root.allows(target))
        val occupied = mutableSetOf<String>()
        query(images(root.volume), arrayOf(C.DISPLAY_NAME), "${C.RELATIVE_PATH} = ?", arrayOf(target)).use {
            while (it.moveToNext()) it.getString(0)?.let(occupied::add)
        }
        return planMove(root, target, selected, occupied, hash)
    }

    fun permissionRequest(plan: Plan) =
        MediaStore.createWriteRequest(resolver, plan.ready.map { it.uri }).intentSender

    fun trashRequest(items: List<Shot>): android.content.IntentSender {
        require(items.size in 1..2000 && context.access() == Access.Full)
        check(items.all { it.matchesSource(read(it)) })
        return MediaStore.createTrashRequest(resolver, items.map { it.uri }, true).intentSender
    }

    fun trashed(items: List<Shot>): Set<String> {
        val args = android.os.Bundle().apply {
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE)
        }
        return items.filter { item ->
            runCatching {
                resolver.query(item.uri, arrayOf(C.IS_TRASHED), args, null)?.use {
                    it.moveToFirst() && it.getInt(0) == 1
                } == true
            }.getOrDefault(false)
        }.mapTo(mutableSetOf()) { it.key }
    }

    private fun occupied(item: Shot, target: String): Boolean {
        val where = "${C.RELATIVE_PATH} = ? AND ${C.DISPLAY_NAME} = ?"
        return query(images(item.volume), arrayOf(C._ID), where, arrayOf(target, item.name)).use {
            it.moveToFirst()
        }
    }

    private fun sha256(item: Shot): String {
        val digest = MessageDigest.getInstance("SHA-256")
        checkNotNull(resolver.openInputStream(item.uri)).use { stream ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val length = stream.read(buffer)
                if (length < 0) break
                digest.update(buffer, 0, length)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    // Revalidate the original snapshot after Android's write prompt. Never retry with a copy.
    internal fun move(plan: Plan, item: Shot): MoveResult {
        require(plan.root.contains(item) && plan.root.allows(plan.target) && item.path != plan.target)
        var attempted = false
        var after: Shot? = null
        try {
            check(context.access() == Access.Full) { "Photo access changed." }
            check(item.matchesSource(read(item))) { "The original changed. Select it again." }
            val beforeHash = if (plan.checksum) sha256(item) else null
            check(!occupied(item, plan.target)) { "This name is already in the destination." }
            val values = ContentValues().apply { put(C.RELATIVE_PATH, plan.target) }
            attempted = true
            val updated = resolver.update(item.uri, values, null, null)
            after = read(item)
            val result = verifyMove(item, plan.target, after)
            val checksumMatches = if (beforeHash != null && result.moved != null) {
                beforeHash == sha256(result.moved)
            } else null
            val warning = when {
                checksumMatches == false -> "SHA-256 differs. Check the moved screenshot."
                updated != 1 -> "Android reported $updated updated rows. Check Gallery."
                else -> result.warning
            }
            return result.copy(warning = warning, checksumMatches = checksumMatches)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (attempted && after == null) after = runCatching { read(item) }.getOrNull()
            val moved = if (attempted) verifyMove(item, plan.target, after).moved else null
            val warning = when (e) {
                is SecurityException -> "Android denied access."
                is IllegalStateException -> e.message ?: "Could not complete the move. Check Gallery."
                else -> "Could not complete verification. Check Gallery."
            }
            return MoveResult(moved, warning)
        }
    }
}

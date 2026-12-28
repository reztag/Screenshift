package dev.rez.screenshift

import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class OrganizationTest {
    val root = Root("external_primary", "Pictures/Screenshots/")
    val a = Shot(root.volume, 1, root.path, "Old.png", 3000, 2, 3, 1, 234, 30, 60)
    val trip = root.path + "Travel/"
    val labels = setOf("ticket", "read later")
    val org = Org(columns = 6, tags = mapOf(a.key to labels), pins = listOf(trip), folders = setOf(trip),
        moves = mapOf(a.key to trip)).withIdentities(mapOf(a.key to a))

    @Test fun backupHandlesReindexAndDoesNotImportPendingActions() {
        val b = a.copy(id = 99)
        val file = Json.decodeFromString<Archive>(Json.encodeToString(archive(root,org)))
        val result = restoreArchive(file, root, Org(), listOf(b))
        assertEquals(labels, result.merged.tags[b.key])
        assertEquals(6, result.merged.columns)
        assertTrue(result.merged.moves.isEmpty())
        assertEquals(1, result.matched)
    }

    @Test fun notesSurviveOldTabPreferenceAndRepeatedRestoreWithoutTags() {
        val previous = Json.decodeFromString<Org>("""{"floatingTabs":true,"columns":5}""")
        val pins = listOf(PhotoNote(.25f, .85f, "Read this"))
        val annotated = previous.copy(notes = mapOf(a.key to pins)).withIdentities(mapOf(a.key to a))
        val file = Json.decodeFromString<Archive>(Json.encodeToString(archive(root, annotated)))
        val target = a.copy(id = 22)
        val once = restoreArchive(file, root, Org(), listOf(target)).merged
        val twice = restoreArchive(file, root, once, listOf(target)).merged
        assertEquals(pins, twice.notes[target.key])
        assertEquals(5, twice.columns)
        assertTrue(twice.tags.isEmpty())
    }

    @Test fun ambiguousNamesNeedConsent() {
        val file = archive(root,org)
        val result = restoreArchive(file, root, Org(), listOf(a.copy(id=5,path=trip),a.copy(id=4,path=trip)))
        assertEquals(2, result.choices.single().candidates.size)
        assertTrue(result.merged.tags.isEmpty())
        assertEquals(1, restoreArchive(file,root,Org(),emptyList()).missing)
    }

    @Test fun malformedBackupCannotEscapeFolder() {
        assertThrows(IllegalArgumentException::class.java) {
            restoreArchive(archive(root,org).copy(pins=listOf(root.path + "../")),root,Org(),emptyList())
        }
    }

    @Test fun renameAndReturnPreserveTags() {
        val new = root.path + "Train/"
        val renamed = org.renamed(trip,new,root)
        assertEquals(new, renamed.pins.single())
        assertEquals(new, renamed.moves[a.key])
        val back = renamed.renamed(new,root.path,root)
        assertTrue(back.pins.isEmpty())
        assertTrue(back.folders.isEmpty())
        assertEquals(org.tags, back.tags)
    }

    @Test fun passResumesWithoutRepeatsAndAddsNewShots() {
        val items = List(6000) { a.copy(id=it.toLong(), taken=it*1000L) }
        val pass = ReviewState.start(ReviewMode.Shuffle, items).copy(cursor=32)
        val saved = Json.decodeFromString<Org>(Json.encodeToString(org.copy(review=pass)))
        val more = saved.review.include(items + a.copy(id=6000))
        assertEquals(6001, more.queue.toSet().size)
        assertEquals(6001, more.queue.size)
        assertEquals(pass.queue.take(32), more.queue.take(more.cursor))
        assertEquals(items.last().key, ReviewState.start(ReviewMode.Newest, items).queue.first())
    }

    @Test fun pendingItemDoesNotSilentlyAdoptAReplacement() {
        val replacement = a.copy(name="Different.png")
        assertEquals(a, org.withIdentities(mapOf(a.key to replacement)).identities[a.key])
    }

    @Test fun scaleAndRoundTripAllMetadata() {
        val pictures = List(6000) { i -> a.copy(id = i.toLong(), name = "Screenshot_${i}_capture.jpg",
            path = root.path + "Topic${i%100}/", taken = 1711123045000L + i * 80391L, bytes = 221234L + i) }
        val index = pictures.associateBy(Shot::key)
        val tags = pictures.associate { shot ->
            shot.key to (0..2).map { "Tag${(shot.id + it) % 150}" }.toSet()
        }
        val large = Org(tags = tags, black = true, hue = 118, review = ReviewState.start(ReviewMode.Newest, pictures))
            .withIdentities(index)
        val json = Json.encodeToString(large)
        val bytes = java.io.ByteArrayOutputStream()
        java.util.zip.GZIPOutputStream(bytes).bufferedWriter().use { it.write(json) }
        println("6000 images, 100 folders, 150 tags, 18000 links. Compressed snapshot bytes = ${bytes.size()}")
        assertEquals(large, Json.decodeFromString<Org>(json))
        val restored = restoreArchive(archive(root, large),root,Org(),pictures)
        assertEquals(tags, restored.merged.tags)
        assertEquals(118, restored.merged.hue)
        assertTrue(restored.merged.black)
        assertEquals(6000, restored.matched)
    }
}

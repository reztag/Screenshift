package dev.rez.screenshift

import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class LibraryTest {
    private val root = Root("external_primary", "Pictures/Screenshots/")
    private val travel = root.path + "Travel/"
    private val shot = Shot(root.volume, 7, root.path, "Image.png", 5000, 1, 2, 40, 512, 1200, 2800)

    @Test fun nestedFoldersSuggestTheParentEvenWithNoLooseScreenshots() {
        val nested = root.copy(path = travel + "Rome/")
        val result = choices(mapOf(nested to 5, root.copy(path = travel) to 1,
            root.copy(volume = "card") to 3))
        assertEquals(Choice(root, 6, true), result.first())
        assertEquals(3, result.single { it.root.volume == "card" }.count)
        assertTrue(result.any { it.root == nested })
    }

    @Test fun pathsStayUnderOneRootOnTheSameVolume() {
        assertTrue(root.contains(shot.copy(path = travel + "Rome/")))
        assertFalse(root.contains(shot.copy(path = "Pictures/ScreenshotsOther/")))
        assertFalse(root.contains(shot.copy(volume = "other")))
        assertTrue(root.allows(root.path))
        assertTrue(root.allows(travel))
        for (invalid in listOf("DCIM/Screenshots/", root.path+"../", travel+"Rome/", root.path+"/", root.path+".hidden/")) {
            assertFalse(invalid, root.allows(invalid))
        }
        assertThrows(IllegalArgumentException::class.java) {
            planMove(root, travel, listOf(shot.copy(volume = "card")), emptySet(), false)
        }
    }

    @Test fun acceptsUnicodeButRejectsInvalidNames() {
        for (name in listOf("旅行", "Receipts 2023", "A_b 100%", "My.Folder")) assertTrue(validName(name))
        for (name in listOf("..", " ", "x.", "a:b", "A\\B", "a/b", ".nomedia", "a\u0000", "あ".repeat(86)))
            assertFalse(name, validName(name))
    }

    @Test fun filenameCollisionsDoNotSilentlyChooseAWinner() {
        val duplicate = shot.copy(id = 8, path = root.path+"Other/", name = "image.PNG")
        val occupied = shot.copy(id = 9, name = "old.png")
        val free = shot.copy(id = 10, name = "free.png")
        val here = shot.copy(id = 11, path = travel, name = "here.png")
        val plan = planMove(root, travel, listOf(shot, duplicate, occupied, free, here), setOf("OLD.PNG"), true)
        assertEquals(listOf(shot, duplicate, occupied), plan.conflicts)
        assertEquals(listOf(free), plan.ready)
        assertEquals(1, plan.alreadyHere)
        assertFalse(plan.checksum)
    }

    @Test fun movingBackUsesTheSameEntry() {
        val source = shot.copy(path = travel)
        val plan = planMove(root, root.path, listOf(source), emptySet(), true)
        assertEquals(listOf(source), plan.ready)
        assertTrue(plan.checksum)
        assertTrue(Comparison(source, shot, root.path).moved)
    }

    @Test fun revalidationDetectsExternalChanges() {
        assertFalse(shot.matchesSource(null))
        assertFalse(shot.matchesSource(shot.copy(generation = 41)))
        assertFalse(shot.matchesSource(shot.copy(path = travel)))
        assertTrue(shot.matchesSource(shot.copy()))
    }

    @Test fun sortPrefersCaptureTimeAndUsesStableTies() {
        val missing = shot.copy(id = 4, taken = null, modified = 6)
        val tied = shot.copy(id = 12, taken = 0, modified = 5)
        val unknown = shot.copy(id = 5, taken = null, modified = null)
        val items = listOf(shot, unknown, missing, tied).sortedWith(latestFirst)
        assertEquals(listOf(missing, tied, shot, unknown), items)
        assertEquals(listOf(0, 3), monthIndex(items).values.toList())
    }

    @Test fun reportSeparatesDateChangesFromGenerationChanges() {
        val same = Comparison(shot, shot.copy(path = travel, generation = 45), travel, "abc", "abc")
        assertTrue(same.moved)
        assertFalse(same.datesChanged)
        assertFalse(same.contentWarning)
        assertTrue(same.copy(after = shot.copy(added = 4)).datesChanged)
        assertTrue(same.copy(afterHash = "xyz").contentWarning)
        assertFalse(same.copy(after = null).moved)
        assertFalse(same.copy(after = shot.copy(path = travel, name = "Image (1).png")).moved)
        val report = Report(123, listOf(same, same.copy(after = null, issue = "unverified")), 2)
        assertEquals(report, Json.decodeFromString<Report>(Json.encodeToString(report)))
    }

    @Test fun monthLookupWorksForLargeLibraries() {
        val items = List(12000) { shot.copy(id = it.toLong(), taken = 1750000000000L - it * 36000000L) }
        val months = monthIndex(items)
        assertTrue(months.size > 150)
        assertEquals(0, months.values.first())
        assertEquals(months.values.sorted(), months.values.toList())
    }
}

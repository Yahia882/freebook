package com.example.freebook

import com.example.freebook.audio.playback.ReorderedAudioEntry
import com.example.freebook.audio.sync.SyncChapter
import com.example.freebook.model.AudiobookChapterMapping
import com.example.freebook.model.AudiobookGroup
import com.example.freebook.model.AudiobookMappingResolver
import com.example.freebook.model.AudiobookTrack
import com.example.freebook.ui.reader.AudiobookListRow
import com.example.freebook.ui.reader.AudiobookNormalSection
import com.example.freebook.ui.reader.VisibleTocRowBounds
import com.example.freebook.ui.reader.buildAudiobookListRows
import com.example.freebook.ui.reader.buildAudiobookNormalSections
import com.example.freebook.ui.reader.chapterIndexForPage1
import com.example.freebook.ui.reader.charOffsetToEndPage1
import com.example.freebook.ui.reader.charOffsetToStartPage1
import com.example.freebook.ui.reader.computeLinkWarnings
import com.example.freebook.ui.reader.extractReorderedEntries
import com.example.freebook.ui.reader.findNearestEndIndexForY
import com.example.freebook.ui.reader.findNearestStartIndexForY
import com.example.freebook.ui.reader.formatChapterDisplayTitle
import com.example.freebook.ui.reader.formatChapterTimestamp
import com.example.freebook.ui.reader.formatCompactDuration
import com.example.freebook.ui.reader.initialRangeForMapping
import com.example.freebook.ui.reader.moveRowInReorderList
import com.example.freebook.ui.reader.page1ToEndChar
import com.example.freebook.ui.reader.page1ToStartChar
import com.example.freebook.ui.reader.resolveChapterRange
import com.example.freebook.ui.reader.sanitizeEndOnlyDigitsInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudiobookManagerLogicUnitTest {

    @Test
    fun mappingResolver_categoryMappingOverridesIndividualTrackMappings() {
        val track1 = AudiobookTrack(id = "t1", bookId = "b1", groupId = "cat1", sourceUri = "u1", title = "Part A")
        val track2 = AudiobookTrack(id = "t2", bookId = "b1", groupId = "cat1", sourceUri = "u2", title = "Part B")
        val standaloneTrack = AudiobookTrack(id = "t3", bookId = "b1", groupId = "g3", sourceUri = "u3", title = "Ch 3")

        val track1Map = AudiobookChapterMapping(
            id = "m_t1", bookId = "b1", groupId = "cat1", trackId = "t1",
            bookChapterTitle = "Chapter 1", bookStartCharOffset = 0, bookEndCharOffset = 1000
        )
        val track2Map = AudiobookChapterMapping(
            id = "m_t2", bookId = "b1", groupId = "cat1", trackId = "t2",
            bookChapterTitle = "Chapter 2", bookStartCharOffset = 1000, bookEndCharOffset = 2000
        )
        val standaloneMap = AudiobookChapterMapping(
            id = "m_t3", bookId = "b1", groupId = "g3", trackId = "t3",
            bookChapterTitle = "Chapter 3", bookStartCharOffset = 2000, bookEndCharOffset = 3000
        )

        // Without a category mapping, each track resolves its own individual mapping
        val withoutCatOverride = listOf(track1Map, track2Map, standaloneMap)
        assertEquals("m_t1", AudiobookMappingResolver.resolveForTrack(track1, withoutCatOverride)?.id)
        assertEquals("m_t2", AudiobookMappingResolver.resolveForTrack(track2, withoutCatOverride)?.id)
        assertEquals(3, AudiobookMappingResolver.activeMappings(withoutCatOverride).size)

        // Once the category itself is mapped, it overrides every track inside that category
        val catOverride = AudiobookChapterMapping(
            id = "m_cat1", bookId = "b1", groupId = "cat1", trackId = "",
            bookChapterTitle = "Chapters 1 – 2", bookStartCharOffset = 0, bookEndCharOffset = 2000
        )
        val withCatOverride = listOf(track1Map, track2Map, standaloneMap, catOverride)
        assertEquals("m_cat1", AudiobookMappingResolver.resolveForTrack(track1, withCatOverride)?.id)
        assertEquals("m_cat1", AudiobookMappingResolver.resolveForTrack(track2, withCatOverride)?.id)
        assertEquals("m_t3", AudiobookMappingResolver.resolveForTrack(standaloneTrack, withCatOverride)?.id)

        // activeMappings excludes overridden track mappings so bidirectional book->audio seek uses the category mapping
        val activeIds = AudiobookMappingResolver.activeMappings(withCatOverride).map { it.id }.toSet()
        assertEquals(setOf("m_cat1", "m_t3"), activeIds)
    }

    @Test
    fun dragReorder_movesStandaloneTrackIntoCategoryAndOutAgain() {
        val g1 = AudiobookGroup(id = "g1", bookId = "b1", title = "Intro", orderIndex = 0, isCategory = false)
        val cat = AudiobookGroup(id = "cat1", bookId = "b1", title = "Part II", orderIndex = 1, isCategory = true)
        val g3 = AudiobookGroup(id = "g3", bookId = "b1", title = "Outro", orderIndex = 2, isCategory = false)

        val t1 = AudiobookTrack(id = "t1", bookId = "b1", groupId = "g1", sourceUri = "u1", title = "Intro", durationMs = 60_000L, orderIndex = 0)
        val t3 = AudiobookTrack(id = "t3", bookId = "b1", groupId = "g3", sourceUri = "u3", title = "Outro", durationMs = 120_000L, orderIndex = 1)

        // Initial reorder rows: [Standalone(t1), CategoryHeader(cat1), EmptyPlaceholder(cat1), EndMarker(cat1), Standalone(t3)]
        val rows0 = buildAudiobookListRows(listOf(g1, cat, g3), listOf(t1, t3), isReorderMode = true)
        assertEquals(5, rows0.size)
        assertTrue(rows0[0] is AudiobookListRow.StandaloneTrack)
        assertTrue(rows0[1] is AudiobookListRow.CategoryHeader)
        assertTrue(rows0[2] is AudiobookListRow.EmptyCategoryPlaceholder)
        assertTrue(rows0[3] is AudiobookListRow.CategoryEndMarker)
        assertTrue(rows0[4] is AudiobookListRow.StandaloneTrack)

        // Drag t1 (index 0) down past CategoryHeader(cat1) (index 1) -> nests inside cat1!
        val (rows1, idx1) = moveRowInReorderList(rows0, fromIndex = 0, targetIndex = 1)
        assertEquals(1, idx1)
        assertTrue(rows1[1] is AudiobookListRow.CategoryTrack)
        assertEquals("cat1", (rows1[1] as AudiobookListRow.CategoryTrack).group.id)
        val entriesNested = extractReorderedEntries(rows1)
        assertEquals(
            listOf(
                ReorderedAudioEntry.Category("cat1", listOf("t1")),
                ReorderedAudioEntry.StandaloneTrack("t3")
            ),
            entriesNested
        )

        // Now drag t1 (index 1) down past EndMarker(cat1) (index 2) -> pulls OUT of cat1 to standalone!
        val (rows2, idx2) = moveRowInReorderList(rows1, fromIndex = 1, targetIndex = 2)
        assertTrue(rows2[idx2] is AudiobookListRow.StandaloneTrack)
        assertEquals("t1", (rows2[idx2] as AudiobookListRow.StandaloneTrack).track.id)
        val entriesOut = extractReorderedEntries(rows2)
        assertEquals(
            listOf(
                ReorderedAudioEntry.Category("cat1", emptyList()),
                ReorderedAudioEntry.StandaloneTrack("t1"),
                ReorderedAudioEntry.StandaloneTrack("t3")
            ),
            entriesOut
        )
    }

    @Test
    fun dragReorder_movesEntireCategoryBlockAsUnit() {
        val cat = AudiobookGroup(id = "cat1", bookId = "b1", title = "Part I", orderIndex = 0, isCategory = true)
        val g2 = AudiobookGroup(id = "g2", bookId = "b1", title = "Epilogue", orderIndex = 1, isCategory = false)
        val t1 = AudiobookTrack(id = "t1", bookId = "b1", groupId = "cat1", sourceUri = "u1", title = "Ch 1", durationMs = 30_000L, orderIndex = 0)
        val t2 = AudiobookTrack(id = "t2", bookId = "b1", groupId = "cat1", sourceUri = "u2", title = "Ch 2", durationMs = 30_000L, orderIndex = 1)
        val t3 = AudiobookTrack(id = "t3", bookId = "b1", groupId = "g2", sourceUri = "u3", title = "Epilogue", durationMs = 30_000L, orderIndex = 2)

        val rows0 = buildAudiobookListRows(listOf(cat, g2), listOf(t1, t2, t3), isReorderMode = true)
        val (rows1, newCatIdx) = moveRowInReorderList(rows0, fromIndex = 0, targetIndex = 1)
        assertEquals(1, newCatIdx)
        val entries = extractReorderedEntries(rows1)
        assertEquals(
            listOf(
                ReorderedAudioEntry.StandaloneTrack("t3"),
                ReorderedAudioEntry.Category("cat1", listOf("t1", "t2"))
            ),
            entries
        )
    }

    @Test
    fun rangeMapper_spansMultipleTocChaptersAccurately() {
        val chapters = listOf(
            SyncChapter("c1", "Chapter 1", 0, 0, 10, 0, 5000),
            SyncChapter("c2", "Chapter 2", 0, 11, 22, 5000, 12000),
            SyncChapter("c3", "Chapter 3", 0, 23, 35, 12000, 19000),
            SyncChapter("c4", "Chapter 4", 0, 36, 50, 19000, 28000)
        )

        val resolved = resolveChapterRange(chapters, startIndex = 0, endIndex = 3)
        assertEquals("Chapter 1 – Chapter 4", resolved.title)
        assertEquals(0, resolved.startPageIndex)
        assertEquals(50, resolved.endPageIndex)
        assertEquals(0, resolved.startCharOffset)
        assertEquals(28000, resolved.endCharOffset)
        assertEquals(4, resolved.sectionCount)

        // Round-trip existing multi-chapter mapping back into initial range handle indices
        val saved = AudiobookChapterMapping(
            id = "m1",
            bookId = "b1",
            groupId = "g1",
            trackId = "t1",
            bookChapterTitle = resolved.title,
            bookStartPageIndex = resolved.startPageIndex,
            bookEndPageIndex = resolved.endPageIndex,
            bookStartCharOffset = resolved.startCharOffset,
            bookEndCharOffset = resolved.endCharOffset
        )
        assertEquals(0 to 3, initialRangeForMapping(chapters, saved, isPdfBook = false, currentBookPageIndex = 0, currentBookCharOffset = 0))
        assertEquals(0 to 3, initialRangeForMapping(chapters, saved, isPdfBook = true, currentBookPageIndex = 0, currentBookCharOffset = 0))
    }

    @Test
    fun formattingHelpers_matchReferenceStyleAndAvoidDuplicateNumbers() {
        assertEquals("00:00", formatChapterTimestamp(0L))
        assertEquals("42:38", formatChapterTimestamp((42 * 60 + 38) * 1000L))
        assertEquals("01:14:35", formatChapterTimestamp((74 * 60 + 35) * 1000L))

        assertEquals("31:00", formatCompactDuration(31 * 60 * 1000L))
        assertEquals("4:05", formatCompactDuration((4 * 60 + 5) * 1000L))
        assertEquals("1:20:00", formatCompactDuration(80 * 60 * 1000L))

        assertEquals("1 - Chapters 1 - 4", formatChapterDisplayTitle(1, "Chapters 1 - 4"))
        assertEquals("1 - Chapters 1 - 4", formatChapterDisplayTitle(1, "1 - Chapters 1 - 4"))
    }

    @Test
    fun normalSections_keepCategoryTracksGroupedEvenWhenCollapsedForSmoothExpansion() {
        val collapsedCat = AudiobookGroup(
            id = "cat1",
            bookId = "b1",
            title = "Part 1",
            orderIndex = 0,
            isCategory = true,
            isCollapsed = true
        )
        val standalone = AudiobookGroup(
            id = "g2",
            bookId = "b1",
            title = "Bonus",
            orderIndex = 1,
            isCategory = false
        )
        val t1 = AudiobookTrack(id = "t1", bookId = "b1", groupId = "cat1", sourceUri = "u1", title = "Track 1", durationMs = 60_000L, orderIndex = 0)
        val t2 = AudiobookTrack(id = "t2", bookId = "b1", groupId = "cat1", sourceUri = "u2", title = "Track 2", durationMs = 90_000L, orderIndex = 1)
        val t3 = AudiobookTrack(id = "t3", bookId = "b1", groupId = "g2", sourceUri = "u3", title = "Bonus", durationMs = 30_000L, orderIndex = 2)

        val sections = buildAudiobookNormalSections(
            groups = listOf(collapsedCat, standalone),
            tracks = listOf(t1, t2, t3)
        )
        assertEquals(2, sections.size)

        val catSection = sections[0] as AudiobookNormalSection.CategoryBlock
        assertEquals("cat_cat1", catSection.stableKey)
        assertTrue(catSection.group.isCollapsed)
        assertEquals(listOf("t1", "t2"), catSection.tracks.map { it.id })
        assertEquals(150_000L, catSection.totalDurationMs)

        val standaloneSection = sections[1] as AudiobookNormalSection.StandaloneTrack
        assertEquals("track_t3", standaloneSection.stableKey)
        assertEquals("t3", standaloneSection.track.id)
    }

    @Test
    fun linkWarnings_onlyAppearForOverrideOrActualRangeOverlaps() {
        val part1 = AudiobookGroup(id = "cat1", bookId = "b1", title = "Part 1", orderIndex = 0, isCategory = true)
        val part2 = AudiobookGroup(id = "cat2", bookId = "b1", title = "Part 2", orderIndex = 1, isCategory = true)
        val t1 = AudiobookTrack(id = "t1", bookId = "b1", groupId = "cat1", sourceUri = "u1", title = "Track 01")
        val t2 = AudiobookTrack(id = "t2", bookId = "b1", groupId = "cat1", sourceUri = "u2", title = "Track 02")
        val t3 = AudiobookTrack(id = "t3", bookId = "b1", groupId = "cat2", sourceUri = "u3", title = "Track 03")

        val t1Map = AudiobookChapterMapping(
            id = "m_t1", bookId = "b1", groupId = "cat1", trackId = "t1",
            bookChapterTitle = "Chapter 1",
            bookStartPageIndex = 0, bookEndPageIndex = 9,
            bookStartCharOffset = 0, bookEndCharOffset = 5000
        )
        val t3Map = AudiobookChapterMapping(
            id = "m_t3", bookId = "b1", groupId = "cat2", trackId = "t3",
            bookChapterTitle = "Chapter 2",
            bookStartPageIndex = 10, bookEndPageIndex = 19,
            bookStartCharOffset = 5000, bookEndCharOffset = 10000
        )

        // Adjacent EPUB chapter (5000..10000 vs 0..5000) and PDF pages (10..19 vs 0..9) -> NO warning
        assertTrue(
            computeLinkWarnings(
                targetGroupId = "cat1", targetTrackId = "t2", isCategoryTarget = false,
                parentOverrideCategoryTitle = null, isPdfBook = false,
                selectedStartPage = 0, selectedEndPage = 0,
                selectedStartChar = 10000, selectedEndChar = 15000,
                allMappings = listOf(t1Map, t3Map), groups = listOf(part1, part2), tracks = listOf(t1, t2, t3)
            ).isEmpty()
        )
        assertTrue(
            computeLinkWarnings(
                targetGroupId = "cat1", targetTrackId = "t2", isCategoryTarget = false,
                parentOverrideCategoryTitle = null, isPdfBook = true,
                selectedStartPage = 20, selectedEndPage = 29,
                selectedStartChar = 0, selectedEndChar = 0,
                allMappings = listOf(t1Map, t3Map), groups = listOf(part1, part2), tracks = listOf(t1, t2, t3)
            ).isEmpty()
        )

        // Case 1: Linking a category that contains a linked individual track -> override warning
        val catOverrideWarnings = computeLinkWarnings(
            targetGroupId = "cat1", targetTrackId = "", isCategoryTarget = true,
            parentOverrideCategoryTitle = null, isPdfBook = true,
            selectedStartPage = 0, selectedEndPage = 9,
            selectedStartChar = 0, selectedEndChar = 0,
            allMappings = listOf(t1Map, t3Map), groups = listOf(part1, part2), tracks = listOf(t1, t2, t3)
        )
        assertEquals(1, catOverrideWarnings.size)
        assertTrue(catOverrideWarnings.first().contains("Overrides individual link"))

        // Case 2: Linking a category with NO linked child tracks and NO range overlap -> ZERO warnings
        val cleanCatWarnings = computeLinkWarnings(
            targetGroupId = "cat1", targetTrackId = "", isCategoryTarget = true,
            parentOverrideCategoryTitle = null, isPdfBook = true,
            selectedStartPage = 0, selectedEndPage = 9,
            selectedStartChar = 0, selectedEndChar = 0,
            allMappings = listOf(t3Map), groups = listOf(part1, part2), tracks = listOf(t1, t2, t3)
        )
        assertTrue(cleanCatWarnings.isEmpty())

        // Case 3: Linking a track inside an already-linked category -> parent override warning
        val cat1Map = AudiobookChapterMapping(
            id = "m_cat1", bookId = "b1", groupId = "cat1", trackId = "",
            bookChapterTitle = "Chapters 1 – 2",
            bookStartPageIndex = 0, bookEndPageIndex = 9,
            bookStartCharOffset = 0, bookEndCharOffset = 5000
        )
        val childInsideLinkedCat = computeLinkWarnings(
            targetGroupId = "cat1", targetTrackId = "t1", isCategoryTarget = false,
            parentOverrideCategoryTitle = "Part 1", isPdfBook = true,
            selectedStartPage = 0, selectedEndPage = 4,
            selectedStartChar = 0, selectedEndChar = 0,
            allMappings = listOf(cat1Map), groups = listOf(part1, part2), tracks = listOf(t1, t2, t3)
        )
        assertEquals(1, childInsideLinkedCat.size)
        assertTrue(childInsideLinkedCat.first().contains("Category Part 1 currently overrides"))

        // Case 4: Live overlap with another track -> overlap warning
        val overlapWarnings = computeLinkWarnings(
            targetGroupId = "cat1", targetTrackId = "t2", isCategoryTarget = false,
            parentOverrideCategoryTitle = null, isPdfBook = true,
            selectedStartPage = 8, selectedEndPage = 12,
            selectedStartChar = 0, selectedEndChar = 0,
            allMappings = listOf(t1Map, t3Map), groups = listOf(part1, part2), tracks = listOf(t1, t2, t3)
        )
        assertEquals(1, overlapWarnings.size)
        assertTrue(overlapWarnings.first().contains("Overlaps with"))
    }

    @Test
    fun pageAndCharConversions_roundTripCleanlyBetweenHandlesAndTypedPages() {
        val chapters = listOf(
            SyncChapter("c1", "Ch 1", 0, 0, 4, 0, 5000),
            SyncChapter("c2", "Ch 2", 0, 5, 11, 5000, 12000),
            SyncChapter("c3", "Ch 3", 0, 12, 19, 12000, 20000)
        )
        assertEquals(1, charOffsetToStartPage1(0, totalChars = 20_000, totalPages = 20))
        assertEquals(5, charOffsetToEndPage1(5000, totalChars = 20_000, totalPages = 20))
        assertEquals(6, charOffsetToStartPage1(5000, totalChars = 20_000, totalPages = 20))
        assertEquals(12, charOffsetToEndPage1(12000, totalChars = 20_000, totalPages = 20))

        assertEquals(5000, page1ToStartChar(6, totalChars = 20_000, totalPages = 20))
        assertEquals(12000, page1ToEndChar(12, totalChars = 20_000, totalPages = 20))

        // Typing page 7 in PDF or EPUB maps directly to Ch 2 (index 1)
        assertEquals(1, chapterIndexForPage1(chapters, page1 = 7, isPdfBook = true, totalChars = 20_000, totalPages = 20))
        assertEquals(1, chapterIndexForPage1(chapters, page1 = 7, isPdfBook = false, totalChars = 20_000, totalPages = 20))
    }

    @Test
    fun nearestTitleAttachment_picksClosestBoundaryWithinValidRange() {
        val rows = listOf(
            VisibleTocRowBounds(index = 0, topPx = 0f, bottomPx = 50f),
            VisibleTocRowBounds(index = 1, topPx = 50f, bottomPx = 100f),
            VisibleTocRowBounds(index = 2, topPx = 100f, bottomPx = 150f),
            VisibleTocRowBounds(index = 3, topPx = 150f, bottomPx = 200f)
        )

        // Start handle attaches to nearest row top edge (clamped <= endIdx)
        assertEquals(1, findNearestStartIndexForY(rows, dragY = 62f, maxIndex = 3, fallbackIndex = 0))
        assertEquals(2, findNearestStartIndexForY(rows, dragY = 88f, maxIndex = 3, fallbackIndex = 0))
        assertEquals(2, findNearestStartIndexForY(rows, dragY = 180f, maxIndex = 2, fallbackIndex = 0))

        // End handle attaches to nearest row bottom edge (clamped >= startIdx)
        assertEquals(1, findNearestEndIndexForY(rows, dragY = 112f, minIndex = 1, lastIndex = 3, fallbackIndex = 3))
        assertEquals(2, findNearestEndIndexForY(rows, dragY = 138f, minIndex = 1, lastIndex = 3, fallbackIndex = 3))
        assertEquals(2, findNearestEndIndexForY(rows, dragY = 20f, minIndex = 2, lastIndex = 3, fallbackIndex = 3))
    }

    @Test
    fun endOnlyDigitsSanitizer_onlyAppendsAndBackspacesFromEnd() {
        assertEquals("18", sanitizeEndOnlyDigitsInput(previous = "185", incoming = "18", maxDigits = 3))
        assertEquals("18", sanitizeEndOnlyDigitsInput(previous = "185", incoming = "85", maxDigits = 3))
        assertEquals("185", sanitizeEndOnlyDigitsInput(previous = "18", incoming = "185", maxDigits = 3))
        assertEquals("185", sanitizeEndOnlyDigitsInput(previous = "18", incoming = "518", maxDigits = 3))
        assertEquals("185", sanitizeEndOnlyDigitsInput(previous = "185", incoming = "1859", maxDigits = 3))
        assertEquals("", sanitizeEndOnlyDigitsInput(previous = "1", incoming = "", maxDigits = 3))
    }
}

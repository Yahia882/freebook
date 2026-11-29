package com.example.freebook.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.freebook.ui.theme.BookFreePalette
import com.example.freebook.ui.theme.FreebookTheme
import com.example.freebook.ui.theme.LocalBookFreePalette
import kotlinx.coroutines.launch

private val LEADING_TOC_BULLET_REGEX = Regex(
    "^[\\s\\u00A0\\u200B\\uFEFF]*(?:[\\u2022\\u25E6\\u2023\\u2043\\u2219\\u00B7\\u30FB\\u25AA\\u25AB\\u25CF\\u25CB]+[\\s\\u00A0\\u200B\\uFEFF]*)+"
)

/**
 * Strips decorative leading Unicode bullet/dot prefixes embedded in raw EPUB/PDF TOC titles
 * (e.g. `"• We (Abraham) Describe Ourselves as Teachers"`) while preserving chapter numbers,
 * ellipses, and mid-title punctuation.
 */
fun sanitizeTocDisplayTitle(rawTitle: String): String {
    val trimmed = rawTitle.trim()
    if (trimmed.isEmpty()) return ""
    val cleaned = trimmed.replaceFirst(LEADING_TOC_BULLET_REGEX, "").trim()
    return cleaned.ifEmpty { trimmed }
}

@Immutable
data class TocSheetItem(
    val id: String,
    val title: String,
    val depth: Int,
    val pageNumber: Int?
)

@Immutable
private data class AppleBooksTocColors(
    val sheetBg: Color,
    val dragHandle: Color,
    val headerTitle: Color,
    val partHeadingText: Color,
    val chapterText: Color,
    val sectionText: Color,
    val deepSectionText: Color,
    val activePillBg: Color,
    val activePillBorder: Color,
    val activeTitleText: Color,
    val activePageText: Color,
    val pressedRowBg: Color,
    val pageText: Color,
    val secondaryText: Color,
    val scrim: Color
)

private val BookFreePalette.appleBooksTocColors: AppleBooksTocColors
    get() = if (isDark) {
        AppleBooksTocColors(
            sheetBg = Color(0xFF1C1C1E),
            dragHandle = Color(0xFF3A3A3C).copy(alpha = 0.85f),
            headerTitle = Color(0xFFD4D4DA),
            partHeadingText = Color(0xFFC2C2C8),
            chapterText = Color(0xFFAEAEB4),
            sectionText = Color(0xFF8E8E94),
            deepSectionText = Color(0xFF74747A),
            activePillBg = Color(0xFF3A3A3C),
            activePillBorder = Color(0xFFFFFFFF).copy(alpha = 0.08f),
            activeTitleText = Color(0xFFDCDCE2),
            activePageText = Color(0xFFB4B4BA),
            pressedRowBg = Color(0xFFFFFFFF).copy(alpha = 0.06f),
            pageText = Color(0xFF828288),
            secondaryText = Color(0xFF8E8E94),
            scrim = Color.Black.copy(alpha = 0.55f)
        )
    } else {
        AppleBooksTocColors(
            sheetBg = Color(0xFFFFFFFF),
            dragHandle = Color(0xFFD1D1D6),
            headerTitle = Color(0xFF1C1C1E),
            partHeadingText = Color(0xFF141416),
            chapterText = Color(0xFF2C2C2E),
            sectionText = Color(0xFF636366),
            deepSectionText = Color(0xFF8E8E93),
            activePillBg = Color(0xFFE8E8ED),
            activePillBorder = Color(0xFF000000).copy(alpha = 0.06f),
            activeTitleText = Color(0xFF141416),
            activePageText = Color(0xFF48484A),
            pressedRowBg = Color(0xFF000000).copy(alpha = 0.05f),
            pageText = Color(0xFF8E8E93),
            secondaryText = Color(0xFF636366),
            scrim = Color.Black.copy(alpha = 0.36f)
        )
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TableOfContentsBottomSheet(
    items: List<TocSheetItem>,
    activeEntryId: String?,
    isLoading: Boolean,
    enableAnimations: Boolean,
    onSelectItem: (TocSheetItem) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalBookFreePalette.current
    val colors = palette.appleBooksTocColors
    val coroutineScope = rememberCoroutineScope()
    val tocSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var isDismissing by remember { mutableStateOf(false) }

    val dismissWithAnimation: () -> Unit = {
        if (!isDismissing) {
            isDismissing = true
            if (enableAnimations) {
                coroutineScope.launch {
                    try {
                        tocSheetState.hide()
                    } finally {
                        onDismiss()
                    }
                }
            } else {
                onDismiss()
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = tocSheetState,
        modifier = Modifier
            .windowInsetsPadding(
                WindowInsets.statusBars
                    .union(WindowInsets.displayCutout)
                    .only(WindowInsetsSides.Top)
            )
            .fillMaxHeight(),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = colors.sheetBg,
        contentColor = colors.headerTitle,
        tonalElevation = 0.dp,
        scrimColor = colors.scrim,
        dragHandle = {
            TocSheetDragHandle(color = colors.dragHandle)
        },
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) }
    ) {
        TableOfContentsSheetContent(
            items = items,
            activeEntryId = activeEntryId,
            isLoading = isLoading,
            colors = colors,
            onSelectItem = { selected ->
                if (!isDismissing) {
                    onSelectItem(selected)
                    dismissWithAnimation()
                }
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun TocSheetDragHandle(color: Color) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(36.dp)
                .height(4.dp)
                .clip(CircleShape)
                .background(color)
        )
    }
}

@Composable
private fun TableOfContentsSheetContent(
    items: List<TocSheetItem>,
    activeEntryId: String?,
    isLoading: Boolean,
    colors: AppleBooksTocColors,
    onSelectItem: (TocSheetItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val navBarBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Column(modifier = modifier) {
        // Minimal centered "Contents" header pinned at top of the sheet
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.sheetBg)
                .padding(horizontal = 28.dp)
                .padding(bottom = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Contents",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.2).sp,
                color = colors.headerTitle,
                maxLines = 1
            )
        }

        AppleBooksChaptersList(
            items = items,
            activeEntryId = activeEntryId,
            isLoading = isLoading,
            colors = colors,
            navBarBottomPadding = navBarBottomPadding,
            onSelectItem = onSelectItem,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        )
    }
}

/**
 * Apple Books Table of Contents list without divider lines or leading bullet dots.
 *
 * Hierarchy & indentation adapt automatically to the book's outline depth:
 * - **Flat (maxDepth == 0)**: All chapters render at `0dp` indent in Apple Books Semibold (`13.5sp`).
 * - **2-Level (maxDepth == 1)**: Main chapters (`depth 0`) render in Semibold (`13.5sp`, `0dp` indent);
 *   nested sections/headers (`depth 1`) render in Regular (`12.5sp`, `20dp` indent, softer contrast).
 * - **3+ Levels (maxDepth >= 2)**: Major Parts (`depth 0`) render in Bold (`14.5sp`, `0dp` indent) with
 *   extra top section spacing; Chapters (`depth 1`) render in Medium/Semibold (`13sp`, `16dp` indent);
 *   Sections (`depth 2`) render in Regular (`12.5sp`, `32dp` indent); deeper sub-headers (`12sp`) indent `+14dp` per tier.
 */
@Composable
private fun AppleBooksChaptersList(
    items: List<TocSheetItem>,
    activeEntryId: String?,
    isLoading: Boolean,
    colors: AppleBooksTocColors,
    navBarBottomPadding: Dp,
    onSelectItem: (TocSheetItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalBookFreePalette.current
    val maxDepth = remember(items) { items.maxOfOrNull { it.depth } ?: 0 }
    val activeIndex = remember(items, activeEntryId) {
        if (activeEntryId == null) -1 else items.indexOfFirst { it.id == activeEntryId }
    }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = if (activeIndex >= 0) (activeIndex - 3).coerceAtLeast(0) else 0
    )
    var hasAutoScrolled by remember { mutableStateOf(items.isNotEmpty()) }

    LaunchedEffect(items.isNotEmpty(), activeIndex) {
        if (!hasAutoScrolled && items.isNotEmpty()) {
            hasAutoScrolled = true
            if (activeIndex >= 0) {
                listState.scrollToItem((activeIndex - 3).coerceAtLeast(0))
            }
        }
    }

    when {
        isLoading && items.isEmpty() -> {
            Box(
                modifier = modifier
                    .padding(horizontal = 24.dp)
                    .padding(bottom = navBarBottomPadding + 40.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.5.dp,
                        color = colors.headerTitle,
                        trackColor = palette.borderSubtle
                    )
                    Text(
                        text = "Loading table of contents...",
                        fontSize = 14.sp,
                        color = colors.secondaryText,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        items.isEmpty() -> {
            Box(
                modifier = modifier
                    .padding(horizontal = 28.dp)
                    .padding(bottom = navBarBottomPadding + 40.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No table of contents available for this book.",
                    fontSize = 14.sp,
                    color = colors.secondaryText,
                    textAlign = TextAlign.Center
                )
            }
        }

        else -> {
            LazyColumn(
                state = listState,
                modifier = modifier,
                contentPadding = PaddingValues(
                    start = 10.dp,
                    end = 10.dp,
                    top = 6.dp,
                    bottom = navBarBottomPadding + 36.dp
                )
            ) {
                itemsIndexed(
                    items = items,
                    key = { _, item -> item.id },
                    contentType = { _, item ->
                        if (maxDepth >= 2 && item.depth == 0) "toc_part" else "toc_row"
                    }
                ) { index, item ->
                    val prevItem = items.getOrNull(index - 1)
                    val nextItem = items.getOrNull(index + 1)
                    val hasChildren = nextItem != null && nextItem.depth > item.depth

                    val topGap = when {
                        index == 0 -> 0.dp
                        // Extra section separation before a top-level Part in a 3+ level outline
                        maxDepth >= 2 && item.depth == 0 -> 16.dp
                        // Separation before a new Main Chapter after a block of nested sub-sections
                        maxDepth == 1 && item.depth == 0 && prevItem != null && prevItem.depth > 0 -> 12.dp
                        // Gentle separation before a new Level 1 Chapter after Level 2+ sub-sections
                        maxDepth >= 2 && item.depth == 1 && prevItem != null && prevItem.depth >= 2 -> 8.dp
                        else -> 2.dp
                    }

                    if (topGap > 0.dp) {
                        Spacer(modifier = Modifier.height(topGap))
                    }

                    AppleBooksTocRow(
                        item = item,
                        maxDepth = maxDepth,
                        hasChildren = hasChildren,
                        isActive = item.id == activeEntryId,
                        colors = colors,
                        onClick = { onSelectItem(item) }
                    )
                }
            }
        }
    }
}

@Composable
private fun AppleBooksTocRow(
    item: TocSheetItem,
    maxDepth: Int,
    hasChildren: Boolean,
    isActive: Boolean,
    colors: AppleBooksTocColors,
    onClick: () -> Unit
) {
    val depth = item.depth.coerceIn(0, 4)
    val isMajorPart = maxDepth >= 2 && depth == 0
    val isMainChapter = (maxDepth <= 1 && depth == 0) || (maxDepth >= 2 && depth == 1)
    val rowShape = RoundedCornerShape(16.dp)

    // Apple Books progressive indentation:
    // Base horizontal margin inside the pill is 14dp (+ 10dp list margin = 24dp from screen edge).
    // Child tiers indent consistently while the active pill stays full-width with zero text jump.
    val indentDp = when {
        maxDepth == 0 -> 0.dp
        maxDepth == 1 -> if (depth == 0) 0.dp else 20.dp
        else -> when (depth) {
            0 -> 0.dp
            1 -> 16.dp
            2 -> 32.dp
            else -> (32 + (depth - 2) * 14).dp
        }
    }

    val startPadding = 14.dp + indentDp
    val endPadding = 14.dp
    val verticalPadding = when {
        isActive -> 12.dp
        isMajorPart -> 10.dp
        isMainChapter -> if (maxDepth == 0) 11.dp else 9.dp
        else -> 7.dp
    }

    // Apple Books weight hierarchy (proportionally scaled compact typography):
    // Parts -> Bold, Main Chapters -> SemiBold (or Medium for leaf chapters under Parts),
    // Sub-sections & headers -> Regular. Original book casing is always preserved.
    val titleFontSize = when {
        isMajorPart -> 14.5.sp
        isMainChapter -> if (maxDepth >= 2) 13.sp else 13.5.sp
        depth == 2 || maxDepth == 1 -> 12.5.sp
        else -> 12.sp
    }

    val titleLineHeight = when {
        isMajorPart -> 19.5.sp
        isMainChapter -> 18.5.sp
        depth == 2 || maxDepth == 1 -> 17.5.sp
        else -> 17.sp
    }

    val titleFontWeight = when {
        isMajorPart -> FontWeight.Bold
        isActive -> FontWeight.SemiBold
        maxDepth <= 1 && depth == 0 -> FontWeight.SemiBold
        maxDepth >= 2 && depth == 1 -> if (hasChildren) FontWeight.SemiBold else FontWeight.Medium
        else -> FontWeight.Normal
    }

    val titleColor = when {
        isActive -> colors.activeTitleText
        isMajorPart -> colors.partHeadingText
        maxDepth == 0 -> colors.chapterText
        maxDepth == 1 && depth == 0 -> colors.partHeadingText
        maxDepth >= 2 && depth == 1 -> colors.chapterText
        depth >= 3 -> colors.deepSectionText
        else -> colors.sectionText
    }

    val pageFontSize = when {
        isMajorPart || isMainChapter -> 12.5.sp
        else -> 12.sp
    }

    val pageColor = if (isActive) colors.activePageText else colors.pageText

    val displayTitle = remember(item.title) { sanitizeTocDisplayTitle(item.title) }
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val rowBgColor = when {
        isActive -> colors.activePillBg
        isPressed -> colors.pressedRowBg
        else -> Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(rowBgColor)
            .then(
                if (isActive) {
                    Modifier.border(0.75.dp, colors.activePillBorder, rowShape)
                } else {
                    Modifier
                }
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(
                start = startPadding,
                end = endPadding,
                top = verticalPadding,
                bottom = verticalPadding
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = displayTitle,
            fontSize = titleFontSize,
            lineHeight = titleLineHeight,
            fontWeight = titleFontWeight,
            letterSpacing = (-0.15).sp,
            color = titleColor,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        if (item.pageNumber != null) {
            Spacer(modifier = Modifier.width(18.dp))
            Text(
                text = item.pageNumber.toString(),
                fontSize = pageFontSize,
                fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal,
                color = pageColor,
                style = TextStyle(fontFeatureSettings = "tnum"),
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

private val PreviewFlatChapters = listOf(
    TocSheetItem("0", "Dedication", depth = 0, pageNumber = 11),
    TocSheetItem("1", "List of Figures", depth = 0, pageNumber = 12),
    TocSheetItem("2", "Foreword", depth = 0, pageNumber = 15),
    TocSheetItem("3", "Introduction", depth = 0, pageNumber = 27),
    TocSheetItem("4", "An Overview of the Ten Stages", depth = 0, pageNumber = 51),
    TocSheetItem("5", "First Interlude: Conscious Experience and the Objectives of Meditation", depth = 0, pageNumber = 90),
    TocSheetItem("6", "Stage One: Establishing a Practice", depth = 0, pageNumber = 137),
    TocSheetItem("7", "Second Interlude: The Hindrances and Problems", depth = 0, pageNumber = 190),
    TocSheetItem("8", "Stage Two: Interrupted Attention and Overcoming Mind-Wandering", depth = 0, pageNumber = 223),
    TocSheetItem("9", "Stage Three: Extended Continuity of Attention and Overcoming Forgetting", depth = 0, pageNumber = 257),
    TocSheetItem("10", "Third Interlude: How Mindfulness Works", depth = 0, pageNumber = 300),
    TocSheetItem("11", "Stage Four: Continuous Attention and Overcoming Gross Distraction and Strong Dullness", depth = 0, pageNumber = 321)
)

private val PreviewNestedChapters = listOf(
    TocSheetItem("0", "Part I: Foundations of Practice", depth = 0, pageNumber = 14),
    TocSheetItem("1", "Chapter 1: Getting Started", depth = 1, pageNumber = 18),
    TocSheetItem("2", "Finding Your Daily Rhythm", depth = 2, pageNumber = 22),
    TocSheetItem("3", "Part II: Building Continuity", depth = 0, pageNumber = 184),
    TocSheetItem("4", "The Science of Deliberate Attention", depth = 1, pageNumber = 185),
    TocSheetItem("5", "Recognizing Mind-Wandering Early", depth = 2, pageNumber = 189),
    TocSheetItem("6", "Following the Breath Clearly", depth = 2, pageNumber = 194),
    TocSheetItem("7", "Connecting and Checking In", depth = 2, pageNumber = 199),
    TocSheetItem("8", "Deepening Stable Presence", depth = 1, pageNumber = 202),
    TocSheetItem("9", "Balancing Effort and Relaxation", depth = 2, pageNumber = 205),
    TocSheetItem("10", "Overcoming Subtle Dullness", depth = 2, pageNumber = 211)
)

@Preview(showBackground = true, widthDp = 412, heightDp = 892)
@Composable
private fun TableOfContentsSheetDarkPreview() {
    FreebookTheme(darkTheme = true) {
        val colors = LocalBookFreePalette.current.appleBooksTocColors
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.sheetBg)
        ) {
            TocSheetDragHandle(color = colors.dragHandle)
            TableOfContentsSheetContent(
                items = PreviewFlatChapters,
                activeEntryId = "8",
                isLoading = false,
                colors = colors,
                onSelectItem = {},
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 892)
@Composable
private fun TableOfContentsSheetNestedPreview() {
    FreebookTheme(darkTheme = true) {
        val colors = LocalBookFreePalette.current.appleBooksTocColors
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.sheetBg)
        ) {
            TocSheetDragHandle(color = colors.dragHandle)
            TableOfContentsSheetContent(
                items = PreviewNestedChapters,
                activeEntryId = "4",
                isLoading = false,
                colors = colors,
                onSelectItem = {},
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 892)
@Composable
private fun TableOfContentsSheetLightPreview() {
    FreebookTheme(darkTheme = false) {
        val colors = LocalBookFreePalette.current.appleBooksTocColors
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.sheetBg)
        ) {
            TocSheetDragHandle(color = colors.dragHandle)
            TableOfContentsSheetContent(
                items = PreviewNestedChapters,
                activeEntryId = "4",
                isLoading = false,
                colors = colors,
                onSelectItem = {},
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

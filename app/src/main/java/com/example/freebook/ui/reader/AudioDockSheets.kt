package com.example.freebook.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.freebook.audio.playback.ReorderedAudioEntry
import com.example.freebook.audio.sync.AudiobookSyncController
import com.example.freebook.audio.sync.SyncChapter
import com.example.freebook.model.AlignmentStatus
import com.example.freebook.model.AudiobookChapterMapping
import com.example.freebook.model.AudiobookGroup
import com.example.freebook.model.AudiobookMappingResolver
import com.example.freebook.model.AudiobookTrack
import com.example.freebook.model.AudiobookUiState
import com.example.freebook.model.TtsModelDescriptor
import com.example.freebook.model.TtsUiState
import com.example.freebook.model.TtsVoiceInfo
import com.example.freebook.ui.components.ChevronIcon
import com.example.freebook.ui.components.DragGripDotsIcon
import com.example.freebook.ui.components.MoreDotsIcon
import com.example.freebook.ui.components.PlusIcon
import com.example.freebook.ui.theme.BookFreePalette
import com.example.freebook.ui.theme.LocalBookFreePalette
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

private val BookFreePalette.audioAccent: Color
    get() = if (isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)

private val BookFreePalette.onAudioAccent: Color
    get() = if (isDark) Color(0xFF0B1219) else Color.White

private val BookFreePalette.chaptersSheetSurface: Color
    get() = if (isDark) Color(0xFF121214) else Color(0xFFFFFFFF)

private val BookFreePalette.chaptersActiveCardBg: Color
    get() = if (isDark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.05f)

private val BookFreePalette.sheetDividerColor: Color
    get() = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.08f)

private val BookFreePalette.sheetDropdownSurface: Color
    get() = if (isDark) Color(0xFF1C1C20) else Color(0xFFFFFFFF)

@Composable
private fun MinimalSheetDragHandle() {
    val palette = LocalBookFreePalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(36.dp)
                .height(4.dp)
                .clip(CircleShape)
                .background(palette.textMuted.copy(alpha = 0.45f))
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TtsModelPickerSheet(
    ttsState: TtsUiState,
    onSelectModel: (String) -> Unit,
    onInstallLanguagePack: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalBookFreePalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.menuSurface,
        contentColor = palette.textPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "TTS Engine (Model)",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary
            )
            Text(
                text = "Choose Off to stop TTS and clear all word highlighting, or select an engine.",
                fontSize = 13.sp,
                color = palette.textSecondary
            )

            Spacer(modifier = Modifier.height(4.dp))

            for (model in ttsState.availableModels) {
                val isSelected = model.id == ttsState.selectedModelId
                TtsModelOptionRow(
                    model = model,
                    isSelected = isSelected,
                    onClick = {
                        onSelectModel(model.id)
                        onDismiss()
                    }
                )
            }

            if (ttsState.missingLanguageTag != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.audioAccent.copy(alpha = 0.14f))
                        .border(1.dp, palette.audioAccent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                        .padding(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Voice pack missing for \"${ttsState.missingLanguageTag}\"",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary
                        )
                        Text(
                            text = "Install the offline system voice data so Arabic and other languages speak smoothly.",
                            fontSize = 12.sp,
                            color = palette.textSecondary
                        )
                        TextButton(onClick = onInstallLanguagePack) {
                            Text("Install System Voice Data", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            Text(
                text = "Future 3rd-party TTS engines (Kokoro, Piper, ONNX) will appear in this list automatically.",
                fontSize = 11.5.sp,
                color = palette.textMuted,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

@Composable
private fun TtsModelOptionRow(
    model: TtsModelDescriptor,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalBookFreePalette.current
    val bg = if (isSelected) palette.textPrimary.copy(alpha = 0.10f) else palette.surfaceColor
    val border = if (isSelected) palette.textPrimary.copy(alpha = 0.45f) else palette.borderSubtle

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = model.name,
                fontSize = 15.sp,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                color = palette.textPrimary
            )
            Text(
                text = model.description,
                fontSize = 12.sp,
                color = palette.textMuted
            )
        }
        if (isSelected) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(palette.textPrimary)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "Active",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.appBackground
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TtsVoicePickerSheet(
    ttsState: TtsUiState,
    bookLanguageTag: String,
    onSelectVoice: (String) -> Unit,
    onEnableDefaultModel: () -> Unit,
    onInstallLanguagePack: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalBookFreePalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val recommended = remember(ttsState.availableVoices) {
        ttsState.availableVoices.filter { it.matchesBookLanguage }
    }
    val others = remember(ttsState.availableVoices) {
        ttsState.availableVoices.filterNot { it.matchesBookLanguage }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.menuSurface,
        contentColor = palette.textPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Voice (${ttsState.selectedModelName})",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary
                    )
                    Text(
                        text = "Book language: ${bookLanguageTag.uppercase(Locale.ROOT)}",
                        fontSize = 12.5.sp,
                        color = palette.textMuted
                    )
                }
                TextButton(onClick = onInstallLanguagePack) {
                    Text("Get Voices", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (ttsState.isOff) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.surfaceColor)
                        .border(1.dp, palette.borderSubtle, RoundedCornerShape(14.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "TTS is currently Off.",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.textPrimary
                    )
                    Text(
                        text = "Enable the Built-in TTS engine to browse and choose voices for this book.",
                        fontSize = 12.5.sp,
                        color = palette.textSecondary
                    )
                    Button(
                        onClick = onEnableDefaultModel,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.textPrimary,
                            contentColor = palette.appBackground
                        )
                    ) {
                        Text("Enable Built-in TTS", fontWeight = FontWeight.SemiBold)
                    }
                }
            } else if (ttsState.availableVoices.isEmpty()) {
                Text(
                    text = "No voices reported yet. Tap \"Get Voices\" above to install language voice data on your device.",
                    fontSize = 13.sp,
                    color = palette.textSecondary,
                    modifier = Modifier.padding(vertical = 16.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    if (recommended.isNotEmpty()) {
                        item(key = "hdr_rec", contentType = "header") {
                            Text(
                                text = "Recommended for this book",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.audioAccent,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }
                        items(
                            items = recommended,
                            key = { "rec_${it.id}" },
                            contentType = { "voice" }
                        ) { voice ->
                            VoiceRowItem(
                                voice = voice,
                                isSelected = voice.id == ttsState.selectedVoice?.id,
                                onClick = {
                                    onSelectVoice(voice.id)
                                    onDismiss()
                                }
                            )
                        }
                    }

                    if (others.isNotEmpty()) {
                        item(key = "hdr_other", contentType = "header") {
                            Text(
                                text = "All Installed Voices",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.textMuted,
                                modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                            )
                        }
                        items(
                            items = others.take(60),
                            key = { "oth_${it.id}" },
                            contentType = { "voice" }
                        ) { voice ->
                            VoiceRowItem(
                                voice = voice,
                                isSelected = voice.id == ttsState.selectedVoice?.id,
                                onClick = {
                                    onSelectVoice(voice.id)
                                    onDismiss()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceRowItem(
    voice: TtsVoiceInfo,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalBookFreePalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isSelected) palette.textPrimary.copy(alpha = 0.10f) else palette.surfaceColor)
            .border(
                width = 1.dp,
                color = if (isSelected) palette.textPrimary.copy(alpha = 0.45f) else palette.borderSubtle,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = voice.displayName,
                fontSize = 14.sp,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = voice.localeTag,
                fontSize = 11.5.sp,
                color = palette.textMuted
            )
        }
        if (isSelected) {
            Text(
                text = "Selected",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.audioAccent
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaybackSpeedSheet(
    title: String,
    currentSpeed: Float,
    onSelectSpeed: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalBookFreePalette.current
    val speeds = remember { listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.menuSurface,
        contentColor = palette.textPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (speed in speeds.take(4)) {
                    SpeedChip(
                        speed = speed,
                        selected = kotlin.math.abs(currentSpeed - speed) < 0.05f,
                        onClick = {
                            onSelectSpeed(speed)
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (speed in speeds.drop(4)) {
                    SpeedChip(
                        speed = speed,
                        selected = kotlin.math.abs(currentSpeed - speed) < 0.05f,
                        onClick = {
                            onSelectSpeed(speed)
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SpeedChip(
    speed: Float,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalBookFreePalette.current
    val label = if (speed % 1f == 0f) "${speed.toInt()}.0x" else "${speed}x"
    Box(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) palette.textPrimary else palette.surfaceColor)
            .border(1.dp, if (selected) palette.textPrimary else palette.borderSubtle, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) palette.appBackground else palette.textPrimary
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SleepTimerSheet(
    remainingMs: Long?,
    onSelectMinutes: (Int?) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalBookFreePalette.current
    val presets = remember { listOf<Int?>(null, 5, 10, 15, 30, 45, 60) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.menuSurface,
        contentColor = palette.textPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Sleep Timer",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary
            )
            if (remainingMs != null && remainingMs > 0L) {
                Text(
                    text = "Stopping in ${AudiobookSyncController.formatMs(remainingMs)}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.audioAccent
                )
            }
            for (mins in presets) {
                val label = if (mins == null) "Off" else "$mins minutes"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.surfaceColor)
                        .border(1.dp, palette.borderSubtle, RoundedCornerShape(12.dp))
                        .clickable {
                            onSelectMinutes(mins)
                            onDismiss()
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(label, fontSize = 14.5.sp, color = palette.textPrimary)
                    if (mins == null && remainingMs == null) {
                        Text("Active", fontSize = 12.sp, color = palette.textMuted)
                    }
                }
            }
        }
    }
}

private sealed interface MappingSheetTarget {
    val displayTitle: String
    val groupId: String
    val trackId: String

    data class TrackTarget(
        val group: AudiobookGroup,
        val track: AudiobookTrack,
        val parentCategoryOverride: AudiobookChapterMapping?
    ) : MappingSheetTarget {
        override val displayTitle: String get() = track.title
        override val groupId: String get() = group.id
        override val trackId: String get() = track.id
    }

    data class CategoryTarget(
        val group: AudiobookGroup,
        val trackCount: Int
    ) : MappingSheetTarget {
        override val displayTitle: String get() = group.title
        override val groupId: String get() = group.id
        override val trackId: String get() = ""
    }
}

private sealed interface RenameSheetTarget {
    val currentTitle: String
    val label: String

    data class Category(val group: AudiobookGroup) : RenameSheetTarget {
        override val currentTitle: String get() = group.title
        override val label: String get() = "Rename Category"
    }

    data class Track(val track: AudiobookTrack) : RenameSheetTarget {
        override val currentTitle: String get() = track.title
        override val label: String get() = "Rename Chapter"
    }
}

/**
 * Minimalist Audiobook Chapters sheet modeled after the Stitch "Chapters List Screen (Minimalist)" design:
 * - Left-aligned bold "Chapters" title with matching "+" (Import Audio) and "⋮" overflow menu
 *   (Auto-Sync, Add Category, Sync Anchor, Auto-Match, Word Highlighting Pack, Reorder Chapters).
 * - Divider-free, mapping-free single-line rows (Title + compact duration + "⋮" menu) with a subtle
 *   elevated rounded pill for the active track. All mapping details are kept inside "Edit Mapping" /
 *   "Map to Content" via each row's or category's "⋮" menu.
 * - Interactive drag-to-reorder across top-level chapters and embedded categories.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun AudiobookManagerSheet(
    audiobookState: AudiobookUiState,
    bookChapters: List<SyncChapter>,
    isPdfBook: Boolean,
    totalPdfPages: Int,
    currentBookPageIndex: Int,
    currentBookCharOffset: Int,
    onImportAudioFiles: (targetGroupId: String?) -> Unit,
    onCreateGroup: (title: String) -> Unit,
    onRenameGroup: (groupId: String, newTitle: String) -> Unit,
    onRenameTrack: (trackId: String, newTitle: String) -> Unit,
    onToggleGroupCollapsed: (groupId: String, collapsed: Boolean) -> Unit,
    onApplyReorderedStructure: (List<ReorderedAudioEntry>) -> Unit,
    onDeleteGroup: (groupId: String) -> Unit,
    onPlayTrack: (trackId: String) -> Unit,
    onDeleteTrack: (track: AudiobookTrack) -> Unit,
    onAutoMatchChapters: () -> Unit,
    onSaveMapping: (
        groupId: String,
        trackId: String,
        chapterTitle: String,
        startPage: Int,
        endPage: Int,
        startChar: Int,
        endChar: Int
    ) -> Unit,
    onRemoveMapping: (mappingId: String) -> Unit,
    onCalibrateSyncHere: () -> Unit,
    onClearAnchors: (mappingId: String) -> Unit,
    onDownloadLocalPack: () -> Unit,
    onImportLocalPackFile: () -> Unit,
    onDeleteLocalPack: () -> Unit,
    onAlignChapterLocal: (mappingId: String) -> Unit,
    onToggleFollowSync: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalBookFreePalette.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()

    var isReorderMode by remember { mutableStateOf(false) }
    var showHeaderMenu by remember { mutableStateOf(false) }
    var showWordPackSheet by remember { mutableStateOf(false) }
    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var newGroupTitle by remember { mutableStateOf("") }
    var mappingTarget by remember { mutableStateOf<MappingSheetTarget?>(null) }
    var renameTarget by remember { mutableStateOf<RenameSheetTarget?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteConfirmCategory by remember { mutableStateOf<Pair<AudiobookGroup, Int>?>(null) }

    val latestIsReorderMode by rememberUpdatedState(isReorderMode)
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { targetValue ->
            if (latestIsReorderMode && targetValue == SheetValue.Hidden) false else true
        }
    )

    val groupMappingsByGroupId = remember(audiobookState.mappings) {
        audiobookState.mappings.filter { it.isCategoryLevel }.associateBy { it.groupId }
    }
    val trackMappingsByTrackId = remember(audiobookState.mappings) {
        audiobookState.mappings.filter { it.isTrackLevel }.associateBy { it.trackId }
    }
    val tracksByGroup = remember(audiobookState.tracks) {
        audiobookState.tracks.groupBy { it.groupId }
    }
    val collapsedCategoryTracks = remember(audiobookState.groups, tracksByGroup) {
        audiobookState.groups
            .filter { it.isCollapsed }
            .associate { it.id to tracksByGroup[it.id].orEmpty() }
    }

    val computedRows = remember(audiobookState.groups, audiobookState.tracks, isReorderMode) {
        buildAudiobookListRows(
            groups = audiobookState.groups,
            tracks = audiobookState.tracks,
            isReorderMode = isReorderMode
        )
    }
    val normalSections = remember(audiobookState.groups, audiobookState.tracks) {
        buildAudiobookNormalSections(
            groups = audiobookState.groups,
            tracks = audiobookState.tracks
        )
    }

    var reorderRows by remember { mutableStateOf(computedRows) }
    var draggingKey by remember { mutableStateOf<String?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    // Keep live working list synchronized whenever not actively dragging a finger
    LaunchedEffect(computedRows, draggingKey) {
        if (draggingKey == null) {
            reorderRows = computedRows
        }
    }

    val displayedRows = if (isReorderMode) reorderRows else computedRows
    val isListEmpty = if (isReorderMode) displayedRows.isEmpty() else normalSections.isEmpty()
    val listState = rememberLazyListState()
    val categoryDragStepPx = with(density) { 52.dp.toPx() }
    val autoScrollEdgePx = with(density) { 48.dp.toPx() }
    val autoScrollStepPx = with(density) { 12.dp.toPx() }

    val latestCollapsedTracks by rememberUpdatedState(collapsedCategoryTracks)
    val latestOnApplyReorder by rememberUpdatedState(onApplyReorderedStructure)
    val latestComputedRows by rememberUpdatedState(computedRows)

    ModalBottomSheet(
        onDismissRequest = {
            if (isReorderMode) {
                isReorderMode = false
                draggingKey = null
                dragOffsetY = 0f
            } else {
                onDismiss()
            }
        },
        modifier = Modifier.fillMaxHeight(0.92f),
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = palette.chaptersSheetSurface,
        contentColor = palette.textPrimary,
        tonalElevation = 0.dp,
        dragHandle = { MinimalSheetDragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
        ) {
            // =================================================================
            // STITCH MINIMALIST HEADER: Bold "Chapters" on left, "+" & "⋮" on right
            // =================================================================
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(top = 2.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (isReorderMode) {
                    Text(
                        text = "Reorder",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp,
                        color = palette.textPrimary
                    )

                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(palette.audioAccent.copy(alpha = 0.16f))
                            .clickable {
                                isReorderMode = false
                                draggingKey = null
                                dragOffsetY = 0f
                            }
                            .padding(horizontal = 16.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Done",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.audioAccent
                        )
                    }
                } else {
                    Text(
                        text = "Chapters",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp,
                        color = if (palette.isDark) Color.White.copy(alpha = 0.95f) else palette.textPrimary,
                        maxLines = 1
                    )

                    val headerIconColor = if (palette.isDark) Color(0xFFD4D4D8) else palette.textSecondary
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        // Add / Import Audio icon button (exact same size & color as overflow icon)
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .clickable { onImportAudioFiles(null) },
                            contentAlignment = Alignment.Center
                        ) {
                            PlusIcon(
                                color = headerIconColor,
                                size = 20.dp
                            )
                        }

                        // Header More Options button (three vertical dots matching Stitch design)
                        Box {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .clickable { showHeaderMenu = true },
                                contentAlignment = Alignment.Center
                            ) {
                                MoreDotsIcon(
                                    color = headerIconColor,
                                    vertical = true,
                                    size = 20.dp
                                )
                            }

                            DropdownMenu(
                                expanded = showHeaderMenu,
                                onDismissRequest = { showHeaderMenu = false },
                                containerColor = palette.sheetDropdownSurface,
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Auto-Sync",
                                                fontSize = 14.sp,
                                                color = palette.textPrimary
                                            )
                                            Spacer(modifier = Modifier.width(16.dp))
                                            Text(
                                                text = if (audiobookState.followSyncEnabled) "On" else "Off",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (audiobookState.followSyncEnabled) palette.audioAccent else palette.textMuted
                                            )
                                        }
                                    },
                                    onClick = {
                                        onToggleFollowSync(!audiobookState.followSyncEnabled)
                                        showHeaderMenu = false
                                    }
                                )

                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Add Category",
                                            fontSize = 14.sp,
                                            color = palette.textPrimary
                                        )
                                    },
                                    onClick = {
                                        showHeaderMenu = false
                                        val catCount = audiobookState.groups.count { it.isCategory }
                                        newGroupTitle = "Part ${catCount + 1}"
                                        showCreateGroupDialog = true
                                    }
                                )

                                DropdownMenuItem(
                                    enabled = audiobookState.hasAudio,
                                    text = {
                                        Column {
                                            Text(
                                                text = "Sync Anchor",
                                                fontSize = 14.sp,
                                                color = if (audiobookState.hasAudio) palette.textPrimary else palette.textMuted
                                            )
                                            Text(
                                                text = "Pin current audio to this page",
                                                fontSize = 11.5.sp,
                                                color = palette.textMuted
                                            )
                                        }
                                    },
                                    onClick = {
                                        showHeaderMenu = false
                                        onCalibrateSyncHere()
                                    }
                                )

                                DropdownMenuItem(
                                    enabled = audiobookState.hasAudio && bookChapters.isNotEmpty(),
                                    text = {
                                        Column {
                                            Text(
                                                text = "Auto-Match",
                                                fontSize = 14.sp,
                                                color = if (audiobookState.hasAudio && bookChapters.isNotEmpty()) {
                                                    palette.textPrimary
                                                } else {
                                                    palette.textMuted
                                                }
                                            )
                                            Text(
                                                text = "Match audio to book contents",
                                                fontSize = 11.5.sp,
                                                color = palette.textMuted
                                            )
                                        }
                                    },
                                    onClick = {
                                        showHeaderMenu = false
                                        onAutoMatchChapters()
                                    }
                                )

                                HorizontalDivider(color = palette.borderSubtle.copy(alpha = 0.65f))

                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Word Highlighting Pack",
                                                fontSize = 14.sp,
                                                color = palette.textPrimary
                                            )
                                            Spacer(modifier = Modifier.width(12.dp))
                                            val dl = audiobookState.localPackDownloadProgress
                                            val badge = when {
                                                dl != null -> "$dl%"
                                                audiobookState.isLocalPackInstalled -> "Installed"
                                                else -> "Optional"
                                            }
                                            val badgeColor = when {
                                                dl != null -> palette.audioAccent
                                                audiobookState.isLocalPackInstalled -> Color(0xFF22C55E)
                                                else -> palette.textMuted
                                            }
                                            Text(
                                                text = badge,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = badgeColor
                                            )
                                        }
                                    },
                                    onClick = {
                                        showHeaderMenu = false
                                        showWordPackSheet = true
                                    }
                                )

                                if (audiobookState.groups.isNotEmpty()) {
                                    HorizontalDivider(color = palette.borderSubtle.copy(alpha = 0.65f))
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "Reorder Chapters",
                                                fontSize = 14.sp,
                                                color = palette.textPrimary
                                            )
                                        },
                                        onClick = {
                                            showHeaderMenu = false
                                            isReorderMode = true
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // =================================================================
            // STITCH CHAPTERS LIST (Fixed near-full height, downward category reveal)
            // =================================================================
            if (isListEmpty) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 28.dp)
                            .padding(bottom = 56.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "No audio chapters",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.textPrimary
                        )
                        Text(
                            text = "Tap + to import audio files for this book.",
                            fontSize = 13.sp,
                            color = palette.textMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 4.dp,
                        bottom = 28.dp
                    )
                ) {
                    if (!isReorderMode) {
                        items(
                            items = normalSections,
                            key = { section -> section.stableKey },
                            contentType = { section ->
                                when (section) {
                                    is AudiobookNormalSection.StandaloneTrack -> "audio_track"
                                    is AudiobookNormalSection.CategoryBlock -> "category_block"
                                }
                            }
                        ) { section ->
                            when (section) {
                                is AudiobookNormalSection.StandaloneTrack -> {
                                    AudiobookBoundTrackRow(
                                        group = section.group,
                                        track = section.track,
                                        isEmbedded = false,
                                        isReorderMode = false,
                                        audiobookState = audiobookState,
                                        groupMappingsByGroupId = groupMappingsByGroupId,
                                        trackMappingsByTrackId = trackMappingsByTrackId,
                                        rowModifier = Modifier,
                                        dragHandleModifier = Modifier,
                                        onPlayTrack = onPlayTrack,
                                        onLongPressEnterReorder = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            isReorderMode = true
                                        },
                                        onOpenMapping = { target -> mappingTarget = target },
                                        onAlignChapterLocal = onAlignChapterLocal,
                                        onOpenWordPackSheet = { showWordPackSheet = true },
                                        onEnterReorder = { isReorderMode = true },
                                        onRenameTrack = { tr ->
                                            renameTarget = RenameSheetTarget.Track(tr)
                                            renameText = tr.title
                                        },
                                        onDeleteTrack = onDeleteTrack
                                    )
                                }

                                is AudiobookNormalSection.CategoryBlock -> {
                                    val catMapping = groupMappingsByGroupId[section.group.id]
                                    val catAlignment = catMapping?.let { audiobookState.alignments[it.id] }
                                    val containsActiveTrack = audiobookState.activeGroupId == section.group.id

                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        CleanCategoryHeaderRow(
                                            group = section.group,
                                            totalDurationMs = section.totalDurationMs,
                                            alignmentStatus = catAlignment?.status ?: AlignmentStatus.NONE,
                                            isActiveCollapsed = section.group.isCollapsed && containsActiveTrack,
                                            isReorderMode = false,
                                            isLocalPackInstalled = audiobookState.isLocalPackInstalled,
                                            hasCategoryMapping = catMapping != null,
                                            rowModifier = Modifier,
                                            dragHandleModifier = Modifier,
                                            onToggleCollapse = {
                                                onToggleGroupCollapsed(section.group.id, !section.group.isCollapsed)
                                            },
                                            onMapCategory = {
                                                mappingTarget = MappingSheetTarget.CategoryTarget(
                                                    group = section.group,
                                                    trackCount = section.tracks.size
                                                )
                                            },
                                            onAlignCategory = {
                                                if (catMapping != null) {
                                                    if (audiobookState.isLocalPackInstalled) {
                                                        onAlignChapterLocal(catMapping.id)
                                                    } else {
                                                        showWordPackSheet = true
                                                    }
                                                }
                                            },
                                            onImportIntoCategory = { onImportAudioFiles(section.group.id) },
                                            onReorder = { isReorderMode = true },
                                            onRename = {
                                                renameTarget = RenameSheetTarget.Category(section.group)
                                                renameText = section.group.title
                                            },
                                            onDelete = {
                                                if (section.tracks.isNotEmpty()) {
                                                    deleteConfirmCategory = section.group to section.tracks.size
                                                } else {
                                                    onDeleteGroup(section.group.id)
                                                }
                                            }
                                        )

                                        AnimatedVisibility(
                                            visible = !section.group.isCollapsed,
                                            enter = expandVertically(
                                                animationSpec = tween(
                                                    durationMillis = 240,
                                                    easing = FastOutSlowInEasing
                                                ),
                                                expandFrom = Alignment.Top
                                            ) + fadeIn(
                                                animationSpec = tween(
                                                    durationMillis = 200,
                                                    easing = FastOutSlowInEasing
                                                )
                                            ),
                                            exit = shrinkVertically(
                                                animationSpec = tween(
                                                    durationMillis = 200,
                                                    easing = FastOutSlowInEasing
                                                ),
                                                shrinkTowards = Alignment.Top
                                            ) + fadeOut(
                                                animationSpec = tween(
                                                    durationMillis = 150,
                                                    easing = FastOutSlowInEasing
                                                )
                                            )
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(top = 4.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                if (section.tracks.isEmpty()) {
                                                    EmptyCategoryPlaceholderRow(
                                                        groupTitle = section.group.title,
                                                        isReorderMode = false,
                                                        onClick = { onImportAudioFiles(section.group.id) }
                                                    )
                                                } else {
                                                    for (track in section.tracks) {
                                                        key(track.id) {
                                                            AudiobookBoundTrackRow(
                                                                group = section.group,
                                                                track = track,
                                                                isEmbedded = true,
                                                                isReorderMode = false,
                                                                audiobookState = audiobookState,
                                                                groupMappingsByGroupId = groupMappingsByGroupId,
                                                                trackMappingsByTrackId = trackMappingsByTrackId,
                                                                rowModifier = Modifier,
                                                                dragHandleModifier = Modifier,
                                                                onPlayTrack = onPlayTrack,
                                                                onLongPressEnterReorder = {
                                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                    isReorderMode = true
                                                                },
                                                                onOpenMapping = { target -> mappingTarget = target },
                                                                onAlignChapterLocal = onAlignChapterLocal,
                                                                onOpenWordPackSheet = { showWordPackSheet = true },
                                                                onEnterReorder = { isReorderMode = true },
                                                                onRenameTrack = { tr ->
                                                                    renameTarget = RenameSheetTarget.Track(tr)
                                                                    renameText = tr.title
                                                                },
                                                                onDeleteTrack = onDeleteTrack
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        itemsIndexed(
                            items = displayedRows,
                            key = { _, row -> row.stableKey },
                            contentType = { _, row ->
                                when (row) {
                                    is AudiobookListRow.StandaloneTrack,
                                    is AudiobookListRow.CategoryTrack -> "audio_track"
                                    is AudiobookListRow.CategoryHeader -> "category_header"
                                    is AudiobookListRow.EmptyCategoryPlaceholder -> "empty_category"
                                    is AudiobookListRow.CategoryEndMarker -> "category_end"
                                }
                            }
                        ) { _, row ->
                            val isDraggingThis = draggingKey == row.stableKey

                            fun buildDragModifier(rowKey: String, isCategoryRow: Boolean): Modifier {
                                if (!isReorderMode) return Modifier
                                return Modifier.pointerInput(rowKey, isReorderMode) {
                                    detectDragGestures(
                                        onDragStart = {
                                            draggingKey = rowKey
                                            dragOffsetY = 0f
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        },
                                        onDragEnd = {
                                            val finalRows = reorderRows
                                            draggingKey = null
                                            dragOffsetY = 0f
                                            val entries = extractReorderedEntries(finalRows, latestCollapsedTracks)
                                            latestOnApplyReorder(entries)
                                        },
                                        onDragCancel = {
                                            draggingKey = null
                                            dragOffsetY = 0f
                                            reorderRows = latestComputedRows
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            if (draggingKey != rowKey) return@detectDragGestures
                                            dragOffsetY += dragAmount.y

                                            val currentIdx = reorderRows.indexOfFirst { it.stableKey == rowKey }
                                            if (currentIdx < 0) return@detectDragGestures

                                            val visibleItems = listState.layoutInfo.visibleItemsInfo
                                            val myInfo = visibleItems.firstOrNull { it.key == rowKey }

                                            if (isCategoryRow) {
                                                if (abs(dragOffsetY) >= categoryDragStepPx) {
                                                    val movingDown = dragOffsetY > 0f
                                                    val targetIdx = if (movingDown) {
                                                        (currentIdx + 1).coerceAtMost(reorderRows.lastIndex)
                                                    } else {
                                                        (currentIdx - 1).coerceAtLeast(0)
                                                    }
                                                    val (nextRows, newIdx) = moveRowInReorderList(
                                                        rows = reorderRows,
                                                        fromIndex = currentIdx,
                                                        targetIndex = targetIdx,
                                                        collapsedCategoryTracks = latestCollapsedTracks
                                                    )
                                                    if (newIdx != currentIdx) {
                                                        reorderRows = nextRows
                                                        dragOffsetY = 0f
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    }
                                                }
                                            } else if (myInfo != null) {
                                                val draggedCenter = myInfo.offset + myInfo.size / 2f + dragOffsetY
                                                val viewportStart = listState.layoutInfo.viewportStartOffset
                                                val viewportEnd = listState.layoutInfo.viewportEndOffset
                                                if (draggedCenter < viewportStart + autoScrollEdgePx) {
                                                    coroutineScope.launch { listState.scrollBy(-autoScrollStepPx) }
                                                } else if (draggedCenter > viewportEnd - autoScrollEdgePx) {
                                                    coroutineScope.launch { listState.scrollBy(autoScrollStepPx) }
                                                }

                                                val targetInfo = visibleItems.firstOrNull { candidate ->
                                                    candidate.key != rowKey &&
                                                        draggedCenter in candidate.offset.toFloat()..(candidate.offset + candidate.size).toFloat()
                                                }
                                                if (targetInfo != null) {
                                                    val targetIdx = targetInfo.index.coerceIn(0, reorderRows.lastIndex)
                                                    val movingDown = targetIdx > currentIdx && draggedCenter > targetInfo.offset + targetInfo.size * 0.45f
                                                    val movingUp = targetIdx < currentIdx && draggedCenter < targetInfo.offset + targetInfo.size * 0.55f
                                                    if (movingDown || movingUp) {
                                                        val oldOffset = myInfo.offset
                                                        val (nextRows, newIdx) = moveRowInReorderList(
                                                            rows = reorderRows,
                                                            fromIndex = currentIdx,
                                                            targetIndex = targetIdx,
                                                            collapsedCategoryTracks = latestCollapsedTracks
                                                        )
                                                        if (newIdx != currentIdx) {
                                                            reorderRows = nextRows
                                                            dragOffsetY -= (targetInfo.offset - oldOffset).toFloat()
                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    )
                                }
                            }

                            val liftModifier = Modifier
                                .zIndex(if (isDraggingThis) 2f else 0f)
                                .graphicsLayer {
                                    if (isDraggingThis) {
                                        translationY = dragOffsetY
                                        scaleX = 1.015f
                                        scaleY = 1.015f
                                        shadowElevation = 18f
                                    }
                                }
                                .then(
                                    if (isDraggingThis) {
                                        Modifier
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(palette.chaptersActiveCardBg)
                                    } else {
                                        Modifier
                                    }
                                )

                            when (row) {
                                is AudiobookListRow.StandaloneTrack,
                                is AudiobookListRow.CategoryTrack -> {
                                    val isEmbedded = row is AudiobookListRow.CategoryTrack
                                    val track = when (row) {
                                        is AudiobookListRow.StandaloneTrack -> row.track
                                        is AudiobookListRow.CategoryTrack -> row.track
                                    }
                                    val group = when (row) {
                                        is AudiobookListRow.StandaloneTrack -> row.group
                                        is AudiobookListRow.CategoryTrack -> row.group
                                    }

                                    AudiobookBoundTrackRow(
                                        group = group,
                                        track = track,
                                        isEmbedded = isEmbedded,
                                        isReorderMode = true,
                                        audiobookState = audiobookState,
                                        groupMappingsByGroupId = groupMappingsByGroupId,
                                        trackMappingsByTrackId = trackMappingsByTrackId,
                                        rowModifier = liftModifier,
                                        dragHandleModifier = buildDragModifier(row.stableKey, isCategoryRow = false),
                                        onPlayTrack = onPlayTrack,
                                        onLongPressEnterReorder = {},
                                        onOpenMapping = { target -> mappingTarget = target },
                                        onAlignChapterLocal = onAlignChapterLocal,
                                        onOpenWordPackSheet = { showWordPackSheet = true },
                                        onEnterReorder = { isReorderMode = true },
                                        onRenameTrack = { tr ->
                                            renameTarget = RenameSheetTarget.Track(tr)
                                            renameText = tr.title
                                        },
                                        onDeleteTrack = onDeleteTrack
                                    )
                                }

                                is AudiobookListRow.CategoryHeader -> {
                                    val catMapping = groupMappingsByGroupId[row.group.id]
                                    val catAlignment = catMapping?.let { audiobookState.alignments[it.id] }
                                    val containsActiveTrack = audiobookState.activeGroupId == row.group.id

                                    CleanCategoryHeaderRow(
                                        group = row.group,
                                        totalDurationMs = row.totalDurationMs,
                                        alignmentStatus = catAlignment?.status ?: AlignmentStatus.NONE,
                                        isActiveCollapsed = row.group.isCollapsed && containsActiveTrack,
                                        isReorderMode = true,
                                        isLocalPackInstalled = audiobookState.isLocalPackInstalled,
                                        hasCategoryMapping = catMapping != null,
                                        rowModifier = liftModifier,
                                        dragHandleModifier = buildDragModifier(row.stableKey, isCategoryRow = true),
                                        onToggleCollapse = {
                                            onToggleGroupCollapsed(row.group.id, !row.group.isCollapsed)
                                        },
                                        onMapCategory = {
                                            mappingTarget = MappingSheetTarget.CategoryTarget(
                                                group = row.group,
                                                trackCount = row.trackCount
                                            )
                                        },
                                        onAlignCategory = {
                                            if (catMapping != null) {
                                                if (audiobookState.isLocalPackInstalled) {
                                                    onAlignChapterLocal(catMapping.id)
                                                } else {
                                                    showWordPackSheet = true
                                                }
                                            }
                                        },
                                        onImportIntoCategory = { onImportAudioFiles(row.group.id) },
                                        onReorder = { isReorderMode = true },
                                        onRename = {
                                            renameTarget = RenameSheetTarget.Category(row.group)
                                            renameText = row.group.title
                                        },
                                        onDelete = {
                                            if (row.trackCount > 0) {
                                                deleteConfirmCategory = row.group to row.trackCount
                                            } else {
                                                onDeleteGroup(row.group.id)
                                            }
                                        }
                                    )
                                }

                                is AudiobookListRow.EmptyCategoryPlaceholder -> {
                                    EmptyCategoryPlaceholderRow(
                                        groupTitle = row.group.title,
                                        isReorderMode = true,
                                        onClick = {}
                                    )
                                }

                                is AudiobookListRow.CategoryEndMarker -> {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 20.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        HorizontalDivider(
                                            modifier = Modifier.weight(1f),
                                            color = palette.audioAccent.copy(alpha = 0.28f)
                                        )
                                        Text(
                                            text = "End of ${row.group.title}",
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = palette.textMuted
                                        )
                                        HorizontalDivider(
                                            modifier = Modifier.weight(1f),
                                            color = palette.audioAccent.copy(alpha = 0.28f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // =========================================================================
    // SECONDARY SHEET: Word Highlighting Pack (Download Pack / Import .onnx)
    // =========================================================================
    if (showWordPackSheet) {
        WordHighlightingPackSheet(
            isInstalled = audiobookState.isLocalPackInstalled,
            downloadProgress = audiobookState.localPackDownloadProgress,
            statusNotice = audiobookState.statusNotice,
            onDownloadPack = onDownloadLocalPack,
            onImportOnnx = onImportLocalPackFile,
            onDeletePack = onDeleteLocalPack,
            onDismiss = { showWordPackSheet = false }
        )
    }

    // =========================================================================
    // SECONDARY SHEET: Minimalist "Link to Book" Range & Page Sheet (Stitch design)
    // =========================================================================
    mappingTarget?.let { target ->
        val existingMapping = when (target) {
            is MappingSheetTarget.CategoryTarget -> groupMappingsByGroupId[target.groupId]
            is MappingSheetTarget.TrackTarget -> trackMappingsByTrackId[target.trackId]
                ?: if (!target.group.isCategory) groupMappingsByGroupId[target.groupId] else null
        }
        val parentOverrideCategoryTitle = if (target is MappingSheetTarget.TrackTarget && target.parentCategoryOverride != null) {
            target.group.title
        } else {
            null
        }
        AudiobookRangeMapSheet(
            targetTitle = target.displayTitle,
            targetGroupId = target.groupId,
            targetTrackId = target.trackId,
            isCategoryTarget = target is MappingSheetTarget.CategoryTarget,
            parentOverrideCategoryTitle = parentOverrideCategoryTitle,
            existingMapping = existingMapping,
            allMappings = audiobookState.mappings,
            allGroups = audiobookState.groups,
            allTracks = audiobookState.tracks,
            bookChapters = bookChapters,
            isPdfBook = isPdfBook,
            totalBookPages = totalPdfPages,
            currentBookPageIndex = currentBookPageIndex,
            currentBookCharOffset = currentBookCharOffset,
            onSave = { title, startP, endP, startC, endC ->
                onSaveMapping(target.groupId, target.trackId, title, startP, endP, startC, endC)
                mappingTarget = null
            },
            onRemoveMapping = {
                if (existingMapping != null) onRemoveMapping(existingMapping.id)
                mappingTarget = null
            },
            onClearAnchors = {
                if (existingMapping != null) onClearAnchors(existingMapping.id)
            },
            onDismiss = { mappingTarget = null }
        )
    }

    // Create Category Dialog
    if (showCreateGroupDialog) {
        AlertDialog(
            onDismissRequest = { showCreateGroupDialog = false },
            containerColor = palette.menuSurface,
            title = { Text("Add Category", fontWeight = FontWeight.SemiBold) },
            text = {
                OutlinedTextField(
                    value = newGroupTitle,
                    onValueChange = { newGroupTitle = it },
                    label = { Text("Category Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    onCreateGroup(newGroupTitle)
                    showCreateGroupDialog = false
                }) { Text("Add") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateGroupDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Rename Dialog (Chapter or Category)
    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = palette.menuSurface,
            title = { Text(target.label, fontWeight = FontWeight.SemiBold) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    when (target) {
                        is RenameSheetTarget.Category -> onRenameGroup(target.group.id, renameText)
                        is RenameSheetTarget.Track -> onRenameTrack(target.track.id, renameText)
                    }
                    renameTarget = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            }
        )
    }

    // Delete Non-Empty Category Confirmation
    deleteConfirmCategory?.let { (grp, count) ->
        AlertDialog(
            onDismissRequest = { deleteConfirmCategory = null },
            containerColor = palette.menuSurface,
            title = { Text("Delete \"${grp.title}\"?", fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    text = "This will remove the category and its $count embedded audio chapter${if (count == 1) "" else "s"} from this book.",
                    fontSize = 13.5.sp,
                    color = palette.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteGroup(grp.id)
                        deleteConfirmCategory = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFEF4444),
                        contentColor = Color.White
                    )
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmCategory = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun AudiobookBoundTrackRow(
    group: AudiobookGroup,
    track: AudiobookTrack,
    isEmbedded: Boolean,
    isReorderMode: Boolean,
    audiobookState: AudiobookUiState,
    groupMappingsByGroupId: Map<String, AudiobookChapterMapping>,
    trackMappingsByTrackId: Map<String, AudiobookChapterMapping>,
    rowModifier: Modifier,
    dragHandleModifier: Modifier,
    onPlayTrack: (String) -> Unit,
    onLongPressEnterReorder: () -> Unit,
    onOpenMapping: (MappingSheetTarget) -> Unit,
    onAlignChapterLocal: (String) -> Unit,
    onOpenWordPackSheet: () -> Unit,
    onEnterReorder: () -> Unit,
    onRenameTrack: (AudiobookTrack) -> Unit,
    onDeleteTrack: (AudiobookTrack) -> Unit
) {
    val parentCatMapping = if (isEmbedded) groupMappingsByGroupId[group.id] else null
    val ownTrackMapping = if (isEmbedded) {
        trackMappingsByTrackId[track.id]
    } else {
        AudiobookMappingResolver.resolveForTrack(track, audiobookState.mappings)
    }
    val effectiveMapping = parentCatMapping ?: ownTrackMapping
    val alignment = if (parentCatMapping == null) {
        ownTrackMapping?.let { audiobookState.alignments[it.id] }
    } else {
        null
    }
    val isActive = track.id == audiobookState.activeTrackId

    CleanChapterTrackRow(
        displayTitle = track.title.ifBlank { "Audio Track" },
        durationMs = track.effectiveDurationMs,
        isOverriddenByCategory = parentCatMapping != null,
        alignmentStatus = alignment?.status ?: AlignmentStatus.NONE,
        isActive = isActive,
        isEmbeddedInCategory = isEmbedded,
        isReorderMode = isReorderMode,
        isLocalPackInstalled = audiobookState.isLocalPackInstalled,
        hasOwnMapping = parentCatMapping == null && ownTrackMapping != null,
        rowModifier = rowModifier,
        dragHandleModifier = dragHandleModifier,
        onPlay = { onPlayTrack(track.id) },
        onLongPressEnterReorder = onLongPressEnterReorder,
        onMap = {
            onOpenMapping(
                MappingSheetTarget.TrackTarget(
                    group = group,
                    track = track,
                    parentCategoryOverride = parentCatMapping
                )
            )
        },
        onAlignWords = {
            if (parentCatMapping == null && effectiveMapping != null) {
                if (audiobookState.isLocalPackInstalled) {
                    onAlignChapterLocal(effectiveMapping.id)
                } else {
                    onOpenWordPackSheet()
                }
            }
        },
        onReorder = onEnterReorder,
        onRename = { onRenameTrack(track) },
        onDelete = { onDeleteTrack(track) }
    )
}

@Composable
private fun EmptyCategoryPlaceholderRow(
    groupTitle: String,
    isReorderMode: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalBookFreePalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = !isReorderMode, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (isReorderMode) {
                "Drop here to add to $groupTitle"
            } else {
                "Empty · Tap to add audio"
            },
            fontSize = 12.sp,
            color = if (isReorderMode) palette.audioAccent else palette.textMuted.copy(alpha = 0.75f)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CleanChapterTrackRow(
    displayTitle: String,
    durationMs: Long,
    isOverriddenByCategory: Boolean,
    alignmentStatus: AlignmentStatus,
    isActive: Boolean,
    isEmbeddedInCategory: Boolean,
    isReorderMode: Boolean,
    isLocalPackInstalled: Boolean,
    hasOwnMapping: Boolean,
    rowModifier: Modifier,
    dragHandleModifier: Modifier,
    onPlay: () -> Unit,
    onLongPressEnterReorder: () -> Unit,
    onMap: () -> Unit,
    onAlignWords: () -> Unit,
    onReorder: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val palette = LocalBookFreePalette.current
    var showRowMenu by remember { mutableStateOf(false) }

    val rowShape = RoundedCornerShape(16.dp)
    val titleColor = when {
        isActive -> if (palette.isDark) Color.White else palette.textPrimary
        palette.isDark -> Color(0xFFE4E4E7)
        else -> palette.textPrimary.copy(alpha = 0.90f)
    }
    val durationColor = when {
        isActive -> if (palette.isDark) Color(0xFFA1A1AA) else palette.textSecondary
        palette.isDark -> Color(0xFF71717A)
        else -> palette.textMuted
    }
    val dotsColor = when {
        isActive -> if (palette.isDark) Color(0xFFA1A1AA) else palette.textSecondary
        palette.isDark -> Color(0xFF52525B)
        else -> palette.textMuted
    }

    Row(
        modifier = rowModifier
            .fillMaxWidth()
            .padding(start = if (isEmbeddedInCategory) 14.dp else 0.dp)
            .clip(rowShape)
            .background(if (isActive) palette.chaptersActiveCardBg else Color.Transparent)
            .then(
                if (!isReorderMode) {
                    Modifier.combinedClickable(
                        onClick = onPlay,
                        onLongClick = onLongPressEnterReorder
                    )
                } else {
                    Modifier
                }
            )
            .padding(
                start = 14.dp,
                end = 6.dp,
                top = if (isActive) 12.dp else 10.dp,
                bottom = if (isActive) 12.dp else 10.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = displayTitle,
                fontSize = 15.sp,
                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                letterSpacing = (-0.2).sp,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (durationMs > 0L) {
                Text(
                    text = formatCompactDuration(durationMs),
                    fontSize = 12.sp,
                    fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal,
                    color = durationColor,
                    maxLines = 1,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
            }
        }

        if (isReorderMode) {
            Box(
                modifier = dragHandleModifier
                    .size(38.dp)
                    .clip(CircleShape),
                contentAlignment = Alignment.Center
            ) {
                DragGripDotsIcon(color = palette.textSecondary, size = 18.dp)
            }
        } else {
            Box {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable { showRowMenu = true },
                    contentAlignment = Alignment.Center
                ) {
                    MoreDotsIcon(
                        color = dotsColor,
                        vertical = true,
                        size = 16.dp
                    )
                }

                DropdownMenu(
                    expanded = showRowMenu,
                    onDismissRequest = { showRowMenu = false },
                    containerColor = palette.sheetDropdownSurface,
                    shape = RoundedCornerShape(14.dp)
                ) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "Link to Book",
                                fontSize = 14.sp,
                                color = palette.textPrimary
                            )
                        },
                        onClick = {
                            showRowMenu = false
                            onMap()
                        }
                    )

                    if (hasOwnMapping && !isOverriddenByCategory &&
                        alignmentStatus != AlignmentStatus.RUNNING &&
                        alignmentStatus != AlignmentStatus.QUEUED
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (isLocalPackInstalled) {
                                        if (alignmentStatus == AlignmentStatus.READY) "Re-align Words" else "Align Words"
                                    } else {
                                        "Get Word Sync Pack"
                                    },
                                    fontSize = 14.sp,
                                    color = palette.audioAccent
                                )
                            },
                            onClick = {
                                showRowMenu = false
                                onAlignWords()
                            }
                        )
                    }

                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "Reorder / Move",
                                fontSize = 14.sp,
                                color = palette.textPrimary
                            )
                        },
                        onClick = {
                            showRowMenu = false
                            onReorder()
                        }
                    )

                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "Rename",
                                fontSize = 14.sp,
                                color = palette.textPrimary
                            )
                        },
                        onClick = {
                            showRowMenu = false
                            onRename()
                        }
                    )

                    HorizontalDivider(thickness = 0.5.dp, color = palette.sheetDividerColor)

                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "Delete",
                                fontSize = 14.sp,
                                color = Color(0xFFEF4444)
                            )
                        },
                        onClick = {
                            showRowMenu = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun CleanCategoryHeaderRow(
    group: AudiobookGroup,
    totalDurationMs: Long,
    alignmentStatus: AlignmentStatus,
    isActiveCollapsed: Boolean,
    isReorderMode: Boolean,
    isLocalPackInstalled: Boolean,
    hasCategoryMapping: Boolean,
    rowModifier: Modifier,
    dragHandleModifier: Modifier,
    onToggleCollapse: () -> Unit,
    onMapCategory: () -> Unit,
    onAlignCategory: () -> Unit,
    onImportIntoCategory: () -> Unit,
    onReorder: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val palette = LocalBookFreePalette.current
    var showCategoryMenu by remember { mutableStateOf(false) }

    val expanded = !group.isCollapsed
    val headerColorSpec = tween<Color>(durationMillis = 220, easing = FastOutSlowInEasing)
    val chevronColor by animateColorAsState(
        targetValue = when {
            expanded -> if (palette.isDark) Color(0xFFD4D4D8) else palette.textPrimary
            else -> if (palette.isDark) Color(0xFF71717A) else palette.textMuted
        },
        animationSpec = headerColorSpec,
        label = "cat_chevron_color"
    )
    val titleColor by animateColorAsState(
        targetValue = when {
            expanded -> if (palette.isDark) Color.White else palette.textPrimary
            else -> if (palette.isDark) Color(0xFFF4F4F5) else palette.textPrimary
        },
        animationSpec = headerColorSpec,
        label = "cat_title_color"
    )
    val durationColor by animateColorAsState(
        targetValue = when {
            expanded -> if (palette.isDark) Color(0xFFA1A1AA) else palette.textSecondary
            else -> if (palette.isDark) Color(0xFF71717A) else palette.textMuted
        },
        animationSpec = headerColorSpec,
        label = "cat_duration_color"
    )
    val rowBgColor by animateColorAsState(
        targetValue = if (isActiveCollapsed) palette.chaptersActiveCardBg else Color.Transparent,
        animationSpec = headerColorSpec,
        label = "cat_bg_color"
    )
    val dotsColor = if (palette.isDark) Color(0xFF71717A) else palette.textMuted

    Row(
        modifier = rowModifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(rowBgColor)
            .clickable(onClick = onToggleCollapse)
            .padding(
                start = 10.dp,
                end = 6.dp,
                top = 10.dp,
                bottom = if (expanded) 6.dp else 10.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(20.dp),
            contentAlignment = Alignment.Center
        ) {
            ChevronIcon(
                color = chevronColor,
                expanded = expanded,
                size = 15.dp
            )
        }
        Spacer(modifier = Modifier.width(12.dp))

        Row(
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = group.title,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.2).sp,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (totalDurationMs > 0L) {
                Text(
                    text = formatCompactDuration(totalDurationMs),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Normal,
                    color = durationColor,
                    maxLines = 1,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
            }
        }

        if (isReorderMode) {
            Box(
                modifier = dragHandleModifier
                    .size(38.dp)
                    .clip(CircleShape),
                contentAlignment = Alignment.Center
            ) {
                DragGripDotsIcon(color = palette.textPrimary, size = 18.dp)
            }
        } else {
            Box {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable { showCategoryMenu = true },
                    contentAlignment = Alignment.Center
                ) {
                    MoreDotsIcon(
                        color = dotsColor,
                        vertical = true,
                        size = 16.dp
                    )
                }

                DropdownMenu(
                    expanded = showCategoryMenu,
                    onDismissRequest = { showCategoryMenu = false },
                    containerColor = palette.sheetDropdownSurface,
                    shape = RoundedCornerShape(14.dp)
                ) {
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(
                                    text = "Link to Book",
                                    fontSize = 14.sp,
                                    color = palette.textPrimary
                                )
                                Text(
                                    text = "Overrides individual files inside",
                                    fontSize = 11.sp,
                                    color = palette.textMuted
                                )
                            }
                        },
                        onClick = {
                            showCategoryMenu = false
                            onMapCategory()
                        }
                    )

                    if (hasCategoryMapping &&
                        alignmentStatus != AlignmentStatus.RUNNING &&
                        alignmentStatus != AlignmentStatus.QUEUED
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (isLocalPackInstalled) "Align Category Words" else "Get Word Sync Pack",
                                    fontSize = 14.sp,
                                    color = palette.audioAccent
                                )
                            },
                            onClick = {
                                showCategoryMenu = false
                                onAlignCategory()
                            }
                        )
                    }

                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "Import Audio Here",
                                fontSize = 14.sp,
                                color = palette.textPrimary
                            )
                        },
                        onClick = {
                            showCategoryMenu = false
                            onImportIntoCategory()
                        }
                    )

                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "Reorder / Move",
                                fontSize = 14.sp,
                                color = palette.textPrimary
                            )
                        },
                        onClick = {
                            showCategoryMenu = false
                            onReorder()
                        }
                    )

                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "Rename Category",
                                fontSize = 14.sp,
                                color = palette.textPrimary
                            )
                        },
                        onClick = {
                            showCategoryMenu = false
                            onRename()
                        }
                    )

                    HorizontalDivider(thickness = 0.5.dp, color = palette.sheetDividerColor)

                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "Delete Category",
                                fontSize = 14.sp,
                                color = Color(0xFFEF4444)
                            )
                        },
                        onClick = {
                            showCategoryMenu = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

/**
 * Dedicated secondary sheet for the optional Local MMS-300M-FA ONNX Word Highlighting Pack.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WordHighlightingPackSheet(
    isInstalled: Boolean,
    downloadProgress: Int?,
    statusNotice: String?,
    onDownloadPack: () -> Unit,
    onImportOnnx: () -> Unit,
    onDeletePack: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalBookFreePalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = palette.chaptersSheetSurface,
        contentColor = palette.textPrimary,
        tonalElevation = 0.dp,
        dragHandle = { MinimalSheetDragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Word Highlighting Pack",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary
                    )
                    Text(
                        text = "Free · Offline Local ONNX (MMS-300M-FA)",
                        fontSize = 12.5.sp,
                        color = palette.textMuted
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(
                            if (isInstalled) Color(0xFF22C55E).copy(alpha = 0.16f)
                            else palette.surfaceColor
                        )
                        .border(
                            1.dp,
                            if (isInstalled) Color(0xFF22C55E).copy(alpha = 0.45f) else palette.borderSubtle,
                            CircleShape
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = when {
                            downloadProgress != null -> "$downloadProgress%"
                            isInstalled -> "Installed"
                            else -> "Optional"
                        },
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = when {
                            downloadProgress != null -> palette.audioAccent
                            isInstalled -> Color(0xFF22C55E)
                            else -> palette.textSecondary
                        }
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.surfaceColor)
                    .border(1.dp, palette.borderSubtle, RoundedCornerShape(14.dp))
                    .padding(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (downloadProgress != null) {
                        LinearProgressIndicator(
                            progress = { (downloadProgress / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                            color = palette.audioAccent
                        )
                        Text(
                            text = "Downloading Meta MMS-300M-FA pack ($downloadProgress%)...",
                            fontSize = 12.5.sp,
                            color = palette.textSecondary
                        )
                    } else if (isInstalled) {
                        Text(
                            text = "Ready for offline word-level highlighting across Arabic, English, and 1,000+ languages.",
                            fontSize = 13.sp,
                            color = palette.textPrimary
                        )
                        Text(
                            text = "Mapped chapters align automatically in the background when played, or manually via each chapter's menu.",
                            fontSize = 12.sp,
                            color = palette.textMuted
                        )
                    } else {
                        Text(
                            text = "Instant page sync already works right now with 0 MB download.",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.textPrimary
                        )
                        Text(
                            text = "Download Meta MMS-300M-FA (~95 MB) on demand—or import a local .onnx model file—to enable live word-by-word highlighting during audiobook playback.",
                            fontSize = 12.5.sp,
                            color = palette.textSecondary
                        )
                    }

                    if (!statusNotice.isNullOrBlank() && downloadProgress == null) {
                        Text(
                            text = statusNotice,
                            fontSize = 11.5.sp,
                            color = palette.textMuted
                        )
                    }
                }
            }

            if (downloadProgress == null) {
                if (isInstalled) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onImportOnnx,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Replace .onnx", fontSize = 13.sp)
                        }
                        OutlinedButton(
                            onClick = onDeletePack,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = Color(0xFFEF4444)
                            )
                        ) {
                            Text("Remove Pack", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onDownloadPack,
                            modifier = Modifier.weight(1.2f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.audioAccent,
                                contentColor = palette.onAudioAccent
                            )
                        ) {
                            Text("Download Pack", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = onImportOnnx,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Import .onnx", fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

private enum class PagePickerEndpoint {
    START,
    END
}

/**
 * Minimalist "Link to Book" Bottom Sheet modeled on the Stitch `second toc` design:
 * - Fixed near-full height (~92%) with unified header ("Link to Book" + target name), conditional red
 *   "Unlink" pill (only when already linked), and top-right "Save" action.
 * - Conditional amber warning banner displayed ONLY when an overlap, category-override-of-children,
 *   or parent-category-override warning applies (hidden completely otherwise).
 * - Smooth continuously-animated glassmorphic sky-blue selection overlay & draggable pill handles
 *   that spring-attach to the nearest TOC title on release and smoothly auto-scroll the TOC when
 *   held near the top or bottom edges.
 * - Touch-prioritized bottom rounded page-range pill (`startPage → endPage`) with full-width
 *   invisible hit regions (left-to-arrow and arrow-to-right) opening a dual-card Picker Wheel +
 *   strict end-only Manual Number Input (no text selection handles).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AudiobookRangeMapSheet(
    targetTitle: String,
    targetGroupId: String,
    targetTrackId: String,
    isCategoryTarget: Boolean,
    parentOverrideCategoryTitle: String?,
    existingMapping: AudiobookChapterMapping?,
    allMappings: List<AudiobookChapterMapping>,
    allGroups: List<AudiobookGroup>,
    allTracks: List<AudiobookTrack>,
    bookChapters: List<SyncChapter>,
    isPdfBook: Boolean,
    totalBookPages: Int,
    currentBookPageIndex: Int,
    currentBookCharOffset: Int,
    onSave: (title: String, startPage: Int, endPage: Int, startChar: Int, endChar: Int) -> Unit,
    onRemoveMapping: () -> Unit,
    onClearAnchors: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalBookFreePalette.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val coroutineScope = rememberCoroutineScope()

    val hasToc = bookChapters.isNotEmpty()
    val safeTotalPages = totalBookPages.coerceAtLeast(1)
    val totalBookChars = remember(bookChapters) {
        bookChapters.maxOfOrNull { it.endCharOffset }?.coerceAtLeast(1) ?: 1
    }

    val initialPair = remember(bookChapters, existingMapping, isPdfBook, currentBookPageIndex, currentBookCharOffset) {
        initialRangeForMapping(
            chapters = bookChapters,
            existingMapping = existingMapping,
            isPdfBook = isPdfBook,
            currentBookPageIndex = currentBookPageIndex,
            currentBookCharOffset = currentBookCharOffset
        )
    }
    var startIdx by remember(initialPair) { mutableIntStateOf(initialPair.first) }
    var endIdx by remember(initialPair) { mutableIntStateOf(initialPair.second) }

    // Continuous drag state + spring snap offsets for buttery-smooth selection box & handles
    var isDraggingStart by remember { mutableStateOf(false) }
    var isDraggingEnd by remember { mutableStateOf(false) }
    var liveDragTopY by remember { mutableStateOf<Float?>(null) }
    var liveDragBottomY by remember { mutableStateOf<Float?>(null) }
    val topSnapOffset = remember { Animatable(0f) }
    val bottomSnapOffset = remember { Animatable(0f) }
    val isDraggingHandle = isDraggingStart || isDraggingEnd

    val initialPages = remember(
        bookChapters,
        existingMapping,
        isPdfBook,
        safeTotalPages,
        totalBookChars,
        currentBookPageIndex,
        initialPair
    ) {
        if (existingMapping != null) {
            if (isPdfBook) {
                val sp = (existingMapping.bookStartPageIndex + 1).coerceIn(1, safeTotalPages)
                val ep = (existingMapping.bookEndPageIndex + 1).coerceIn(sp, safeTotalPages)
                sp to ep
            } else {
                val sp = charOffsetToStartPage1(existingMapping.bookStartCharOffset, totalBookChars, safeTotalPages)
                val ep = charOffsetToEndPage1(
                    existingMapping.bookEndCharOffset.coerceAtLeast(existingMapping.bookStartCharOffset + 1),
                    totalBookChars,
                    safeTotalPages
                ).coerceIn(sp, safeTotalPages)
                sp to ep
            }
        } else if (hasToc) {
            val sp = chapterStartPage1(bookChapters[initialPair.first], isPdfBook, totalBookChars, safeTotalPages)
            val ep = chapterEndPage1(bookChapters[initialPair.second], isPdfBook, totalBookChars, safeTotalPages)
                .coerceIn(sp, safeTotalPages)
            sp to ep
        } else {
            val sp = (currentBookPageIndex + 1).coerceIn(1, safeTotalPages)
            val ep = (sp + 10).coerceIn(sp, safeTotalPages)
            sp to ep
        }
    }

    val initialManualOverride = remember(existingMapping, hasToc, bookChapters, initialPair, isPdfBook) {
        if (existingMapping == null || !hasToc) {
            !hasToc
        } else if (isPdfBook) {
            val resolved = resolveChapterRange(bookChapters, initialPair.first, initialPair.second)
            existingMapping.bookStartPageIndex != resolved.startPageIndex ||
                existingMapping.bookEndPageIndex != resolved.endPageIndex
        } else {
            val resolved = resolveChapterRange(bookChapters, initialPair.first, initialPair.second)
            abs(existingMapping.bookStartCharOffset - resolved.startCharOffset) > 12 ||
                abs(existingMapping.bookEndCharOffset - resolved.endCharOffset) > 12
        }
    }

    var startPageNum by remember(initialPages) { mutableIntStateOf(initialPages.first) }
    var endPageNum by remember(initialPages) { mutableIntStateOf(initialPages.second) }
    var usePreciseTypedPages by remember(initialManualOverride) { mutableStateOf(initialManualOverride) }
    var activePickerEndpoint by remember { mutableStateOf<PagePickerEndpoint?>(null) }

    val latestIsDraggingHandle by rememberUpdatedState(isDraggingHandle)
    val latestActivePicker by rememberUpdatedState(activePickerEndpoint)
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { target ->
            if ((latestIsDraggingHandle || latestActivePicker != null) && target == SheetValue.Hidden) {
                false
            } else {
                true
            }
        }
    )

    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = (initialPair.first - 1).coerceAtLeast(0)
    )

    val listContentTopPadPx = with(density) { 14.dp.toPx() }
    val handleTouchHeightPx = with(density) { 36.dp.toPx() }
    val bottomOverlayReservePx = with(density) { 74.dp.toPx() }
    val minRowPx = with(density) { 38.dp.toPx() }
    val autoScrollZonePx = with(density) { 68.dp.toPx() }
    val maxAutoScrollSpeedPxPerSec = with(density) { 540.dp.toPx() }

    val resolvedChapterRange = remember(bookChapters, startIdx, endIdx) {
        if (hasToc) resolveChapterRange(bookChapters, startIdx, endIdx) else null
    }

    fun buildVisibleRowBounds(): List<VisibleTocRowBounds> {
        return listState.layoutInfo.visibleItemsInfo.map { info ->
            VisibleTocRowBounds(
                index = info.index,
                topPx = listContentTopPadPx + info.offset,
                bottomPx = listContentTopPadPx + info.offset + info.size
            )
        }
    }

    fun syncPageNumsFromTocRange(newStartIdx: Int, newEndIdx: Int) {
        if (!hasToc) return
        val s = newStartIdx.coerceIn(0, bookChapters.lastIndex)
        val e = newEndIdx.coerceIn(s, bookChapters.lastIndex)
        val sp = chapterStartPage1(bookChapters[s], isPdfBook, totalBookChars, safeTotalPages)
        val ep = chapterEndPage1(bookChapters[e], isPdfBook, totalBookChars, safeTotalPages)
            .coerceIn(sp, safeTotalPages)
        startPageNum = sp
        endPageNum = ep
        usePreciseTypedPages = false
    }

    fun applyPrecisePageSelection(endpoint: PagePickerEndpoint, page1: Int) {
        val clamped = page1.coerceIn(1, safeTotalPages)
        when (endpoint) {
            PagePickerEndpoint.START -> {
                val safeStart = clamped.coerceAtMost(endPageNum)
                startPageNum = safeStart
                usePreciseTypedPages = true
                if (hasToc) {
                    val mappedIdx = chapterIndexForPage1(
                        chapters = bookChapters,
                        page1 = safeStart,
                        isPdfBook = isPdfBook,
                        totalChars = totalBookChars,
                        totalPages = safeTotalPages,
                        isEndBoundary = false
                    ).coerceIn(0, endIdx)
                    if (mappedIdx != startIdx) {
                        val visible = buildVisibleRowBounds()
                        val oldTop = visible.firstOrNull { it.index == startIdx }?.topPx
                        val newTop = visible.firstOrNull { it.index == mappedIdx }?.topPx
                        startIdx = mappedIdx
                        if (oldTop != null && newTop != null) {
                            coroutineScope.launch {
                                topSnapOffset.snapTo(oldTop - newTop)
                                topSnapOffset.animateTo(
                                    0f,
                                    spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)
                                )
                            }
                        }
                    }
                    coroutineScope.launch {
                        listState.animateScrollToItem((mappedIdx - 1).coerceAtLeast(0))
                    }
                }
            }

            PagePickerEndpoint.END -> {
                val safeEnd = clamped.coerceAtLeast(startPageNum)
                endPageNum = safeEnd
                usePreciseTypedPages = true
                if (hasToc) {
                    val mappedIdx = chapterIndexForPage1(
                        chapters = bookChapters,
                        page1 = safeEnd,
                        isPdfBook = isPdfBook,
                        totalChars = totalBookChars,
                        totalPages = safeTotalPages,
                        isEndBoundary = true
                    ).coerceIn(startIdx, bookChapters.lastIndex)
                    if (mappedIdx != endIdx) {
                        val visible = buildVisibleRowBounds()
                        val oldBot = visible.firstOrNull { it.index == endIdx }?.bottomPx
                        val newBot = visible.firstOrNull { it.index == mappedIdx }?.bottomPx
                        endIdx = mappedIdx
                        if (oldBot != null && newBot != null) {
                            coroutineScope.launch {
                                bottomSnapOffset.snapTo(oldBot - newBot)
                                bottomSnapOffset.animateTo(
                                    0f,
                                    spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)
                                )
                            }
                        }
                    }
                    coroutineScope.launch {
                        listState.animateScrollToItem((mappedIdx - 2).coerceAtLeast(0))
                    }
                }
            }
        }
    }

    // Continuous 60fps edge auto-scroll whenever a range handle is held near top or bottom of TOC viewport
    LaunchedEffect(isDraggingStart, isDraggingEnd, hasToc) {
        if (!hasToc || (!isDraggingStart && !isDraggingEnd)) return@LaunchedEffect
        var lastFrameNs = 0L
        while (isDraggingStart || isDraggingEnd) {
            withFrameNanos { frameNs ->
                val dtSec = if (lastFrameNs == 0L) 0.016f else ((frameNs - lastFrameNs) / 1_000_000_000f).coerceIn(0.004f, 0.05f)
                lastFrameNs = frameNs

                val layout = listState.layoutInfo
                val vpHeight = layout.viewportSize.height.toFloat().coerceAtLeast(1f)
                val usableBottom = (vpHeight - bottomOverlayReservePx).coerceAtLeast(autoScrollZonePx * 2f)
                val activeY = if (isDraggingStart) liveDragTopY else liveDragBottomY
                if (activeY != null) {
                    val scrollDelta = when {
                        activeY < autoScrollZonePx -> {
                            val t = ((autoScrollZonePx - activeY) / autoScrollZonePx).coerceIn(0f, 1f)
                            -(0.22f + 0.78f * t * t) * maxAutoScrollSpeedPxPerSec * dtSec
                        }
                        activeY > usableBottom - autoScrollZonePx -> {
                            val t = ((activeY - (usableBottom - autoScrollZonePx)) / autoScrollZonePx).coerceIn(0f, 1f)
                            +(0.22f + 0.78f * t * t) * maxAutoScrollSpeedPxPerSec * dtSec
                        }
                        else -> 0f
                    }
                    if (scrollDelta != 0f) {
                        val consumed = listState.dispatchRawDelta(scrollDelta)
                        if (abs(consumed) > 0.1f) {
                            val visible = buildVisibleRowBounds()
                            if (isDraggingStart) {
                                val nearest = findNearestStartIndexForY(
                                    visibleRows = visible,
                                    dragY = activeY,
                                    maxIndex = endIdx,
                                    fallbackIndex = startIdx
                                )
                                if (nearest != startIdx) {
                                    startIdx = nearest
                                    syncPageNumsFromTocRange(nearest, endIdx)
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            } else if (isDraggingEnd) {
                                val nearest = findNearestEndIndexForY(
                                    visibleRows = visible,
                                    dragY = activeY,
                                    minIndex = startIdx,
                                    lastIndex = bookChapters.lastIndex,
                                    fallbackIndex = endIdx
                                )
                                if (nearest != endIdx) {
                                    endIdx = nearest
                                    syncPageNumsFromTocRange(startIdx, nearest)
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val effectiveStartPage1 = startPageNum.coerceIn(1, safeTotalPages)
    val effectiveEndPage1 = endPageNum.coerceIn(effectiveStartPage1, safeTotalPages)

    val effectiveStartPage0 = if (usePreciseTypedPages || !hasToc) {
        (effectiveStartPage1 - 1).coerceIn(0, safeTotalPages - 1)
    } else {
        resolvedChapterRange?.startPageIndex ?: (effectiveStartPage1 - 1).coerceIn(0, safeTotalPages - 1)
    }
    val effectiveEndPage0 = if (usePreciseTypedPages || !hasToc) {
        (effectiveEndPage1 - 1).coerceIn(effectiveStartPage0, safeTotalPages - 1)
    } else {
        resolvedChapterRange?.endPageIndex ?: (effectiveEndPage1 - 1).coerceIn(effectiveStartPage0, safeTotalPages - 1)
    }
    val effectiveStartChar = if (isPdfBook) {
        0
    } else if (usePreciseTypedPages || !hasToc) {
        if (!hasToc && safeTotalPages <= 1) {
            currentBookCharOffset
        } else {
            page1ToStartChar(effectiveStartPage1, totalBookChars, safeTotalPages)
        }
    } else {
        resolvedChapterRange?.startCharOffset ?: 0
    }
    val effectiveEndChar = if (isPdfBook) {
        0
    } else if (usePreciseTypedPages || !hasToc) {
        if (!hasToc && safeTotalPages <= 1) {
            0
        } else {
            page1ToEndChar(effectiveEndPage1, totalBookChars, safeTotalPages)
                .coerceAtLeast(effectiveStartChar + 1)
        }
    } else {
        resolvedChapterRange?.endCharOffset ?: totalBookChars
    }

    val saveTitle = remember(
        hasToc,
        usePreciseTypedPages,
        resolvedChapterRange,
        effectiveStartPage1,
        effectiveEndPage1,
        isPdfBook
    ) {
        when {
            !hasToc && isPdfBook -> "Pages $effectiveStartPage1–$effectiveEndPage1"
            !hasToc -> "From current position"
            usePreciseTypedPages -> {
                val baseTitle = resolvedChapterRange?.title.orEmpty()
                if (baseTitle.isNotBlank()) {
                    "Pages $effectiveStartPage1–$effectiveEndPage1 · $baseTitle"
                } else {
                    "Pages $effectiveStartPage1–$effectiveEndPage1"
                }
            }
            else -> resolvedChapterRange?.title ?: "Pages $effectiveStartPage1–$effectiveEndPage1"
        }
    }

    val warnings = remember(
        targetGroupId,
        targetTrackId,
        isCategoryTarget,
        parentOverrideCategoryTitle,
        isPdfBook,
        effectiveStartPage0,
        effectiveEndPage0,
        effectiveStartChar,
        effectiveEndChar,
        allMappings,
        allGroups,
        allTracks
    ) {
        computeLinkWarnings(
            targetGroupId = targetGroupId,
            targetTrackId = targetTrackId,
            isCategoryTarget = isCategoryTarget,
            parentOverrideCategoryTitle = parentOverrideCategoryTitle,
            isPdfBook = isPdfBook,
            selectedStartPage = effectiveStartPage0,
            selectedEndPage = effectiveEndPage0,
            selectedStartChar = effectiveStartChar,
            selectedEndChar = effectiveEndChar,
            allMappings = allMappings,
            groups = allGroups,
            tracks = allTracks
        )
    }

    val skyAccent = Color(0xFF38BDF8)
    val selectionTint = if (palette.isDark) {
        Color(0xFF0EA5E9).copy(alpha = 0.11f)
    } else {
        Color(0xFF0284C7).copy(alpha = 0.09f)
    }
    val bottomPillBg = if (palette.isDark) {
        Color(0xFF16191F).copy(alpha = 0.96f)
    } else {
        Color(0xFFF3F4F6).copy(alpha = 0.98f)
    }
    val bottomPillBorder = if (palette.isDark) {
        Color(0xFF2D3846).copy(alpha = 0.85f)
    } else {
        palette.borderSubtle
    }

    ModalBottomSheet(
        onDismissRequest = {
            if (activePickerEndpoint != null) {
                focusManager.clearFocus()
                keyboardController?.hide()
                activePickerEndpoint = null
            } else {
                onDismiss()
            }
        },
        modifier = Modifier.fillMaxHeight(0.92f),
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = palette.chaptersSheetSurface,
        contentColor = palette.textPrimary,
        tonalElevation = 0.dp,
        dragHandle = { MinimalSheetDragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .imePadding()
        ) {
            // =================================================================
            // STITCH HEADER: "Link to Book" + target name | [Unlink]  Save
            // =================================================================
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(top = 2.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp)
                ) {
                    Text(
                        text = "Link to Book",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.25).sp,
                        color = if (palette.isDark) Color.White else palette.textPrimary,
                        maxLines = 1
                    )
                    Text(
                        text = targetTitle,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Normal,
                        color = if (palette.isDark) Color(0xFF888888) else palette.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (existingMapping != null) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color(0xFFDC2626))
                                .clickable {
                                    activePickerEndpoint = null
                                    focusManager.clearFocus()
                                    keyboardController?.hide()
                                    onRemoveMapping()
                                }
                                .padding(horizontal = 13.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Unlink",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.White
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                activePickerEndpoint = null
                                focusManager.clearFocus()
                                keyboardController?.hide()
                                onSave(
                                    saveTitle,
                                    effectiveStartPage0,
                                    effectiveEndPage0,
                                    effectiveStartChar,
                                    effectiveEndChar
                                )
                            }
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Save",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (palette.isDark) Color(0xFFE0E0E0) else palette.textPrimary
                        )
                    }
                }
            }

            // =================================================================
            // CONDITIONAL AMBER WARNING BANNER (Hidden completely when no warnings)
            // =================================================================
            AnimatedVisibility(
                visible = warnings.isNotEmpty(),
                enter = expandVertically(
                    animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                    expandFrom = Alignment.Top
                ) + fadeIn(animationSpec = tween(durationMillis = 180)),
                exit = shrinkVertically(
                    animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                    shrinkTowards = Alignment.Top
                ) + fadeOut(animationSpec = tween(durationMillis = 140))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .padding(bottom = 8.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (palette.isDark) Color(0xFFF59E0B).copy(alpha = 0.11f)
                            else Color(0xFFF59E0B).copy(alpha = 0.13f)
                        )
                        .border(
                            width = 1.dp,
                            color = if (palette.isDark) Color(0xFFF59E0B).copy(alpha = 0.24f)
                            else Color(0xFFD97706).copy(alpha = 0.30f),
                            shape = RoundedCornerShape(10.dp)
                        )
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    warnings.forEach { msg ->
                        Text(
                            text = msg,
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp,
                            fontWeight = FontWeight.Normal,
                            color = if (palette.isDark) Color(0xFFFEF3C7).copy(alpha = 0.85f) else Color(0xFF92400E)
                        )
                    }
                }
            }

            if (existingMapping != null && existingMapping.anchors.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .padding(bottom = 4.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    Text(
                        text = "Clear ${existingMapping.anchors.size} sync ${if (existingMapping.anchors.size == 1) "anchor" else "anchors"}",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.audioAccent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onClearAnchors)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            // =================================================================
            // MAIN CONTENT: Continuous Animated Glassmorphic Selection + TOC + Picker + Page Pill
            // =================================================================
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clipToBounds()
            ) {
                if (!hasToc) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 28.dp)
                            .padding(bottom = 76.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "No Table of Contents",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.textPrimary
                            )
                            Text(
                                text = if (isPdfBook || safeTotalPages > 1) {
                                    "Tap the start or end page below (1–$safeTotalPages) and tap Save."
                                } else {
                                    "Tap Save to link this audio starting from your current reading position."
                                },
                                fontSize = 13.sp,
                                color = palette.textMuted,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    val layoutInfo = listState.layoutInfo
                    val visibleItems = layoutInfo.visibleItemsInfo
                    val viewportHeightPx = layoutInfo.viewportSize.height.toFloat().coerceAtLeast(1f)
                    val usableBottomPx = (viewportHeightPx - bottomOverlayReservePx).coerceAtLeast(minRowPx * 2f)

                    val firstVisIdx = visibleItems.firstOrNull()?.index ?: 0
                    val lastVisIdx = visibleItems.lastOrNull()?.index ?: -1
                    val startItemInfo = visibleItems.firstOrNull { it.index == startIdx }
                    val endItemInfo = visibleItems.firstOrNull { it.index == endIdx }

                    val isSelectionInViewport = visibleItems.isNotEmpty() &&
                        ((endIdx >= firstVisIdx && startIdx <= lastVisIdx) || isDraggingHandle)

                    val anchorTopY = when {
                        startItemInfo != null -> listContentTopPadPx + startItemInfo.offset
                        startIdx < firstVisIdx -> -24f
                        else -> viewportHeightPx + 24f
                    }
                    val anchorBottomY = when {
                        endItemInfo != null -> listContentTopPadPx + endItemInfo.offset + endItemInfo.size
                        endIdx > lastVisIdx -> viewportHeightPx + 24f
                        else -> -24f
                    }

                    val rawBoxTopY = if (isDraggingStart && liveDragTopY != null) {
                        liveDragTopY!!
                    } else {
                        anchorTopY + topSnapOffset.value
                    }
                    val rawBoxBottomY = if (isDraggingEnd && liveDragBottomY != null) {
                        liveDragBottomY!!
                    } else {
                        anchorBottomY + bottomSnapOffset.value
                    }

                    val boxTopY = minOf(rawBoxTopY, rawBoxBottomY - minRowPx)
                    val boxBottomY = maxOf(rawBoxBottomY, boxTopY + minRowPx)

                    // LAYER 0: Continuous, silky-smooth glassmorphic sky-blue selection overlay + curved left rail
                    if (isSelectionInViewport && boxBottomY > 0f && boxTopY < viewportHeightPx) {
                        val horizPadPx = with(density) { 14.dp.toPx() }
                        val cornerPx = with(density) { 10.dp.toPx() }
                        val railWidthPx = with(density) { 2.dp.toPx() }

                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .zIndex(0f)
                        ) {
                            val left = horizPadPx
                            val right = (size.width - horizPadPx).coerceAtLeast(left + 1f)
                            val top = boxTopY.coerceIn(-cornerPx * 2f, size.height)
                            val bottom = boxBottomY.coerceIn(top, size.height + cornerPx * 2f)
                            val rectHeight = (bottom - top).coerceAtLeast(0f)
                            if (rectHeight > 0.5f) {
                                val rrect = RoundRect(
                                    left = left,
                                    top = top,
                                    right = right,
                                    bottom = bottom,
                                    cornerRadius = CornerRadius(cornerPx, cornerPx)
                                )
                                val clipBoxPath = Path().apply { addRoundRect(rrect) }
                                clipPath(clipBoxPath) {
                                    drawRect(
                                        color = selectionTint,
                                        topLeft = Offset(left, top),
                                        size = Size(right - left, rectHeight)
                                    )
                                    drawRect(
                                        color = skyAccent,
                                        topLeft = Offset(left, top),
                                        size = Size(railWidthPx, rectHeight)
                                    )
                                }
                            }
                        }
                    }

                    // LAYER 1: Constant-height TOC rows (zero vertical layout jitter while sliding handles!)
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(1f),
                        contentPadding = PaddingValues(
                            start = 14.dp,
                            end = 14.dp,
                            top = 14.dp,
                            bottom = 86.dp
                        )
                    ) {
                        itemsIndexed(
                            items = bookChapters,
                            key = { idx, ch -> "${ch.id}_$idx" },
                            contentType = { _, _ -> "link_toc_row" }
                        ) { idx, chapter ->
                            val isInRange = idx in startIdx..endIdx
                            val isStartRow = idx == startIdx
                            val isEndRow = idx == endIdx
                            val isBoundaryRow = isStartRow || isEndRow
                            val isPartHeading = chapter.depth == 0
                            val pageLabel = chapterStartPage1(
                                chapter = chapter,
                                isPdfBook = isPdfBook,
                                totalChars = totalBookChars,
                                totalPages = safeTotalPages
                            ).toString()

                            val rowAlpha by animateFloatAsState(
                                targetValue = if (isInRange) 1f else 0.42f,
                                animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                                label = "toc_row_alpha"
                            )
                            val targetTitleColor = when {
                                isInRange && isBoundaryRow ->
                                    if (palette.isDark) Color(0xFFE8E8EC) else palette.textPrimary
                                isInRange ->
                                    if (palette.isDark) Color(0xFF98989F) else palette.textSecondary
                                else ->
                                    if (palette.isDark) Color(0xFF888888) else palette.textMuted
                            }
                            val targetNumberColor = when {
                                isInRange && isBoundaryRow ->
                                    if (palette.isDark) Color(0xFFE8E8EC) else palette.textPrimary
                                isInRange ->
                                    if (palette.isDark) Color(0xFF8E8E93) else palette.textMuted
                                else ->
                                    if (palette.isDark) Color(0xFF888888) else palette.textMuted
                            }
                            val animTitleColor by animateColorAsState(
                                targetValue = targetTitleColor,
                                animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                                label = "toc_title_color"
                            )
                            val animNumberColor by animateColorAsState(
                                targetValue = targetNumberColor,
                                animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                                label = "toc_num_color"
                            )

                            val textIndentDp = (chapter.depth.coerceIn(0, 4) * 12).dp

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer { alpha = rowAlpha }
                                    .clickable {
                                        if (activePickerEndpoint != null) {
                                            focusManager.clearFocus()
                                            keyboardController?.hide()
                                            activePickerEndpoint = null
                                            return@clickable
                                        }
                                        var nextStart = startIdx
                                        var nextEnd = endIdx
                                        when {
                                            idx < startIdx -> nextStart = idx
                                            idx > endIdx -> nextEnd = idx
                                            startIdx == endIdx -> Unit
                                            else -> {
                                                val distToStart = idx - startIdx
                                                val distToEnd = endIdx - idx
                                                if (distToStart <= distToEnd) {
                                                    nextStart = idx
                                                } else {
                                                    nextEnd = idx
                                                }
                                            }
                                        }
                                        if (nextStart != startIdx || nextEnd != endIdx) {
                                            val visible = buildVisibleRowBounds()
                                            val oldTop = visible.firstOrNull { it.index == startIdx }?.topPx
                                            val newTop = visible.firstOrNull { it.index == nextStart }?.topPx
                                            val oldBot = visible.firstOrNull { it.index == endIdx }?.bottomPx
                                            val newBot = visible.firstOrNull { it.index == nextEnd }?.bottomPx
                                            startIdx = nextStart
                                            endIdx = nextEnd
                                            syncPageNumsFromTocRange(nextStart, nextEnd)
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            if (oldTop != null && newTop != null && oldTop != newTop) {
                                                coroutineScope.launch {
                                                    topSnapOffset.snapTo(oldTop - newTop)
                                                    topSnapOffset.animateTo(
                                                        0f,
                                                        spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)
                                                    )
                                                }
                                            }
                                            if (oldBot != null && newBot != null && oldBot != newBot) {
                                                coroutineScope.launch {
                                                    bottomSnapOffset.snapTo(oldBot - newBot)
                                                    bottomSnapOffset.animateTo(
                                                        0f,
                                                        spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    .padding(
                                        start = 14.dp + textIndentDp,
                                        end = 12.dp,
                                        top = if (isPartHeading) 13.dp else 10.dp,
                                        bottom = if (isPartHeading) 11.dp else 10.dp
                                    )
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Text(
                                        text = chapter.title,
                                        fontSize = if (isPartHeading) 14.5.sp else 13.5.sp,
                                        lineHeight = 19.sp,
                                        fontWeight = when {
                                            isInRange && isBoundaryRow -> FontWeight.SemiBold
                                            isPartHeading -> FontWeight.SemiBold
                                            else -> FontWeight.Normal
                                        },
                                        letterSpacing = if (isPartHeading && !isInRange) 0.3.sp else (-0.1).sp,
                                        color = animTitleColor,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(end = 14.dp)
                                    )

                                    Text(
                                        text = pageLabel,
                                        fontSize = if (isInRange && isBoundaryRow) 13.5.sp else 12.5.sp,
                                        fontWeight = when {
                                            isInRange && isStartRow -> FontWeight.SemiBold
                                            isInRange && isEndRow -> FontWeight.Medium
                                            else -> FontWeight.Normal
                                        },
                                        color = animNumberColor,
                                        style = TextStyle(fontFeatureSettings = "tnum")
                                    )
                                }
                            }
                        }
                    }

                    // LAYER 2: Smooth Continuous Draggable Top-Center & Bottom-Right Sky-Blue Bar Handles
                    val showStartHandle = isDraggingStart ||
                        (startItemInfo != null && boxTopY in -8f..(usableBottomPx + 8f))
                    val showEndHandle = isDraggingEnd ||
                        (endItemInfo != null && boxBottomY in -8f..(usableBottomPx + 12f))

                    val topHandleY = (boxTopY - handleTouchHeightPx * 0.5f)
                        .coerceIn(-handleTouchHeightPx * 0.3f, usableBottomPx - handleTouchHeightPx * 0.5f)
                    val bottomHandleY = (boxBottomY - handleTouchHeightPx * 0.5f)
                        .coerceIn(-handleTouchHeightPx * 0.3f, usableBottomPx - handleTouchHeightPx * 0.5f)

                    // Top-Center Sky-Blue Range Handle
                    ContinuousRangeBarHandle(
                        handleKey = "top_range_handle",
                        yOffsetPx = topHandleY,
                        visible = showStartHandle,
                        isDragging = isDraggingStart,
                        barColor = skyAccent,
                        modifier = Modifier.align(Alignment.TopCenter),
                        onDragStart = {
                            activePickerEndpoint = null
                            focusManager.clearFocus()
                            keyboardController?.hide()
                            coroutineScope.launch { topSnapOffset.stop() }
                            liveDragTopY = boxTopY.coerceIn(0f, usableBottomPx - minRowPx)
                            isDraggingStart = true
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        },
                        onDragDelta = { deltaY ->
                            val currentBottomLimit = (boxBottomY - minRowPx).coerceAtLeast(0f)
                            val nextY = ((liveDragTopY ?: boxTopY) + deltaY)
                                .coerceIn(0f, minOf(currentBottomLimit, usableBottomPx - minRowPx))
                            liveDragTopY = nextY
                            val visible = buildVisibleRowBounds()
                            val nearest = findNearestStartIndexForY(
                                visibleRows = visible,
                                dragY = nextY,
                                maxIndex = endIdx,
                                fallbackIndex = startIdx
                            )
                            if (nearest != startIdx) {
                                startIdx = nearest
                                syncPageNumsFromTocRange(nearest, endIdx)
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        },
                        onDragFinish = {
                            val releaseY = liveDragTopY ?: boxTopY
                            val visible = buildVisibleRowBounds()
                            val nearest = findNearestStartIndexForY(
                                visibleRows = visible,
                                dragY = releaseY,
                                maxIndex = endIdx,
                                fallbackIndex = startIdx
                            )
                            startIdx = nearest
                            syncPageNumsFromTocRange(nearest, endIdx)
                            val targetTop = visible.firstOrNull { it.index == nearest }?.topPx
                            isDraggingStart = false
                            liveDragTopY = null
                            if (targetTop != null) {
                                coroutineScope.launch {
                                    topSnapOffset.snapTo(releaseY - targetTop)
                                    topSnapOffset.animateTo(
                                        0f,
                                        spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessMediumLow)
                                    )
                                }
                            }
                        }
                    )

                    // Bottom-Right Sky-Blue Range Handle
                    ContinuousRangeBarHandle(
                        handleKey = "bottom_range_handle",
                        yOffsetPx = bottomHandleY,
                        visible = showEndHandle,
                        isDragging = isDraggingEnd,
                        barColor = skyAccent,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(end = 14.dp),
                        onDragStart = {
                            activePickerEndpoint = null
                            focusManager.clearFocus()
                            keyboardController?.hide()
                            coroutineScope.launch { bottomSnapOffset.stop() }
                            liveDragBottomY = boxBottomY.coerceIn(minRowPx, usableBottomPx)
                            isDraggingEnd = true
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        },
                        onDragDelta = { deltaY ->
                            val currentTopLimit = (boxTopY + minRowPx).coerceAtLeast(minRowPx)
                            val nextY = ((liveDragBottomY ?: boxBottomY) + deltaY)
                                .coerceIn(minOf(currentTopLimit, usableBottomPx), usableBottomPx)
                            liveDragBottomY = nextY
                            val visible = buildVisibleRowBounds()
                            val nearest = findNearestEndIndexForY(
                                visibleRows = visible,
                                dragY = nextY,
                                minIndex = startIdx,
                                lastIndex = bookChapters.lastIndex,
                                fallbackIndex = endIdx
                            )
                            if (nearest != endIdx) {
                                endIdx = nearest
                                syncPageNumsFromTocRange(startIdx, nearest)
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        },
                        onDragFinish = {
                            val releaseY = liveDragBottomY ?: boxBottomY
                            val visible = buildVisibleRowBounds()
                            val nearest = findNearestEndIndexForY(
                                visibleRows = visible,
                                dragY = releaseY,
                                minIndex = startIdx,
                                lastIndex = bookChapters.lastIndex,
                                fallbackIndex = endIdx
                            )
                            endIdx = nearest
                            syncPageNumsFromTocRange(startIdx, nearest)
                            val targetBottom = visible.firstOrNull { it.index == nearest }?.bottomPx
                            isDraggingEnd = false
                            liveDragBottomY = null
                            if (targetBottom != null) {
                                coroutineScope.launch {
                                    bottomSnapOffset.snapTo(releaseY - targetBottom)
                                    bottomSnapOffset.animateTo(
                                        0f,
                                        spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessMediumLow)
                                    )
                                }
                            }
                        }
                    )
                }

                // =============================================================
                // LAYER 3: Dismiss scrim + Floating Picker Wheel & Manual Input Overlay
                // =============================================================
                val currentPicker = activePickerEndpoint
                if (currentPicker != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(7f)
                            .background(Color.Black.copy(alpha = if (palette.isDark) 0.48f else 0.22f))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                focusManager.clearFocus()
                                keyboardController?.hide()
                                activePickerEndpoint = null
                            }
                    )
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = currentPicker != null,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .zIndex(9f)
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 66.dp),
                    enter = fadeIn(tween(170)) + expandVertically(
                        animationSpec = tween(210, easing = FastOutSlowInEasing),
                        expandFrom = Alignment.Bottom
                    ),
                    exit = fadeOut(tween(130)) + shrinkVertically(
                        animationSpec = tween(170, easing = FastOutSlowInEasing),
                        shrinkTowards = Alignment.Bottom
                    )
                ) {
                    val endpoint = currentPicker ?: PagePickerEndpoint.START
                    val pickerMin = if (endpoint == PagePickerEndpoint.START) 1 else effectiveStartPage1
                    val pickerMax = if (endpoint == PagePickerEndpoint.START) effectiveEndPage1 else safeTotalPages
                    val pickerSelected = if (endpoint == PagePickerEndpoint.START) effectiveStartPage1 else effectiveEndPage1

                    key(endpoint) {
                        PageNumberWheelAndManualOverlay(
                            minPage = pickerMin,
                            maxPage = pickerMax,
                            selectedPage = pickerSelected.coerceIn(pickerMin, pickerMax),
                            accentColor = skyAccent,
                            onPageSelected = { chosen ->
                                applyPrecisePageSelection(endpoint, chosen)
                            },
                            onDismiss = {
                                focusManager.clearFocus()
                                keyboardController?.hide()
                                activePickerEndpoint = null
                            }
                        )
                    }
                }

                // =============================================================
                // LAYER 4: Touch-Prioritized Bottom Page-Range Pill (`185 → 202`)
                // Full invisible buttons: [start..arrow] for left, [arrow..end] for right
                // =============================================================
                if (hasToc || isPdfBook || safeTotalPages > 1) {
                    val leftActive = activePickerEndpoint == PagePickerEndpoint.START
                    val rightActive = activePickerEndpoint == PagePickerEndpoint.END
                    val startLabelColor = when {
                        leftActive -> skyAccent
                        palette.isDark -> Color(0xFF9A9AA0)
                        else -> palette.textSecondary
                    }
                    val endLabelColor = when {
                        rightActive -> skyAccent
                        palette.isDark -> Color(0xFFE0E0E0)
                        else -> palette.textPrimary
                    }

                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .zIndex(10f)
                            .padding(bottom = 14.dp)
                            .width(260.dp)
                            .height(42.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(bottomPillBg)
                            .border(1.dp, bottomPillBorder, RoundedCornerShape(8.dp))
                            // Shield the entire pill from ever leaking touches to TOC titles behind it
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {},
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Left invisible full-area hit button: start of rectangle -> middle arrow
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(
                                    if (leftActive) skyAccent.copy(alpha = 0.12f) else Color.Transparent
                                )
                                .clickable {
                                    focusManager.clearFocus()
                                    keyboardController?.hide()
                                    activePickerEndpoint = if (leftActive) null else PagePickerEndpoint.START
                                }
                                .padding(start = 14.dp, end = 6.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text(
                                text = effectiveStartPage1.toString(),
                                fontSize = 14.sp,
                                fontWeight = if (leftActive) FontWeight.SemiBold else FontWeight.Normal,
                                color = startLabelColor,
                                maxLines = 1,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }

                        // Center arrow (shielded by parent pill)
                        Text(
                            text = "→",
                            fontSize = 14.sp,
                            color = if (palette.isDark) Color(0xFF888888) else palette.textMuted,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )

                        // Right invisible full-area hit button: just after arrow -> end of rectangle
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(
                                    if (rightActive) skyAccent.copy(alpha = 0.12f) else Color.Transparent
                                )
                                .clickable {
                                    focusManager.clearFocus()
                                    keyboardController?.hide()
                                    activePickerEndpoint = if (rightActive) null else PagePickerEndpoint.END
                                }
                                .padding(start = 6.dp, end = 14.dp),
                            contentAlignment = Alignment.CenterEnd
                        ) {
                            Text(
                                text = effectiveEndPage1.toString(),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = endLabelColor,
                                maxLines = 1,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContinuousRangeBarHandle(
    handleKey: String,
    yOffsetPx: Float,
    visible: Boolean,
    isDragging: Boolean,
    barColor: Color,
    modifier: Modifier = Modifier,
    onDragStart: () -> Unit,
    onDragDelta: (Float) -> Unit,
    onDragFinish: () -> Unit
) {
    val latestOnDragStart by rememberUpdatedState(onDragStart)
    val latestOnDragDelta by rememberUpdatedState(onDragDelta)
    val latestOnDragFinish by rememberUpdatedState(onDragFinish)

    val dragScale by animateFloatAsState(
        targetValue = if (isDragging) 1.22f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "handle_drag_scale"
    )

    Box(
        modifier = modifier
            .zIndex(if (isDragging) 4f else 2f)
            .graphicsLayer {
                translationY = yOffsetPx
                alpha = if (visible) 1f else 0f
                scaleX = dragScale
                scaleY = dragScale
            }
            .width(76.dp)
            .height(36.dp)
            .then(
                if (visible) {
                    Modifier.pointerInput(handleKey) {
                        detectVerticalDragGestures(
                            onDragStart = { latestOnDragStart() },
                            onDragEnd = { latestOnDragFinish() },
                            onDragCancel = { latestOnDragFinish() },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                latestOnDragDelta(dragAmount)
                            }
                        )
                    }
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(36.dp)
                .height(4.dp)
                .clip(CircleShape)
                .background(barColor)
        )
    }
}

/**
 * Dual-card Page Picker Wheel + Strict End-Only Manual Input overlay matching the reference design:
 * - Left card: 3-slot vertical snapping page wheel with subtle selection band & smooth edge fade.
 * - Right card: "MANUAL INPUT" + "Clear", dark input display with blinking sky-blue caret,
 *   number keyboard input with ZERO text selection handles (append / backspace strictly from end),
 *   helper text, and dynamic "Range: min – max" indicator.
 */
@Composable
private fun PageNumberWheelAndManualOverlay(
    minPage: Int,
    maxPage: Int,
    selectedPage: Int,
    accentColor: Color,
    onPageSelected: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalBookFreePalette.current
    val haptic = LocalHapticFeedback.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    val coroutineScope = rememberCoroutineScope()

    val safeMin = minPage.coerceAtLeast(1)
    val safeMax = maxPage.coerceAtLeast(safeMin)
    val itemCount = (safeMax - safeMin + 1).coerceAtLeast(1)
    val maxDigits = safeMax.toString().length.coerceAtLeast(1)

    val wheelState = rememberLazyListState(
        initialFirstVisibleItemIndex = (selectedPage - safeMin).coerceIn(0, itemCount - 1)
    )
    val snapFlingBehavior = rememberSnapFlingBehavior(lazyListState = wheelState)

    var manualDigits by remember { mutableStateOf(selectedPage.coerceIn(safeMin, safeMax).toString()) }
    var isInputFocused by remember { mutableStateOf(false) }
    var lastEmittedWheelPage by remember { mutableIntStateOf(selectedPage.coerceIn(safeMin, safeMax)) }
    var suppressWheelFeedback by remember { mutableStateOf(false) }

    val centeredIndex by remember(itemCount) {
        derivedStateOf {
            val info = wheelState.layoutInfo
            val visible = info.visibleItemsInfo
            if (visible.isEmpty()) {
                return@derivedStateOf wheelState.firstVisibleItemIndex.coerceIn(0, itemCount - 1)
            }
            val viewportCenter = (info.viewportStartOffset + info.viewportEndOffset) / 2
            visible.minBy { abs((it.offset + it.size / 2) - viewportCenter) }
                .index
                .coerceIn(0, itemCount - 1)
        }
    }

    // Wheel -> Manual Input + Page Selection sync
    LaunchedEffect(centeredIndex, safeMin, safeMax) {
        val wheelPage = (safeMin + centeredIndex).coerceIn(safeMin, safeMax)
        if (suppressWheelFeedback) {
            lastEmittedWheelPage = wheelPage
            return@LaunchedEffect
        }
        if (wheelPage != lastEmittedWheelPage) {
            lastEmittedWheelPage = wheelPage
            manualDigits = wheelPage.toString()
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onPageSelected(wheelPage)
        }
    }

    // Smooth blinking sky-blue caret inside the dark manual input box
    val blinkTransition = rememberInfiniteTransition(label = "caret_blink")
    val caretAlpha by blinkTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 530, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "caret_alpha"
    )

    val cardBg = if (palette.isDark) Color(0xFF1C1C1F) else Color(0xFFFFFFFF)
    val cardBorder = if (palette.isDark) Color.White.copy(alpha = 0.08f) else palette.borderSubtle
    val innerFieldBg = if (palette.isDark) Color(0xFF0E0E11) else Color(0xFFF3F4F6)
    val wheelBandBg = if (palette.isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f)
    val cardHeight = 152.dp
    val wheelRowHeight = 44.dp

    Row(
        modifier = Modifier
            .fillMaxWidth()
            // Prevent clicks in the small gap between cards from dismissing prematurely
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {},
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // =====================================================================
        // LEFT CARD: Vertical Snapping Page Picker Wheel
        // =====================================================================
        Box(
            modifier = Modifier
                .weight(0.42f)
                .height(cardHeight)
                .clip(RoundedCornerShape(14.dp))
                .background(cardBg)
                .border(1.dp, cardBorder, RoundedCornerShape(14.dp))
                .padding(horizontal = 8.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            // Subtle center highlight band
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(wheelRowHeight)
                    .clip(RoundedCornerShape(10.dp))
                    .background(wheelBandBg)
            )

            LazyColumn(
                state = wheelState,
                flingBehavior = snapFlingBehavior,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(wheelRowHeight * 3),
                contentPadding = PaddingValues(vertical = wheelRowHeight),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                items(
                    count = itemCount,
                    key = { idx -> safeMin + idx },
                    contentType = { "wheel_page" }
                ) { idx ->
                    val pageVal = safeMin + idx
                    val isCenter = idx == centeredIndex
                    val dist = abs(idx - centeredIndex).coerceAtMost(2)
                    val targetAlpha = when (dist) {
                        0 -> 1f
                        1 -> 0.45f
                        else -> 0.22f
                    }
                    val targetScale = if (isCenter) 1f else 0.92f
                    val itemAlpha by animateFloatAsState(
                        targetValue = targetAlpha,
                        animationSpec = tween(140),
                        label = "wheel_item_alpha"
                    )
                    val itemScale by animateFloatAsState(
                        targetValue = targetScale,
                        animationSpec = tween(140),
                        label = "wheel_item_scale"
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(wheelRowHeight)
                            .graphicsLayer {
                                alpha = itemAlpha
                                scaleX = itemScale
                                scaleY = itemScale
                            }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                coroutineScope.launch {
                                    wheelState.animateScrollToItem(idx)
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = pageVal.toString(),
                            fontSize = if (isCenter) 17.sp else 15.sp,
                            fontWeight = if (isCenter) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (isCenter) {
                                if (palette.isDark) Color.White else palette.textPrimary
                            } else {
                                if (palette.isDark) Color(0xFFB4B4BC) else palette.textSecondary
                            },
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }
                }
            }
        }

        // =====================================================================
        // RIGHT CARD: MANUAL INPUT + Clear + Strict End-Only Number Keyboard Box
        // =====================================================================
        Column(
            modifier = Modifier
                .weight(0.58f)
                .height(cardHeight)
                .clip(RoundedCornerShape(14.dp))
                .background(cardBg)
                .border(1.dp, cardBorder, RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Header: MANUAL INPUT | Clear
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "MANUAL INPUT",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.6.sp,
                    color = if (palette.isDark) Color(0xFFA1A1AA) else palette.textSecondary
                )
                Text(
                    text = "Clear",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = accentColor,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable {
                            manualDigits = ""
                            focusRequester.requestFocus()
                            keyboardController?.show()
                        }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }

            // Recessed Dark Display Box (tapping opens Number Keyboard; ZERO selection handles!)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(innerFieldBg)
                    .border(
                        width = 1.dp,
                        color = if (isInputFocused) accentColor.copy(alpha = 0.45f) else cardBorder,
                        shape = RoundedCornerShape(10.dp)
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        focusRequester.requestFocus()
                        keyboardController?.show()
                    }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                // Hidden 1dp focusable BasicTextField (number keyboard + end-only append/backspace, zero handles)
                CompositionLocalProvider(
                    LocalTextSelectionColors provides TextSelectionColors(
                        handleColor = Color.Transparent,
                        backgroundColor = Color.Transparent
                    )
                ) {
                    BasicTextField(
                        value = TextFieldValue(
                            text = manualDigits,
                            selection = TextRange(manualDigits.length)
                        ),
                        onValueChange = { incoming ->
                            val sanitized = sanitizeEndOnlyDigitsInput(
                                previous = manualDigits,
                                incoming = incoming.text,
                                maxDigits = maxDigits
                            )
                            manualDigits = sanitized
                            val parsed = sanitized.toIntOrNull()
                            if (parsed != null) {
                                val resolved = when {
                                    parsed > safeMax -> {
                                        manualDigits = safeMax.toString()
                                        safeMax
                                    }
                                    parsed >= safeMin -> parsed
                                    else -> null
                                }
                                if (resolved != null) {
                                    lastEmittedWheelPage = resolved
                                    onPageSelected(resolved)
                                    val targetIdx = (resolved - safeMin).coerceIn(0, itemCount - 1)
                                    coroutineScope.launch {
                                        suppressWheelFeedback = true
                                        try {
                                            wheelState.animateScrollToItem(targetIdx)
                                        } finally {
                                            suppressWheelFeedback = false
                                        }
                                    }
                                }
                            }
                        },
                        singleLine = true,
                        textStyle = TextStyle(color = Color.Transparent, fontSize = 1.sp),
                        cursorBrush = SolidColor(Color.Transparent),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                val committed = (manualDigits.toIntOrNull() ?: selectedPage)
                                    .coerceIn(safeMin, safeMax)
                                manualDigits = committed.toString()
                                onPageSelected(committed)
                                onDismiss()
                            }
                        ),
                        modifier = Modifier
                            .size(1.dp)
                            .alpha(0f)
                            .focusRequester(focusRequester)
                            .onFocusChanged { isInputFocused = it.isFocused }
                    )
                }

                // Crisp visible page number + blinking sky-blue caret bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = manualDigits.ifEmpty { safeMin.toString() },
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (manualDigits.isEmpty()) {
                            (if (palette.isDark) Color.White else palette.textPrimary).copy(alpha = 0.28f)
                        } else {
                            if (palette.isDark) Color.White else palette.textPrimary
                        },
                        maxLines = 1,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )

                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .height(22.dp)
                            .graphicsLayer {
                                alpha = if (isInputFocused) caretAlpha else 0.75f
                            }
                            .clip(CircleShape)
                            .background(accentColor)
                    )
                }
            }

            // Helper caption + Range footer
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "Type page or scroll wheel",
                    fontSize = 11.sp,
                    color = if (palette.isDark) Color(0xFFA1A1AA) else palette.textSecondary,
                    maxLines = 1
                )
                Text(
                    text = "Range: $safeMin – $safeMax",
                    fontSize = 10.5.sp,
                    color = if (palette.isDark) Color(0xFF71717A) else palette.textMuted,
                    maxLines = 1,
                    style = TextStyle(fontFeatureSettings = "tnum")
                )
            }
        }
    }
}

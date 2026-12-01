package com.example.freebook.ui.screens

import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.example.freebook.audio.sync.AudioClipCalculator
import com.example.freebook.model.AnnotationType
import com.example.freebook.model.Book
import com.example.freebook.model.BookAnnotation
import com.example.freebook.model.PublicationLayoutType
import com.example.freebook.ui.components.AudioWaveformIcon
import com.example.freebook.ui.components.BackArrowIcon
import com.example.freebook.ui.components.PauseBarsIcon
import com.example.freebook.ui.components.PlayTriangleIcon
import com.example.freebook.ui.components.TopBarMoreMenuButton
import com.example.freebook.ui.reader.AudioClipEditorScreen
import com.example.freebook.ui.theme.LocalBookFreePalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.io.File

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BookNotesDetailScreen(
    book: Book,
    annotations: List<BookAnnotation>,
    isDarkTheme: Boolean,
    enablePageAnimations: Boolean,
    onBack: () -> Unit,
    onAddAnnotation: (type: AnnotationType, pageNumber: Int, text: String) -> Unit,
    onUpdateAudioClip: (
        annotationId: String,
        clipTitle: String,
        noteText: String,
        clipStartMs: Long,
        clipEndMs: Long
    ) -> Unit = { _, _, _, _, _ -> },
    onDeleteAnnotation: (BookAnnotation) -> Unit,
    onToggleTheme: (Boolean) -> Unit,
    onTogglePageAnimations: (Boolean) -> Unit,
    onOpenAbout: () -> Unit,
    onNavigateToLibrary: () -> Unit,
    onNavigateToNotesList: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = LocalBookFreePalette.current
    var showAddAnnotationDialog by rememberSaveable { mutableStateOf(false) }
    var annotationPendingDelete by remember { mutableStateOf<BookAnnotation?>(null) }
    var clipBeingEdited by remember { mutableStateOf<BookAnnotation?>(null) }
    var activePlayingClip by remember { mutableStateOf<BookAnnotation?>(null) }
    var isClipPlaying by remember { mutableStateOf(false) }

    val inlineClipPlayer = remember {
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
            .build()
        ExoPlayer.Builder(context)
            .setAudioAttributes(attrs, true)
            .build()
    }

    DisposableEffect(inlineClipPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                isClipPlaying = isPlaying
            }
        }
        inlineClipPlayer.addListener(listener)
        onDispose {
            inlineClipPlayer.removeListener(listener)
            inlineClipPlayer.release()
        }
    }

    LaunchedEffect(isClipPlaying, activePlayingClip) {
        val playing = activePlayingClip ?: return@LaunchedEffect
        val stopPos = playing.audioTrackClipOffsetMs + playing.audioClipEndMs
        while (isActive && isClipPlaying) {
            if (inlineClipPlayer.currentPosition >= stopPos) {
                inlineClipPlayer.pause()
                activePlayingClip = null
                break
            }
            delay(60L)
        }
    }

    fun toggleInlineClipPlay(clip: BookAnnotation) {
        if (clip.audioSourceUri.isBlank()) return
        if (activePlayingClip?.id == clip.id && isClipPlaying) {
            inlineClipPlayer.pause()
            return
        }
        val uri = if (clip.audioSourceUri.startsWith("/")) {
            Uri.fromFile(File(clip.audioSourceUri))
        } else {
            Uri.parse(clip.audioSourceUri)
        }
        activePlayingClip = clip
        inlineClipPlayer.setMediaItem(MediaItem.fromUri(uri))
        inlineClipPlayer.prepare()
        inlineClipPlayer.seekTo(clip.audioTrackClipOffsetMs + clip.audioClipStartMs)
        inlineClipPlayer.play()
    }

    val listState = rememberLazyListState()

    val sortedAnnotations = remember(annotations) {
        annotations.sortedWith(compareBy<BookAnnotation> { it.pageNumber }.thenBy { it.createdAt })
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.appBackground)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Spacer(modifier = Modifier.height(8.dp))

            // Top Navigation Bar: Back Arrow, Book Title, More Options (⋮)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable { onBack() },
                    contentAlignment = Alignment.Center
                ) {
                    BackArrowIcon(color = palette.textPrimary, size = 20.dp)
                }

                Text(
                    text = book.title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp),
                    textAlign = TextAlign.Center
                )

                TopBarMoreMenuButton(
                    isDarkTheme = isDarkTheme,
                    onToggleTheme = onToggleTheme,
                    onOpenAbout = onOpenAbout,
                    enablePageAnimations = enablePageAnimations,
                    onTogglePageAnimations = onTogglePageAnimations,
                    extraMenuItemLabel = "+ Add Note",
                    onExtraMenuItemClick = { showAddAnnotationDialog = true }
                )
            }

            HorizontalDivider(color = palette.borderSubtle, thickness = 1.dp)

            if (sortedAnnotations.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "No highlights or notes yet for \"${book.title}\"",
                            fontSize = 15.sp,
                            color = palette.textMuted,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Notes and highlights taken while reading this book automatically sync here sorted by page.",
                            fontSize = 13.sp,
                            color = palette.textMuted.copy(alpha = 0.75f),
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(palette.dockTabActiveBg)
                                .clickable { showAddAnnotationDialog = true }
                                .padding(horizontal = 18.dp, vertical = 9.dp)
                        ) {
                            Text(
                                text = "+ Add Note",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.White
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 18.dp),
                    contentPadding = PaddingValues(bottom = 115.dp)
                ) {
                    items(
                        items = sortedAnnotations,
                        key = { it.id },
                        contentType = { "annotation_item" }
                    ) { item ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = {},
                                    onLongClick = { annotationPendingDelete = item }
                                )
                                .padding(vertical = 20.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (item.type == AnnotationType.HIGHLIGHT) {
                                        Box(
                                            modifier = Modifier
                                                .size(9.dp)
                                                .clip(CircleShape)
                                                .background(Color(item.highlightColor.solidArgb))
                                        )
                                    } else if (item.type == AnnotationType.AUDIO_CLIP) {
                                        AudioWaveformIcon(
                                            color = palette.textPrimary,
                                            size = 14.dp
                                        )
                                    }
                                    Text(
                                        text = when (item.type) {
                                            AnnotationType.HIGHLIGHT -> "HIGHLIGHT (${item.highlightColor.label.uppercase()})"
                                            AnnotationType.BOOKMARK -> "BOOKMARK"
                                            AnnotationType.NOTE -> "NOTE"
                                            AnnotationType.AUDIO_CLIP -> "AUDIO CLIP · ${AudioClipCalculator.formatClipDurationBadge(item.audioClipDurationMs)}"
                                        },
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 0.9.sp,
                                        color = palette.textMuted
                                    )
                                }
                                Text(
                                    text = "PAGE ${item.pageNumber}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.9.sp,
                                    color = palette.textMuted
                                )
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            if (item.type == AnnotationType.NOTE && item.quotedText.isNotBlank()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(palette.surfaceColor)
                                        .border(1.dp, palette.borderSubtle, RoundedCornerShape(8.dp))
                                        .padding(10.dp)
                                ) {
                                    Text(
                                        text = "\"${item.quotedText}\"",
                                        fontSize = 13.sp,
                                        fontStyle = FontStyle.Italic,
                                        color = palette.textSecondary
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                            }

                            if (item.type == AnnotationType.AUDIO_CLIP) {
                                val clipHeading = item.audioClipTitle.ifBlank {
                                    item.audioTrackTitle.ifBlank { "Audio Clip" }
                                }
                                val rangeLabel = "${
                                    AudioClipCalculator.formatClipTimestamp(item.audioGlobalOffsetMs + item.audioClipStartMs)
                                } — ${
                                    AudioClipCalculator.formatClipTimestamp(item.audioGlobalOffsetMs + item.audioClipEndMs)
                                }"
                                val isThisPlaying = activePlayingClip?.id == item.id && isClipPlaying

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(palette.surfaceColor)
                                            .border(1.dp, palette.borderSubtle, CircleShape)
                                            .clickable(enabled = item.audioSourceUri.isNotBlank()) {
                                                toggleInlineClipPlay(item)
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isThisPlaying) {
                                            PauseBarsIcon(color = palette.textPrimary, size = 16.dp)
                                        } else {
                                            PlayTriangleIcon(color = palette.textPrimary, size = 18.dp)
                                        }
                                    }

                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = clipHeading,
                                            fontSize = 15.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = palette.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = rangeLabel,
                                            fontSize = 12.sp,
                                            color = palette.textMuted
                                        )
                                    }

                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(palette.surfaceColor)
                                            .border(1.dp, palette.borderSubtle, CircleShape)
                                            .clickable {
                                                inlineClipPlayer.pause()
                                                clipBeingEdited = item
                                            }
                                            .padding(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = "Edit",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = palette.textPrimary
                                        )
                                    }
                                }

                                if (item.text.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = item.text,
                                        fontSize = 14.5.sp,
                                        lineHeight = 22.sp,
                                        color = palette.textSecondary
                                    )
                                }

                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = item.timestampLabel,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Normal,
                                    color = palette.textMuted
                                )
                            } else {
                                val displayedAnnotationText = if (
                                    book.layoutType == PublicationLayoutType.FIXED &&
                                    item.type == AnnotationType.BOOKMARK
                                ) {
                                    "Page ${item.pageNumber}"
                                } else {
                                    item.text
                                }

                                Text(
                                    text = displayedAnnotationText,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Normal,
                                    lineHeight = 23.sp,
                                    color = palette.textPrimary
                                )

                                if (item.type == AnnotationType.NOTE) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = item.timestampLabel,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Normal,
                                        color = palette.textMuted
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = palette.borderSubtle, thickness = 1.dp)
                    }
                }
            }
        }
    }

    if (showAddAnnotationDialog) {
        var pageInput by rememberSaveable { mutableStateOf(book.currentDisplayPage.toString()) }
        var contentInput by rememberSaveable { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAddAnnotationDialog = false },
            containerColor = palette.menuSurface,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textPrimary,
            title = {
                Text(
                    text = "Add Note to ${book.title}",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = pageInput,
                        onValueChange = { pageInput = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Page Number") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = contentInput,
                        onValueChange = { contentInput = it },
                        label = { Text("Type your note...") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val pageNum = pageInput.toIntOrNull()?.coerceAtLeast(1) ?: 1
                        val trimmed = contentInput.trim()
                        if (trimmed.isNotEmpty()) {
                            onAddAnnotation(AnnotationType.NOTE, pageNum, trimmed)
                            showAddAnnotationDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.textPrimary,
                        contentColor = palette.appBackground
                    )
                ) {
                    Text("Save Note", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddAnnotationDialog = false }) {
                    Text("Cancel", color = palette.textMuted)
                }
            }
        )
    }

    // Long-press Delete Note / Highlight Confirmation Dialog
    annotationPendingDelete?.let { targetAnn ->
        val label = when (targetAnn.type) {
            AnnotationType.HIGHLIGHT -> "Highlight"
            AnnotationType.BOOKMARK -> "Bookmark"
            AnnotationType.NOTE -> "Note"
            AnnotationType.AUDIO_CLIP -> "Audio Clip"
        }
        AlertDialog(
            onDismissRequest = { annotationPendingDelete = null },
            containerColor = palette.menuSurface,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textPrimary,
            title = {
                Text(
                    text = "Delete $label",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )
            },
            text = {
                val previewText = when {
                    targetAnn.type == AnnotationType.AUDIO_CLIP ->
                        targetAnn.audioClipTitle.ifBlank {
                            targetAnn.audioTrackTitle.ifBlank {
                                AudioClipCalculator.formatClipDurationBadge(targetAnn.audioClipDurationMs)
                            }
                        }
                    book.layoutType == PublicationLayoutType.FIXED &&
                        targetAnn.type == AnnotationType.BOOKMARK -> "Page ${targetAnn.pageNumber}"
                    else -> targetAnn.text
                }
                Text(
                    text = "Delete this $label from Page ${targetAnn.pageNumber}?\n\n\"$previewText\"",
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = palette.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteAnnotation(targetAnn)
                        annotationPendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFDC2626),
                        contentColor = Color.White
                    )
                ) {
                    Text("Delete", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { annotationPendingDelete = null }) {
                    Text("Cancel", color = palette.textMuted)
                }
            }
        )
    }

    clipBeingEdited?.let { editingClip ->
        AudioClipEditorScreen(
            clip = editingClip,
            bookTitle = book.title,
            isDarkTheme = isDarkTheme,
            onPauseMainAudio = { inlineClipPlayer.pause() },
            onSave = { clipTitle, noteText, clipStartMs, clipEndMs ->
                onUpdateAudioClip(
                    editingClip.id,
                    clipTitle,
                    noteText,
                    clipStartMs,
                    clipEndMs
                )
                clipBeingEdited = null
            },
            onDelete = {
                onDeleteAnnotation(editingClip)
                clipBeingEdited = null
            },
            onDismiss = { clipBeingEdited = null }
        )
    }
}

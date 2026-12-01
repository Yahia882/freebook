package com.example.freebook.data

import android.content.Context
import android.net.Uri
import com.example.freebook.data.local.room.AnnotationDao
import com.example.freebook.data.local.room.AnnotationEntity
import com.example.freebook.data.local.room.BookDao
import com.example.freebook.data.local.room.BookEntity
import com.example.freebook.data.storage.BookFileStorage
import com.example.freebook.data.storage.ContentIdentityHasher
import com.example.freebook.model.AnnotationType
import com.example.freebook.model.Book
import com.example.freebook.model.BookAnnotation
import com.example.freebook.model.BookImportResult
import com.example.freebook.model.BookReadingDirection
import com.example.freebook.model.HighlightColor
import com.example.freebook.model.PublicationLayoutType
import com.example.freebook.model.StagedBookImport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

interface BookRepository {
    val booksFlow: Flow<List<Book>>
    val annotationsFlow: Flow<List<BookAnnotation>>

    suspend fun importBookFromUri(context: Context, uri: Uri): BookImportResult
    suspend fun confirmFuzzyDuplicateImport(stagedImport: StagedBookImport): Book?
    suspend fun discardStagedImport(stagedImport: StagedBookImport)
    suspend fun addCustomNoteNotebook(
        title: String,
        author: String,
        coverImagePath: String?
    ): Book
    suspend fun loadBookText(book: Book): String
    suspend fun updateReadingProgress(
        bookId: String,
        currentPageIndex: Int,
        totalPages: Int,
        readingCharOffset: Int,
        locatorJson: String,
        readingProgress: Float,
        isStarted: Boolean,
        isFinished: Boolean
    )
    suspend fun addAnnotation(
        bookId: String,
        type: AnnotationType,
        pageNumber: Int,
        charOffset: Int = 0,
        endCharOffset: Int = 0,
        text: String,
        quotedText: String = "",
        highlightColorName: String = HighlightColor.YELLOW.name
    ): BookAnnotation
    suspend fun updateAnnotationHighlightColor(annotationId: String, highlightColor: HighlightColor)
    suspend fun addAudioClip(annotation: BookAnnotation): BookAnnotation
    suspend fun updateAudioClip(
        annotationId: String,
        clipTitle: String,
        noteText: String,
        clipStartMs: Long,
        clipEndMs: Long
    )
    suspend fun deleteBook(book: Book)
    suspend fun deleteAnnotation(annotationId: String)
}

class OfflineFirstBookRepository(
    private val bookDao: BookDao,
    private val annotationDao: AnnotationDao,
    private val fileStorage: BookFileStorage
) : BookRepository {

    override val booksFlow: Flow<List<Book>> = bookDao.observeAllBooks()
        .map { entities -> entities.map { it.toDomainModel() } }

    override val annotationsFlow: Flow<List<BookAnnotation>> = annotationDao.observeAllAnnotations()
        .map { entities -> entities.map { it.toDomainModel() } }

    override suspend fun importBookFromUri(context: Context, uri: Uri): BookImportResult {
        if (EpubParser.resolveSupportedExtension(context, uri) == null) {
            return BookImportResult.Error(EpubParser.UNSUPPORTED_FORMAT_MESSAGE)
        }
        val staged = EpubParser.stageBookFromUri(context, uri, fileStorage)
            ?: return BookImportResult.Error("Could not read the selected file.")

        val existingExact = bookDao.getBookByContentHash(staged.contentHash)
        if (existingExact != null) {
            fileStorage.deleteBookFiles(
                rawFilePath = staged.rawFilePath,
                textContentFilePath = staged.textContentFilePath,
                coverImagePath = staged.coverImagePath
            )
            return BookImportResult.ExactDuplicateSilentBlock(existingExact.toDomainModel())
        }

        val existingLibraryBooks = bookDao.getAllLibraryBooksOnce()
        for (candidate in existingLibraryBooks) {
            val fuzzyReason = ContentIdentityHasher.detectFuzzyDuplicateReason(
                newNormTitle = staged.normalizedTitle,
                newNormAuthor = staged.normalizedAuthor,
                newCharLength = staged.normalizedCharLength,
                existingNormTitle = candidate.normalizedTitle,
                existingNormAuthor = candidate.normalizedAuthor,
                existingCharLength = candidate.normalizedCharLength
            )
            if (fuzzyReason != null) {
                return BookImportResult.FuzzyDuplicateRequiresConfirmation(
                    stagedImport = staged,
                    existingBook = candidate.toDomainModel(),
                    reason = fuzzyReason
                )
            }
        }

        val committed = insertStagedBook(staged)
        return if (committed != null) {
            BookImportResult.Imported(committed)
        } else {
            fileStorage.deleteBookFiles(
                rawFilePath = staged.rawFilePath,
                textContentFilePath = staged.textContentFilePath,
                coverImagePath = staged.coverImagePath
            )
            val current = bookDao.getBookByContentHash(staged.contentHash)?.toDomainModel()
            if (current != null) {
                BookImportResult.ExactDuplicateSilentBlock(current)
            } else {
                BookImportResult.Error("Could not import book.")
            }
        }
    }

    override suspend fun confirmFuzzyDuplicateImport(stagedImport: StagedBookImport): Book? {
        return insertStagedBook(stagedImport)
    }

    override suspend fun discardStagedImport(stagedImport: StagedBookImport) {
        fileStorage.deleteBookFiles(
            rawFilePath = stagedImport.rawFilePath,
            textContentFilePath = stagedImport.textContentFilePath,
            coverImagePath = stagedImport.coverImagePath
        )
    }

    private suspend fun insertStagedBook(staged: StagedBookImport): Book? {
        val now = System.currentTimeMillis()
        val entity = BookEntity(
            id = UUID.randomUUID().toString(),
            title = staged.title,
            author = staged.author,
            normalizedTitle = staged.normalizedTitle,
            normalizedAuthor = staged.normalizedAuthor,
            contentHash = staged.contentHash,
            bookFilePath = staged.rawFilePath,
            textContentFilePath = staged.textContentFilePath,
            coverImagePath = staged.coverImagePath,
            currentPageIndex = 0,
            totalPages = staged.estimatedTotalPages.coerceAtLeast(1),
            readingCharOffset = 0,
            locatorJson = "",
            readingProgress = 0f,
            layoutType = staged.layoutType.name,
            readingDirection = staged.readingDirection.name,
            language = staged.language,
            isFinished = false,
            isStarted = false,
            isCustomNoteEntryOnly = false,
            normalizedCharLength = staged.normalizedCharLength,
            createdAt = now,
            lastReadAt = now
        )
        val rowId = bookDao.insertBookOrIgnore(entity)
        if (rowId == -1L) {
            fileStorage.deleteBookFiles(
                rawFilePath = staged.rawFilePath,
                textContentFilePath = staged.textContentFilePath,
                coverImagePath = staged.coverImagePath
            )
            return null
        }
        return entity.toDomainModel()
    }

    override suspend fun addCustomNoteNotebook(
        title: String,
        author: String,
        coverImagePath: String?
    ): Book {
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        val uniqueNotebookHash = ContentIdentityHasher.sha256Hex("notebook_${id}_${title}_$author")
        val entity = BookEntity(
            id = id,
            title = title,
            author = author,
            normalizedTitle = ContentIdentityHasher.normalizeMetadataField(title),
            normalizedAuthor = ContentIdentityHasher.normalizeMetadataField(author),
            contentHash = uniqueNotebookHash,
            bookFilePath = "",
            textContentFilePath = "",
            coverImagePath = coverImagePath,
            currentPageIndex = 0,
            totalPages = 1,
            readingCharOffset = 0,
            locatorJson = "",
            readingProgress = 0f,
            layoutType = PublicationLayoutType.REFLOWABLE.name,
            readingDirection = BookReadingDirection.LTR.name,
            language = "en",
            isFinished = false,
            isStarted = false,
            isCustomNoteEntryOnly = true,
            normalizedCharLength = 0,
            createdAt = now,
            lastReadAt = now
        )
        bookDao.insertBookOrIgnore(entity)
        return entity.toDomainModel()
    }

    override suspend fun loadBookText(book: Book): String {
        val raw = fileStorage.readBookText(book.textContentFilePath)
        return raw.ifBlank {
            "${book.title}\nby ${book.author}"
        }
    }

    override suspend fun updateReadingProgress(
        bookId: String,
        currentPageIndex: Int,
        totalPages: Int,
        readingCharOffset: Int,
        locatorJson: String,
        readingProgress: Float,
        isStarted: Boolean,
        isFinished: Boolean
    ) {
        bookDao.updateReadingProgress(
            bookId = bookId,
            currentPageIndex = currentPageIndex.coerceAtLeast(0),
            totalPages = totalPages.coerceAtLeast(1),
            readingCharOffset = readingCharOffset.coerceAtLeast(0),
            locatorJson = locatorJson,
            readingProgress = readingProgress.coerceIn(0f, 100f),
            isStarted = isStarted,
            isFinished = isFinished,
            lastReadAt = System.currentTimeMillis()
        )
    }

    override suspend fun addAnnotation(
        bookId: String,
        type: AnnotationType,
        pageNumber: Int,
        charOffset: Int,
        endCharOffset: Int,
        text: String,
        quotedText: String,
        highlightColorName: String
    ): BookAnnotation {
        val safePageNumber = pageNumber.coerceAtLeast(1)
        val storedBook = bookDao.getBookById(bookId)
        val isFixedLayout = storedBook?.layoutType.equals(
            PublicationLayoutType.FIXED.name,
            ignoreCase = true
        )

        if (isFixedLayout && type == AnnotationType.BOOKMARK) {
            val existing = annotationDao.findAnnotationByBookTypeAndPage(
                bookId = bookId,
                type = AnnotationType.BOOKMARK.name,
                pageNumber = safePageNumber
            )
            if (existing != null) {
                return existing.toDomainModel()
            }
        }

        val isFixedBookmark = isFixedLayout && type == AnnotationType.BOOKMARK
        val resolvedCharOffset = if (isFixedBookmark) 0 else charOffset.coerceAtLeast(0)
        val resolvedEndCharOffset = if (isFixedBookmark) 0 else endCharOffset.coerceAtLeast(0)
        val resolvedText = if (isFixedBookmark) {
            "Page $safePageNumber"
        } else {
            text
        }

        val model = BookAnnotation(
            id = UUID.randomUUID().toString(),
            bookId = bookId,
            type = type,
            pageNumber = safePageNumber,
            charOffset = resolvedCharOffset,
            endCharOffset = resolvedEndCharOffset,
            text = resolvedText,
            quotedText = if (isFixedLayout && type == AnnotationType.BOOKMARK) "" else quotedText,
            highlightColorName = highlightColorName.ifBlank { HighlightColor.YELLOW.name },
            timestampLabel = "Added today",
            createdAt = System.currentTimeMillis()
        )
        annotationDao.insertAnnotation(AnnotationEntity.fromDomainModel(model))
        return model
    }

    override suspend fun updateAnnotationHighlightColor(
        annotationId: String,
        highlightColor: HighlightColor
    ) {
        annotationDao.updateAnnotationHighlightColor(
            annotationId = annotationId,
            highlightColorName = highlightColor.name
        )
    }

    override suspend fun addAudioClip(annotation: BookAnnotation): BookAnnotation {
        annotationDao.insertAnnotation(AnnotationEntity.fromDomainModel(annotation))
        return annotation
    }

    override suspend fun updateAudioClip(
        annotationId: String,
        clipTitle: String,
        noteText: String,
        clipStartMs: Long,
        clipEndMs: Long
    ) {
        annotationDao.updateAudioClip(
            annotationId = annotationId,
            clipTitle = clipTitle,
            noteText = noteText,
            clipStartMs = clipStartMs.coerceAtLeast(0L),
            clipEndMs = clipEndMs.coerceAtLeast(clipStartMs.coerceAtLeast(0L))
        )
    }

    override suspend fun deleteBook(book: Book) {
        val stored = bookDao.getBookById(book.id)
        bookDao.deleteBookById(book.id)
        fileStorage.deleteBookFiles(
            rawFilePath = stored?.bookFilePath ?: book.bookFilePath,
            textContentFilePath = stored?.textContentFilePath ?: book.textContentFilePath,
            coverImagePath = stored?.coverImagePath ?: book.coverImagePath
        )
    }

    override suspend fun deleteAnnotation(annotationId: String) {
        annotationDao.deleteAnnotationById(annotationId)
    }
}

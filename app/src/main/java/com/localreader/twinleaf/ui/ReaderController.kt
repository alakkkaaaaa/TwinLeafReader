package com.localreader.twinleaf.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.localreader.twinleaf.data.BookSession
import com.localreader.twinleaf.data.BookSessionFactory
import com.localreader.twinleaf.data.LibraryBook
import com.localreader.twinleaf.data.LibraryRepository
import com.localreader.twinleaf.stats.ReadingStatsSnapshot
import com.localreader.twinleaf.stats.ReadingStatsStore
import com.localreader.twinleaf.stats.ReadingTimeTracker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface ReaderState {
    data object Shelf : ReaderState
    data object Loading : ReaderState
    data class Ready(val book: BookSession, val record: LibraryBook) : ReaderState
    data class Note(val record: LibraryBook) : ReaderState
    data class Error(val message: String) : ReaderState
    data object Stats : ReaderState
}

class ReaderController(context: Context) {
    private val appContext = context.applicationContext
    private val repository = LibraryRepository(appContext)
    private val cleanup = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var requestId = 0
    private var tickJob: Job? = null
    private var returnState: ReaderState = ReaderState.Shelf
    private var foreground = true

    var library: List<LibraryBook> by mutableStateOf(repository.load())
        private set
    var state: ReaderState by mutableStateOf(ReaderState.Shelf)
        private set
    var stats: ReadingStatsSnapshot by mutableStateOf(ReadingStatsSnapshot())
        private set

    private val statsStore = ReadingStatsStore(
        directory = File(appContext.filesDir, "stats/v1"),
        onChanged = { snapshot -> mainScope.launch { stats = snapshot } },
    )
    private val tracker = ReadingTimeTracker(
        monotonic = { SystemClock.elapsedRealtime() },
        wall = { System.currentTimeMillis() },
        onFlush = { bookId, days -> statsStore.addTime(bookId, days) },
    )

    val statsLoading: Boolean get() = !stats.loaded
    val statsReadFailed: Boolean get() = stats.loadFailed
    val statsSaveFailed: Boolean get() = stats.saveFailed

    init {
        statsStore.start(library)
    }

    suspend fun open(record: LibraryBook) {
        returnState = ReaderState.Shelf
        openInternal(record)
    }

    suspend fun openFromStats(record: LibraryBook) {
        returnState = ReaderState.Stats
        openInternal(record)
    }

    private suspend fun openInternal(record: LibraryBook) {
        if (record.format.equals("NOTE", true)) {
            endReadingSession()
            ++requestId
            (state as? ReaderState.Ready)?.book?.let { cleanup.launch { runCatching { it.close() } } }
            library = repository.updatePosition(record.id) { it }
            state = ReaderState.Note(library.firstOrNull { it.id == record.id } ?: record)
        } else {
            openUri(Uri.parse(record.uri))
        }
    }

    fun createNote(title: String, folderId: String?) {
        endReadingSession()
        returnState = ReaderState.Shelf
        val record = repository.createNote(title, folderId)
        library = repository.load()
        state = ReaderState.Note(record)
    }

    suspend fun open(uri: Uri, category: String? = null, folderId: String? = null) {
        returnState = ReaderState.Shelf
        openUri(uri, category, folderId)
    }

    private suspend fun openUri(uri: Uri, category: String? = null, folderId: String? = null) {
        endReadingSession()
        val request = ++requestId
        val oldBook = (state as? ReaderState.Ready)?.book
        state = ReaderState.Loading
        oldBook?.let { cleanup.launch { runCatching { it.close() } } }
        var opened: BookSession? = null
        try {
            runCatching {
                appContext.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            val book = BookSessionFactory.open(appContext, uri)
            opened = book
            if (request != requestId) {
                cleanup.launch { book.close() }
                return
            }
            val record = withContext(Dispatchers.IO) {
                val record = repository.addOrRefresh(book)
                if (category != null) repository.categorize(setOf(record.id), category)
                if (folderId != null) repository.moveToFolder(setOf(record.id), folderId)
                repository.load().first { it.id == record.id }
            }
            if (request != requestId) {
                cleanup.launch { book.close() }
                return
            }
            library = repository.load()
            statsStore.backfill(library)
            state = ReaderState.Ready(book, record)
            if (foreground) {
                tracker.start(record.id)
                startTicker()
            }
            statsStore.observeProgress(record.id, record.progress, record.format)
        } catch (error: Throwable) {
            opened?.let { cleanup.launch { runCatching { it.close() } } }
            if (error is CancellationException) throw error
            if (request == requestId) state = ReaderState.Error(error.message ?: "无法打开这本书")
        }
    }

    fun savePdfPosition(spread: Int, progress: Float, page: Int) {
        tracker.noteInteraction()
        updateCurrent {
            it.copy(
                pdfSpread = spread,
                pdfPage = page,
                pdfOffset = 0f,
                progress = progress.coerceIn(0f, 1f),
            )
        }
        observeCurrentProgress()
    }

    fun savePdfScroll(page: Int, offset: Float, progress: Float) {
        tracker.noteInteraction()
        updateCurrent {
            it.copy(pdfPage = page, pdfOffset = offset, pdfSpread = (page + 1) / 2, progress = progress)
        }
        observeCurrentProgress()
    }

    fun saveEpubPosition(chapter: Int, spread: Int, progress: Float, fraction: Float) {
        tracker.noteInteraction()
        updateCurrent {
            it.copy(
                epubChapter = chapter,
                epubSpread = spread,
                epubFraction = fraction,
                progress = progress.coerceIn(0f, 1f),
            )
        }
        observeCurrentProgress()
    }

    fun removeBook(record: LibraryBook) {
        if (state is ReaderState.Shelf) {
            library = repository.remove(record.id)
            statsStore.removeBook(record.id)
        }
    }

    fun refreshLibrary() {
        library = repository.load()
        statsStore.backfill(library)
        for (book in library) {
            if (!book.format.equals("NOTE", true)) {
                statsStore.observeProgress(book.id, book.progress, book.format)
            }
        }
        refreshStats()
    }

    fun markFinished(bookId: String, finished: Boolean) {
        statsStore.setFinished(bookId, finished, manual = true)
    }

    fun refreshStats() {
        mainScope.launch {
            stats = withContext(Dispatchers.Default) { statsStore.snapshot() }
        }
    }

    fun retryStats() {
        statsStore.retry()
    }

    fun openStats() {
        if (state is ReaderState.Stats) return
        endReadingSession()
        ++requestId
        val book = (state as? ReaderState.Ready)?.book
        returnState = ReaderState.Shelf
        state = ReaderState.Stats
        book?.let { cleanup.launch { runCatching { it.close() } } }
        refreshStats()
    }

    fun closeStats() {
        state = ReaderState.Shelf
        returnState = ReaderState.Shelf
    }

    fun onBack() {
        when (state) {
            is ReaderState.Stats -> closeStats()
            is ReaderState.Shelf -> Unit
            else -> closeBook()
        }
    }

    fun onAppForeground() {
        foreground = true
        val ready = state as? ReaderState.Ready
        if (ready != null) {
            if (tracker.activeBookId == ready.record.id) {
                tracker.resume()
            } else {
                tracker.start(ready.record.id)
            }
            startTicker()
        }
        refreshStats()
    }

    fun onAppBackground() {
        foreground = false
        tracker.pause()
        stopTicker()
    }

    fun noteInteraction() {
        tracker.noteInteraction()
    }

    private fun observeCurrentProgress() {
        val ready = state as? ReaderState.Ready ?: return
        statsStore.observeProgress(ready.record.id, ready.record.progress, ready.record.format)
    }

    private fun updateCurrent(transform: (LibraryBook) -> LibraryBook) {
        val ready = state as? ReaderState.Ready ?: return
        library = repository.updatePosition(ready.record.id, transform)
        val updated = library.firstOrNull { it.id == ready.record.id } ?: return
        state = ready.copy(record = updated)
    }

    private fun startTicker() {
        tickJob?.cancel()
        tickJob = mainScope.launch {
            while (isActive) {
                delay(ReadingTimeTracker.TICK_MS)
                tracker.tick()
            }
        }
    }

    private fun stopTicker() {
        tickJob?.cancel()
        tickJob = null
    }

    private fun endReadingSession() {
        val ready = state as? ReaderState.Ready
        stopTicker()
        tracker.stop()
        if (ready != null) {
            statsStore.observeProgress(ready.record.id, ready.record.progress, ready.record.format)
        }
    }

    fun closeBook() {
        ++requestId
        endReadingSession()
        val book = (state as? ReaderState.Ready)?.book
        val destination = if (returnState is ReaderState.Stats) ReaderState.Stats else ReaderState.Shelf
        state = destination
        if (destination !is ReaderState.Stats) returnState = ReaderState.Shelf
        book?.let { cleanup.launch { runCatching { it.close() } } }
    }

    fun returnToShelf() {
        returnState = ReaderState.Shelf
        closeBook()
    }

    fun dispose() {
        val book = (state as? ReaderState.Ready)?.book
        endReadingSession()
        statsStore.close()
        val closing = book?.let { session -> cleanup.launch { runCatching { session.close() } } }
        mainScope.cancel()
        if (closing != null) closing.invokeOnCompletion { cleanup.cancel() } else cleanup.cancel()
    }
}

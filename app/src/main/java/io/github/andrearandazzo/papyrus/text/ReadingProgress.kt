package io.github.andrearandazzo.papyrus.text

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.transformLatest

/** "12 of 40": how far TextReader is with the documents waiting to be read. */
data class ReadingProgress(val done: Int, val total: Int) {
    companion object {
        /** A single document says it's being read in its own details; the Library stays quiet. */
        private const val MIN_DOCUMENTS = 2
        private const val SHOW_AFTER_MS = 1_000L

        /**
         * The progress once [unread] documents are left. Documents added meanwhile raise the total,
         * so the count never goes back. Null when there's nothing left; the next round starts anew.
         */
        fun next(previous: ReadingProgress?, unread: Int): ReadingProgress? {
            if (unread == 0) return null
            if (previous == null) return ReadingProgress(done = 0, total = unread)
            val left = previous.total - previous.done
            return if (unread <= left) {
                previous.copy(done = previous.total - unread)
            } else {
                previous.copy(total = previous.done + unread)
            }
        }

        /**
         * What the Library shows while [unreadCounts] goes down to zero; null for nothing. Waits a
         * moment first, so a few quick documents don't make a bar flash by.
         */
        @OptIn(ExperimentalCoroutinesApi::class)
        fun of(unreadCounts: Flow<Int>): Flow<ReadingProgress?> {
            val progress = unreadCounts.scan(null, ::next)
            // One flow for both would restart the wait at every document read.
            return combine(
                progress,
                progress.map { it != null && it.total >= MIN_DOCUMENTS }
                    .distinctUntilChanged()
                    .transformLatest { worthShowing ->
                        if (worthShowing) delay(SHOW_AFTER_MS)
                        emit(worthShowing)
                    },
            ) { current, visible -> current.takeIf { visible } }.distinctUntilChanged()
        }
    }
}

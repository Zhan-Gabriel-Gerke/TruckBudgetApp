package com.truckbudget.app.ui.ledger

import com.truckbudget.app.domain.model.Transaction
import com.truckbudget.app.domain.service.ValidationReason
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** One deleted entry that can still be written back. [key] tells offers apart. */
data class EntryUndo(val key: Long, val transaction: Transaction)

/**
 * The last due entry written in or skipped, which can still be taken back. [written] is the
 * entry it put in the ledger, or `null` if the date was skipped. The entry is named by its
 * category, or by [targetAccountName] for a transfer.
 */
data class DueUndo(
    val key: Long,
    val ruleId: Long,
    val dueEpochDay: Long,
    val written: Transaction?,
    val categoryName: String?,
    val targetAccountName: String?,
)

/** One queued message. [key] tells apart two equal messages, so each is shown. */
data class QueuedMessage(val key: Long, val message: LedgerMessage)

/** One-off notices from the ledger, shown in a snackbar. */
sealed interface LedgerMessage {
    /** An undo was refused by the repository; [reason] is its verdict, if it gave one. */
    data class RestoreFailed(val reason: ValidationReason?) : LedgerMessage

    /**
     * A save finished failing after its slip had been closed, so the slip could not show it.
     * [reason] is the repository's verdict, or `null` for an unexpected failure; [entryGone]
     * says the entry being edited was deleted meanwhile.
     */
    data class SaveFailed(val reason: ValidationReason?, val entryGone: Boolean = false) : LedgerMessage

    /** A delete finished failing after its slip had been closed; the entry is still there. */
    data object DeleteFailed : LedgerMessage

    /**
     * A due entry was not written in and is still due; [reason] is the repository's verdict, or
     * `null` for an unexpected failure.
     */
    data class WriteInFailed(val reason: ValidationReason?) : LedgerMessage

    /** A repeating entry could not be skipped, stopped or taken back; it is as it was. */
    data object RepeatChangeFailed : LedgerMessage
}

/**
 * What the ledger still owes the person: undo offers for deleted entries, first in first out,
 * and one-off messages. It outlives any slip session and any screen, so a delete or a failed
 * save that finishes after its slip closed (or while another tab is showing) is not lost.
 */
@Singleton
class LedgerNotices @Inject constructor() {

    private val nextKey = java.util.concurrent.atomic.AtomicLong(1)
    private val undoQueue = MutableStateFlow<List<EntryUndo>>(emptyList())
    private val dueOffer = MutableStateFlow<DueUndo?>(null)
    private val messageQueue = MutableStateFlow<List<QueuedMessage>>(emptyList())

    /** Pending undo offers, oldest first. */
    val undos: StateFlow<List<EntryUndo>> = undoQueue.asStateFlow()

    /**
     * The one due entry that can be taken back. A later one replaces it: going through a list of
     * due entries must not leave a queue of snackbars behind.
     */
    val dueUndo: StateFlow<DueUndo?> = dueOffer.asStateFlow()

    /** Messages not yet shown, oldest first. */
    val messages: StateFlow<List<QueuedMessage>> = messageQueue.asStateFlow()

    /** Queues an undo offer for [deleted]. */
    fun offerUndo(deleted: Transaction) {
        val offer = EntryUndo(nextKey.getAndIncrement(), deleted)
        undoQueue.update { it + offer }
    }

    /** Removes the offer [key] and returns its entry, or `null` if it was already taken. */
    fun takeUndo(key: Long): Transaction? {
        var taken: Transaction? = null
        undoQueue.update { queue ->
            taken = queue.firstOrNull { it.key == key }?.transaction
            queue.filterNot { it.key == key }
        }
        return taken
    }

    /** Lets the offer [key] go; its entry stays deleted. */
    fun dismissUndo(key: Long) = undoQueue.update { queue -> queue.filterNot { it.key == key } }

    /** Offers to take back what was just done with the date [dueEpochDay] of rule [ruleId]. */
    fun offerDueUndo(
        ruleId: Long,
        dueEpochDay: Long,
        written: Transaction?,
        categoryName: String?,
        targetAccountName: String?,
    ) {
        dueOffer.value =
            DueUndo(nextKey.getAndIncrement(), ruleId, dueEpochDay, written, categoryName, targetAccountName)
    }

    /** Ends the offer [key] and returns it, or `null` if it was already taken or replaced. */
    fun takeDueUndo(key: Long): DueUndo? {
        val offer = dueOffer.value?.takeIf { it.key == key } ?: return null
        return offer.takeIf { dueOffer.compareAndSet(offer, null) }
    }

    /** Ends any offer about rule [ruleId], which has been stopped. */
    fun dropDueUndo(ruleId: Long) = dueOffer.update { offer -> offer?.takeUnless { it.ruleId == ruleId } }

    /** Ends any offer about the written entry [transactionId], which has been changed by hand since. */
    fun dropDueUndoOfEntry(transactionId: Long) =
        dueOffer.update { offer -> offer?.takeUnless { it.written?.id == transactionId } }

    /** Ends the offers to bring back entry [transactionId]: what wrote it has been taken back. */
    fun dropUndoOfEntry(transactionId: Long) =
        undoQueue.update { queue -> queue.filterNot { it.transaction.id == transactionId } }

    fun post(message: LedgerMessage) {
        val queued = QueuedMessage(nextKey.getAndIncrement(), message)
        messageQueue.update { it + queued }
    }

    /** The message [key] has been shown. */
    fun consumeMessage(key: Long) = messageQueue.update { queue -> queue.filterNot { it.key == key } }
}

package com.truckbudget.app.data.repo

import androidx.room.withTransaction
import com.truckbudget.app.data.db.AppDatabase
import com.truckbudget.app.data.db.entity.RecurringRuleWithDetails
import com.truckbudget.app.domain.model.RecurringRule
import com.truckbudget.app.domain.model.RepeatFrequency
import com.truckbudget.app.domain.model.Transaction
import com.truckbudget.app.domain.service.RecurrenceSchedule
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

/**
 * Repeating entries. Nothing here runs in the background: a due entry waits until the person
 * writes it in or skips it. Every entry is written by [TransactionRepository], in the same
 * database transaction as the change to its rule.
 */
@Singleton
class RecurringRepository @Inject constructor(
    private val database: AppDatabase,
    private val transactionRepository: TransactionRepository,
) {
    private val ruleDao = database.recurringRuleDao()

    /** Every rule, the soonest due first. */
    fun observeAll(): Flow<List<RecurringRuleWithDetails>> = ruleDao.observeAll()

    /**
     * Writes [draft] as [TransactionRepository.insert] does, and repeats it from its date on.
     *
     * @return The id of the new transaction.
     * @throws InvalidTransactionException If the draft breaks a validation rule; nothing is written.
     */
    suspend fun insertRepeating(draft: Transaction, frequency: RepeatFrequency): Long = database.withTransaction {
        val id = transactionRepository.insert(draft)
        val stored = checkNotNull(transactionRepository.getById(id))
        ruleDao.insert(
            RecurringRule(
                type = stored.type,
                amountMinor = stored.amountMinor,
                accountId = stored.accountId,
                targetAccountId = stored.targetAccountId,
                targetAmountMinor = stored.targetAmountMinor,
                categoryId = stored.categoryId,
                note = stored.note,
                frequency = frequency,
                anchorEpochDay = stored.dateEpochDay,
                nextEpochDay = RecurrenceSchedule.nextAfter(frequency, stored.dateEpochDay, stored.dateEpochDay),
                createdAtUtc = stored.createdAtUtc,
            ).toEntity(),
        )
        id
    }

    /**
     * The entry rule [ruleId] would write for [dueEpochDay], not saved, or `null` if that date is
     * no longer the rule's next one.
     */
    suspend fun dueEntry(ruleId: Long, dueEpochDay: Long): Transaction? = dueRule(ruleId, dueEpochDay)?.dueEntry()

    /**
     * Writes the entry of rule [ruleId] due on [dueEpochDay], dated that day, and moves the rule
     * to its next due date. [draft] is written instead when the person changed this one entry;
     * the rule itself stays as it was. Does nothing if that date is no longer the rule's next
     * one, so a second tap never writes the entry twice.
     *
     * @return The new transaction as stored, or `null` if there was nothing to write.
     * @throws InvalidTransactionException If the entry is refused, for example because its
     *   account has been archived; the rule then stays due.
     */
    suspend fun writeDue(
        ruleId: Long,
        dueEpochDay: Long,
        draft: Transaction? = null,
    ): Transaction? = database.withTransaction {
        val rule = dueRule(ruleId, dueEpochDay) ?: return@withTransaction null
        val id = transactionRepository.insert(draft ?: rule.dueEntry())
        advance(rule)
        checkNotNull(transactionRepository.getById(id))
    }

    /** Moves the rule past [dueEpochDay] without writing an entry. @return `false` if it already had. */
    suspend fun skipDue(ruleId: Long, dueEpochDay: Long): Boolean = database.withTransaction {
        val rule = dueRule(ruleId, dueEpochDay) ?: return@withTransaction false
        advance(rule)
        true
    }

    /**
     * Takes back the last [writeDue] or [skipDue] of rule [ruleId]: [dueEpochDay] is due again, and
     * [written], the entry it wrote, is deleted (an entry already deleted is no obstacle).
     *
     * @return `false`, with nothing changed, if the rule has been stopped or has moved on since,
     *   or if the entry is not as it was [written]: corrected meanwhile, or another one after a
     *   backup was restored.
     */
    suspend fun undoDue(ruleId: Long, dueEpochDay: Long, written: Transaction?): Boolean = database.withTransaction {
        val rule = ruleDao.getById(ruleId)?.toDomain() ?: return@withTransaction false
        if (dueEpochDay < rule.anchorEpochDay || rule.nextEpochDay != rule.after(dueEpochDay)) return@withTransaction false
        if (written != null) {
            val stored = transactionRepository.getById(written.id)
            if (stored != null && stored != written) return@withTransaction false
            transactionRepository.deleteById(written.id)
        }
        ruleDao.setNext(rule.id, dueEpochDay)
        true
    }

    /** Deletes the rule; the entries it led to stay. @return `true` if there was one. */
    suspend fun stop(ruleId: Long): Boolean = ruleDao.deleteById(ruleId) > 0

    private suspend fun dueRule(ruleId: Long, dueEpochDay: Long): RecurringRule? =
        ruleDao.getById(ruleId)?.toDomain()?.takeIf { it.nextEpochDay == dueEpochDay }

    private suspend fun advance(rule: RecurringRule) = ruleDao.setNext(rule.id, rule.after(rule.nextEpochDay))

    private fun RecurringRule.after(epochDay: Long) = RecurrenceSchedule.nextAfter(frequency, anchorEpochDay, epochDay)
}

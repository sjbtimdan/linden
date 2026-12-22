package org.sjbtimdan.linden.model

import androidx.compose.runtime.Immutable
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

enum class EntryType {
    Income,
    Transfer,
    Expense,
}

@Immutable
sealed interface Entry {
    val type: EntryType
    val id: Long
    val category: Category?
    val description: String?
    val account: Account
    val amount: Long
    val createdAt: Instant
    val createdZone: TimeZone
    val classificationOverride: CategoryClassification?
}

data class ExpenseEntry(
    override val id: Long,
    override val category: Category,
    override val description: String?,
    override val account: Account,
    override val amount: Long,
    override val createdAt: Instant = Instant.fromEpochMilliseconds(0),
    override val createdZone: TimeZone = TimeZone.UTC,
    override val classificationOverride: CategoryClassification? = null,
) : Entry {
    override val type: EntryType = EntryType.Expense
}

data class IncomeEntry(
    override val id: Long,
    override val category: Category,
    override val description: String?,
    override val account: Account,
    override val amount: Long,
    override val createdAt: Instant = Instant.fromEpochMilliseconds(0),
    override val createdZone: TimeZone = TimeZone.UTC,
    override val classificationOverride: CategoryClassification? = null,
) : Entry {
    override val type: EntryType = EntryType.Income
}

data class TransferEntry(
    override val id: Long,
    override val category: Category?,
    override val description: String?,
    override val account: Account,
    override val amount: Long,
    override val createdAt: Instant = Instant.fromEpochMilliseconds(0),
    override val createdZone: TimeZone = TimeZone.UTC,
    override val classificationOverride: CategoryClassification? = null,
    val toAccount: Account,
    val toAmount: Long?,
) : Entry {
    override val type: EntryType = EntryType.Transfer
}

/** The calendar day this entry is dated, in [zone]. */
fun Entry.dayIn(zone: TimeZone): LocalDate = createdAt.toLocalDateTime(zone).date

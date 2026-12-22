package org.sjbtimdan.linden.domain.ledger

import androidx.compose.runtime.Immutable
import org.sjbtimdan.linden.domain.money.sumInDefaultMinor
import org.sjbtimdan.linden.model.Category
import org.sjbtimdan.linden.model.CategoryClassification
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.model.Entry
import org.sjbtimdan.linden.model.EntryType
import org.sjbtimdan.linden.model.ExpenseEntry
import org.sjbtimdan.linden.model.FxRate

/** NEED and WANT spending of a period in default-currency minor units. */
@Immutable
data class ClassificationSplit(
    val needMinor: Long?,
    val wantMinor: Long?,
) {
    /** Both totals added; null while either side is incomplete (missing FX rate). */
    val totalMinor: Long? get() = needMinor?.let { need -> wantMinor?.let { want -> need + want } }
}

/** One expense category's NEED and WANT spending in the period. */
@Immutable
data class CategoryClassificationRow(
    val category: Category,
    val needMinor: Long?,
    val wantMinor: Long?,
    /** Entries whose classification differs from the category default. */
    val overrideCount: Int,
    val entryCount: Int,
)

/**
 * The classification that counts for an entry: an explicit entry-level override
 * wins, otherwise the category default (Want when neither exists).
 */
fun effectiveClassification(entry: Entry): CategoryClassification =
    entry.classificationOverride ?: entry.category?.defaultClassification ?: CategoryClassification.Want

/**
 * Splits the expenses in [entries] into NEED and WANT totals in
 * [defaultCurrency] minor units. Only expenses contribute — transfers are moves
 * and income is not spending. Each classification bucket is summed per currency
 * and converted once, so a missing FX rate makes its side null (incomplete),
 * never an approximation.
 */
fun classificationSplit(entries: List<Entry>, defaultCurrency: Currency, rates: List<FxRate>): ClassificationSplit {
    val need = mutableMapOf<Currency, Long>()
    val want = mutableMapOf<Currency, Long>()
    for (entry in entries) {
        if (entry.type != EntryType.Expense) continue
        val bucket = if (effectiveClassification(entry) == CategoryClassification.Need) need else want
        bucket.merge(entry.account.currency, entry.amount, Long::plus)
    }
    return ClassificationSplit(
        needMinor = sumInDefaultMinor(need, defaultCurrency, rates),
        wantMinor = sumInDefaultMinor(want, defaultCurrency, rates),
    )
}

/**
 * Per-category NEED and WANT spending of the expenses in [entries], so a
 * category whose entries were overridden shows the amounts on the side they
 * actually count towards. Ranked by total spending; categories without
 * expenses never appear.
 */
fun categoryClassificationRows(
    entries: List<Entry>,
    defaultCurrency: Currency,
    rates: List<FxRate>,
): List<CategoryClassificationRow> {
    data class Buckets(
        val category: Category,
        val need: MutableMap<Currency, Long> = mutableMapOf(),
        val want: MutableMap<Currency, Long> = mutableMapOf(),
        var overrideCount: Int = 0,
        var entryCount: Int = 0,
    )

    val byId = mutableMapOf<Long, Buckets>()
    for (entry in entries) {
        if (entry.type != EntryType.Expense) continue
        val expense = entry as ExpenseEntry
        val buckets = byId.getOrPut(expense.category.id) { Buckets(expense.category) }
        if (effectiveClassification(expense) == CategoryClassification.Need) {
            buckets.need.merge(expense.account.currency, expense.amount, Long::plus)
        } else {
            buckets.want.merge(expense.account.currency, expense.amount, Long::plus)
        }
        buckets.entryCount++
        if (expense.classificationOverride != null &&
            expense.classificationOverride != expense.category.defaultClassification
        ) {
            buckets.overrideCount++
        }
    }
    return byId.values
        .map { buckets ->
            CategoryClassificationRow(
                category = buckets.category,
                needMinor = sumInDefaultMinor(buckets.need, defaultCurrency, rates),
                wantMinor = sumInDefaultMinor(buckets.want, defaultCurrency, rates),
                overrideCount = buckets.overrideCount,
                entryCount = buckets.entryCount,
            )
        }
        .sortedWith(
            compareByDescending<CategoryClassificationRow> { it.needMinor ?: Long.MIN_VALUE }
                .thenByDescending { it.wantMinor ?: Long.MIN_VALUE }
                .thenBy { it.category.name.lowercase() },
        )
}

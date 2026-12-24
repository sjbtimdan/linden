package org.sjbtimdan.linden.domain.ledger

import androidx.compose.runtime.Immutable
import org.sjbtimdan.linden.domain.money.sumInDefaultMinor
import org.sjbtimdan.linden.model.Category
import org.sjbtimdan.linden.model.CategorySplit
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

/** Essential/wants spending and the net if no wants were bought, in default-currency minor units. */
@Immutable
data class EssentialBreakdown(
    val essentialMinor: Long?,
    val wantMinor: Long?,
    val expenseMinor: Long?,
    val incomeMinor: Long?,
    val netMinor: Long?,
    val essentialsOnlySurplusMinor: Long?,
)

/** One expense category's NEED and WANT spending in the period. */
@Immutable
data class CategoryClassificationRow(
    val category: Category,
    val needMinor: Long?,
    val wantMinor: Long?,
    /** Entries whose classification was forced away from the category split. */
    val overrideCount: Int,
    val entryCount: Int,
)

/** The split that applies to an entry: its override, or the category's default. */
fun entrySplit(entry: Entry): CategorySplit =
    entry.classificationOverride ?: entry.category?.split ?: CategorySplit.AlwaysWant

/** The (need, want) share of a single expense entry in its own currency. */
private fun Entry.needWantMinor(): Pair<Long, Long> = entrySplit(this).split(amount)

/**
 * Splits the expenses in [entries] into NEED and WANT totals in
 * [defaultCurrency] minor units. Only expenses contribute — transfers are moves
 * and income is not spending. An entry with an override goes wholly to that
 * side; otherwise its amount is divided by the category's default split, whose
 * two parts always sum to the amount. Each bucket is summed per currency and
 * converted once, so a missing FX rate makes its side null (incomplete).
 */
fun classificationSplit(entries: List<Entry>, defaultCurrency: Currency, rates: List<FxRate>): ClassificationSplit {
    val need = mutableMapOf<Currency, Long>()
    val want = mutableMapOf<Currency, Long>()
    for (entry in entries) {
        if (entry.type != EntryType.Expense) continue
        val (n, w) = entry.needWantMinor()
        if (n != 0L) need.merge(entry.account.currency, n, Long::plus)
        if (w != 0L) want.merge(entry.account.currency, w, Long::plus)
    }
    return ClassificationSplit(
        needMinor = sumInDefaultMinor(need, defaultCurrency, rates),
        wantMinor = sumInDefaultMinor(want, defaultCurrency, rates),
    )
}

/**
 * Full essential/wants picture for [entries] in [defaultCurrency] minor units:
 * the two spending parts, their sum, income, the actual net, and the surplus
 * (or deficit) that would remain if every want were cut. Any field is null
 * while a currency lacks a stored rate.
 */
fun essentialBreakdown(entries: List<Entry>, defaultCurrency: Currency, rates: List<FxRate>): EssentialBreakdown {
    val split = classificationSplit(entries, defaultCurrency, rates)
    val income = periodTotalMinor(entries.filter { it.type == EntryType.Income }, defaultCurrency, rates)
    val expense = split.needMinor?.let { need -> split.wantMinor?.let { want -> need + want } }
    return EssentialBreakdown(
        essentialMinor = split.needMinor,
        wantMinor = split.wantMinor,
        expenseMinor = expense,
        incomeMinor = income,
        netMinor = income?.let { i -> expense?.let { e -> i - e } },
        essentialsOnlySurplusMinor = income?.let { i -> split.needMinor?.let { need -> i - need } },
    )
}

/**
 * Per-category NEED and WANT spending of the expenses in [entries], so a
 * category with mixed splits or overridden entries shows the amounts on the
 * sides they actually count towards. Ranked by total spending; categories
 * without expenses never appear.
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
        val (n, w) = expense.needWantMinor()
        if (n != 0L) buckets.need.merge(expense.account.currency, n, Long::plus)
        if (w != 0L) buckets.want.merge(expense.account.currency, w, Long::plus)
        buckets.entryCount++
        if (expense.classificationOverride != null) buckets.overrideCount++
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

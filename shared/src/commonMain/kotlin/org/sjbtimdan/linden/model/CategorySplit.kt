package org.sjbtimdan.linden.model

/**
 * A category's default NEED/WANT split, expressed as one of five presets.
 * [needPercent] is the share of each entry's amount that counts as Need; the
 * remainder counts as Want, so an entry without an override follows this split
 * while an override sends the whole amount to one side.
 */
enum class CategorySplit(val needPercent: Int) {
    AlwaysWant(0),
    MostlyWant(25),
    FiftyFifty(50),
    MostlyNeed(75),
    AlwaysNeed(100),
    ;

    /** True when neither side is 100% — the entry chip shows "Split" for such a default. */
    val isMixed: Boolean get() = needPercent != 0 && needPercent != 100

    /**
     * The single classification this split reduces to, or null when mixed:
     * [AlwaysNeed] is [CategoryClassification.Need], [AlwaysWant] is [Want].
     */
    val classification: CategoryClassification? get() = when (this) {
        AlwaysNeed -> CategoryClassification.Need
        AlwaysWant -> CategoryClassification.Want
        MostlyWant, FiftyFifty, MostlyNeed -> null
    }

    /** Splits [amount] into (need, want) minor units, rounding Need half-up so the parts sum exactly to [amount]. */
    fun split(amount: Long): Pair<Long, Long> {
        val need = (amount * needPercent + 50) / 100
        return need to (amount - need)
    }
}

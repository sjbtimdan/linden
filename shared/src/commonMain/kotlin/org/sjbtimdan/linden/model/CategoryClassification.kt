package org.sjbtimdan.linden.model

/**
 * Classification of spending: a [Need] is essential spending, a [Want] is discretionary.
 * Categories default to [Want]; individual entries can override the category default.
 */
enum class CategoryClassification {
    Need,
    Want,
}

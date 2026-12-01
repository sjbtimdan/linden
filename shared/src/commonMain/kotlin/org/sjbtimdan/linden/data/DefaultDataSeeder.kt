package org.sjbtimdan.linden.data

import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import org.sjbtimdan.linden.db.LindenDatabase
import org.sjbtimdan.linden.model.CategoryIcon
import org.sjbtimdan.linden.model.CategoryType
import org.sjbtimdan.linden.model.Currency

/** An account created at the end of first-run setup. */
data class AccountSeed(
    val name: String,
    val currency: Currency,
    val initialBalance: Long = 0,
)

/**
 * Populates a brand-new database with a few starter categories and a pair of
 * accounts so the first launch is usable without manual setup. Seeding is
 * skipped as soon as the database holds any account or category, so a user who
 * deletes the defaults does not get them back on the next launch. The first-run
 * wizard can supply the accounts the user actually chose; without them the
 * historical default pair is created in [defaultCurrency].
 */
class DefaultDataSeeder(private val database: LindenDatabase) {

    suspend fun seedIfEmpty(defaultCurrency: Currency, accountSeeds: List<AccountSeed>? = null) {
        if (!isEmpty()) return
        val seeds = accountSeeds ?: DEFAULT_ACCOUNTS.map { AccountSeed(it, defaultCurrency) }
        database.transaction {
            SEEDED_CATEGORIES.forEach { category ->
                database.categoryQueries.insert(category.name, category.type.name, category.icon.name)
            }
            seeds.forEach { seed ->
                database.accountQueries.insert(seed.name, seed.currency.name, seed.initialBalance)
            }
        }
    }

    private suspend fun isEmpty(): Boolean = database.accountQueries.accountExists().awaitAsOneOrNull() == null &&
        database.categoryQueries.categoryExists().awaitAsOneOrNull() == null
}

/** A category seeded into a brand-new database. */
data class SeededCategory(
    val name: String,
    val type: CategoryType,
    val icon: CategoryIcon,
)

/**
 * Categories a fresh install starts with, in seeding order. The first-run wizard
 * lists them and entry suggestions fall back to them on a cold start, so this is
 * the single source of truth for the starter categories.
 */
val SEEDED_CATEGORIES = listOf(
    SeededCategory("Groceries", CategoryType.Expense, CategoryIcon.ShoppingCart),
    SeededCategory("Car", CategoryType.Expense, CategoryIcon.DirectionsCar),
    SeededCategory("Bills", CategoryType.Expense, CategoryIcon.AccountBalance),
    SeededCategory("Salary", CategoryType.Income, CategoryIcon.Savings),
    SeededCategory("Interest", CategoryType.Income, CategoryIcon.AccountBalance),
    SeededCategory("Dividends", CategoryType.Income, CategoryIcon.AccountBalance),
)

/** Starter accounts, in seeding order. Also the cold-start suggestion fallback. */
val DEFAULT_ACCOUNTS = listOf("Savings Account", "Current Account")

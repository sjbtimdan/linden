package org.sjbtimdan.linden.data

import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import org.sjbtimdan.linden.db.LindenDatabase
import org.sjbtimdan.linden.model.CategoryClassification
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
 * Populates a brand-new database with the starter categories and the accounts
 * the wizard collected, so the first launch is usable without manual setup.
 * Seeding is skipped as soon as the database holds any account or category, so
 * a user who deletes the defaults does not get them back on the next launch.
 */
class DefaultDataSeeder(private val database: LindenDatabase) {

    suspend fun seedIfEmpty(accountSeeds: List<AccountSeed>) {
        if (!isEmpty()) return
        database.transaction {
            SEEDED_CATEGORIES.forEach { category ->
                database.categoryQueries.insert(
                    category.name,
                    category.type.name,
                    category.icon.name,
                    CategoryClassification.Want.name,
                )
            }
            accountSeeds.forEach { seed ->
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

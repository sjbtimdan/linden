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
 * Populates a brand-new database with one sample category and a pair of accounts
 * so the first launch is usable without manual setup. Seeding is skipped as soon
 * as the database holds any account or category, so a user who deletes the
 * defaults does not get them back on the next launch. The first-run wizard can
 * supply the accounts the user actually chose; without them the historical
 * default pair is created in [defaultCurrency].
 */
class DefaultDataSeeder(private val database: LindenDatabase) {

    suspend fun seedIfEmpty(defaultCurrency: Currency, accountSeeds: List<AccountSeed>? = null) {
        if (!isEmpty()) return
        val seeds = accountSeeds ?: DEFAULT_ACCOUNTS.map { AccountSeed(it, defaultCurrency) }
        database.transaction {
            val (name, icon) = FIRST_RUN_CATEGORY_SAMPLE
            database.categoryQueries.insert(name, CategoryType.Expense.name, icon.name)
            seeds.forEach { seed ->
                database.accountQueries.insert(seed.name, seed.currency.name, seed.initialBalance)
            }
        }
    }

    private suspend fun isEmpty(): Boolean = database.accountQueries.accountExists().awaitAsOneOrNull() == null &&
        database.categoryQueries.categoryExists().awaitAsOneOrNull() == null
}

/** The one category shown on the first-run wizard's categories step and seeded for new users. */
val FIRST_RUN_CATEGORY_SAMPLE = "Groceries" to CategoryIcon.ShoppingCart

/** Cold-start suggestion fallback for expense entries. */
val DEFAULT_EXPENSE_CATEGORIES = listOf(
    "Groceries" to CategoryIcon.ShoppingCart,
    "House" to CategoryIcon.Home,
    "Car" to CategoryIcon.DirectionsCar,
    "Restaurants" to CategoryIcon.Restaurant,
    "Bills" to CategoryIcon.AccountBalance,
    "Pets" to CategoryIcon.Pets,
    "Education" to CategoryIcon.School,
    "Holidays" to CategoryIcon.Flight,
    "Public Transport" to CategoryIcon.DirectionsBus,
)

/** Cold-start suggestion fallback for income entries. */
val DEFAULT_INCOME_CATEGORIES = listOf(
    "Salary" to CategoryIcon.Savings,
    "Gifts" to CategoryIcon.FavoriteBorder,
    "Interest" to CategoryIcon.AccountBalance,
    "Refunds" to CategoryIcon.ShoppingBag,
)

/** Starter accounts, in seeding order. Also the cold-start suggestion fallback. */
val DEFAULT_ACCOUNTS = listOf("Savings Account", "Current Account")

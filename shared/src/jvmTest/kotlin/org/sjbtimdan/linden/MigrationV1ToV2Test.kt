package org.sjbtimdan.linden

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.sjbtimdan.linden.data.DatabaseDriverFactory
import org.sjbtimdan.linden.data.createLindenDatabase
import java.io.File
import java.nio.file.Files

/**
 * Verifies the v1 → v2 schema migration preserves existing rows and adds the
 * new classification columns. The first post-release DDL change must ship a
 * migration instead of wiping the user's database.
 */
class MigrationV1ToV2Test : StringSpec({
    "migrates a v1 database to v2 and preserves existing rows" {
        runBlocking {
            val dir = Files.createTempDirectory("linden-migration-test").toFile()
            val dbFile = File(dir, "linden.db")

            // Build the v1 schema exactly as it shipped, stamped at version 1.
            val seed = JdbcSqliteDriver("jdbc:sqlite:${dbFile.absolutePath}")
            seed.execute(
                null,
                "CREATE TABLE AccountEntity (id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    "name TEXT NOT NULL UNIQUE, currency TEXT NOT NULL, initialBalance INTEGER NOT NULL DEFAULT 0, " +
                    "hidden INTEGER NOT NULL DEFAULT 0)",
                0,
            )
            seed.execute(
                null,
                "CREATE TABLE CategoryEntity (id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    "name TEXT NOT NULL UNIQUE, type TEXT NOT NULL, icon TEXT)",
                0,
            )
            seed.execute(
                null,
                "CREATE TABLE EntryEntity (id INTEGER PRIMARY KEY AUTOINCREMENT, type TEXT NOT NULL, " +
                    "category_id INTEGER, description TEXT, account_id INTEGER NOT NULL, amount INTEGER NOT NULL " +
                    "CHECK (amount >= 0), to_account_id INTEGER, to_amount INTEGER " +
                    "CHECK (to_amount IS NULL OR to_amount >= 0), created_at INTEGER NOT NULL, created_zone TEXT NOT NULL)",
                0,
            )
            seed.execute(
                null,
                "CREATE TABLE BudgetEntity (id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    "category_name TEXT NOT NULL UNIQUE, limit_minor INTEGER NOT NULL)",
                0,
            )
            seed.execute(
                null,
                "CREATE TABLE FxRateEntity (baseCurrency TEXT NOT NULL, quoteCurrency TEXT NOT NULL, " +
                    "rate REAL NOT NULL, date TEXT NOT NULL, fetchedAt INTEGER NOT NULL DEFAULT 0, " +
                    "PRIMARY KEY (baseCurrency, quoteCurrency))",
                0,
            )
            seed.execute(
                null,
                "CREATE TABLE AppSettingsEntity (key TEXT PRIMARY KEY, value TEXT NOT NULL)",
                0,
            )
            seed.execute(
                null,
                "INSERT INTO AccountEntity (name, currency, initialBalance) VALUES ('Cash', 'CHF', 500)",
                0,
            )
            seed.execute(
                null,
                "INSERT INTO CategoryEntity (name, type, icon) VALUES ('Groceries', 'Expense', NULL)",
                0,
            )
            seed.execute(
                null,
                "INSERT INTO EntryEntity (type, category_id, description, account_id, amount, " +
                    "to_account_id, to_amount, created_at, created_zone) VALUES " +
                    "('Expense', 1, 'Coffee', 1, 450, NULL, NULL, 1700000000000, 'Europe/Zurich')",
                0,
            )
            seed.execute(null, "PRAGMA user_version = 1", 0)
            seed.close()

            // Boot like the JVM entry point: the driver migrates an existing file.
            val driver = DatabaseDriverFactory().createDriverAt(dbFile)
            val db = createLindenDatabase(driver)

            val categories = db.categoryQueries.selectAll().executeAsList()
            categories shouldHaveSize 1
            categories.first().name shouldBe "Groceries"
            categories.first().default_classification shouldBe "WANT"

            val entries = db.entryQueries.selectAllRows().executeAsList()
            entries shouldHaveSize 1
            entries.first().description shouldBe "Coffee"
            entries.first().amount shouldBe 450
            entries.first().classification_override shouldBe null

            userVersionOf(dbFile) shouldBe 2L
        }
    }
})

private fun userVersionOf(dbFile: File): Long {
    val driver = JdbcSqliteDriver("jdbc:sqlite:${dbFile.absolutePath}")
    val mapper = { cursor: SqlCursor ->
        QueryResult.Value(if (cursor.next().value) cursor.getLong(0) else null)
    }
    return driver.executeQuery(null, "PRAGMA user_version", mapper, 0, null).value ?: 0L
}

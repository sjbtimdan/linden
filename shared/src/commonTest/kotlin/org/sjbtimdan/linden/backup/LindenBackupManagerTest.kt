package org.sjbtimdan.linden.backup

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOne
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.datetime.LocalDateTime
import org.sjbtimdan.linden.data.THEME_KEY
import org.sjbtimdan.linden.data.lindenDatabase
import org.sjbtimdan.linden.model.CategorySplit
import org.sjbtimdan.linden.model.CategoryType
import org.sjbtimdan.linden.model.ThemeMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class LindenBackupManagerTest : StringSpec({

    /** Creates a database with accounts, a category, entries, a setting and an FX rate. */
    suspend fun seedDatabase() = lindenDatabase().apply {
        accountQueries.insert("Cash", "CHF", 500)
        val cashId = importQueries.lastInsertId().awaitAsOne()
        accountQueries.insert("Savings", "EUR", 0)
        val savingsId = importQueries.lastInsertId().awaitAsOne()
        categoryQueries.insert("Food", CategoryType.Expense.name, null, CategorySplit.AlwaysNeed.name)
        val categoryId = importQueries.lastInsertId().awaitAsOne()
        entryQueries.insert(
            type = "Expense",
            categoryId = categoryId,
            description = "Coffee",
            accountId = cashId,
            amount = 450,
            toAccountId = null,
            toAmount = null,
            createdAt = 1_700_000_000_000,
            createdZone = "Europe/Zurich",
            classificationOverride = CategorySplit.AlwaysNeed.name,
        )
        entryQueries.insert(
            type = "Transfer",
            categoryId = null,
            description = "Move",
            accountId = cashId,
            amount = 1_000,
            toAccountId = savingsId,
            toAmount = 90,
            createdAt = 1_700_100_000_000,
            createdZone = "Europe/Zurich",
            classificationOverride = null,
        )
        entryQueries.insert(
            type = "Income",
            categoryId = categoryId,
            description = "Salary",
            accountId = cashId,
            amount = 5_000,
            toAccountId = null,
            toAmount = null,
            createdAt = 1_700_200_000_000,
            createdZone = "Europe/Zurich",
            classificationOverride = null,
        )
        settingsQueries.insertOrReplace(THEME_KEY, ThemeMode.DARK.name)
        fxRateQueries.insertOrReplace("CHF", "EUR", 1.04, "2026-08-23", 42)
        budgetQueries.insertOrReplace("Food", 80_000)
    }

    "backupTo writes a backup that restores into an empty database" {
        val source = seedDatabase()
        val bytes = ByteArrayOutputStream().also { LindenBackupManager(source).backupTo(it) }.toByteArray()

        val restored = lindenDatabase()
        val result = LindenBackupManager(restored).restoreFrom(ByteArrayInputStream(bytes))

        result.accounts shouldBe 2
        result.categories shouldBe 1
        result.entries shouldBe 3

        restored.accountQueries.selectAll().awaitAsList().map { it.id to it.name to it.currency to it.initialBalance }
            .shouldBe(listOf(1L to "Cash" to "CHF" to 500L, 2L to "Savings" to "EUR" to 0L))
        restored.categoryQueries.selectAll().awaitAsList().map {
            it.id to it.name to it.type to
                it.split
        }
            .shouldBe(listOf(1L to "Food" to CategoryType.Expense.name to CategorySplit.AlwaysNeed.name))

        val entries = restored.entryQueries.selectAllRows().awaitAsList()
        entries.map { it.id to it.description to it.type } shouldBe
            listOf(
                1L to "Coffee" to "Expense",
                2L to "Move" to "Transfer",
                3L to "Salary" to "Income",
            )
        entries[0].let {
            it.category_id shouldBe 1L
            it.account_id shouldBe 1L
            it.amount shouldBe 450L
            it.created_at shouldBe 1_700_000_000_000L
            it.created_zone shouldBe "Europe/Zurich"
            it.classification_override shouldBe CategorySplit.AlwaysNeed.name
        }
        entries[1].let {
            it.category_id shouldBe null
            it.account_id shouldBe 1L
            it.to_account_id shouldBe 2L
            it.to_amount shouldBe 90L
            it.classification_override shouldBe null
        }
        entries[2].let {
            it.type shouldBe "Income"
            it.category_id shouldBe 1L
            it.amount shouldBe 5_000L
            it.created_at shouldBe 1_700_200_000_000L
        }

        restored.settingsQueries.selectAll().awaitAsList().map { it.key to it.value_ }
            .shouldBe(listOf(THEME_KEY to ThemeMode.DARK.name))
        restored.fxRateQueries.selectAll().awaitAsList().map { it.baseCurrency to it.quoteCurrency to it.rate }
            .shouldBe(listOf("CHF" to "EUR" to 1.04))
        restored.budgetQueries.selectAll().awaitAsList().map { it.category_name to it.limit_minor }
            .shouldBe(listOf("Food" to 80_000L))
    }

    "restoreFrom replaces all existing data" {
        val bytes = ByteArrayOutputStream().also { LindenBackupManager(seedDatabase()).backupTo(it) }.toByteArray()
        val target = lindenDatabase().apply {
            accountQueries.insert("Old", "USD", 0)
            categoryQueries.insert("Old category", CategoryType.Income.name, null, CategorySplit.AlwaysWant.name)
            settingsQueries.insertOrReplace(THEME_KEY, ThemeMode.LIGHT.name)
        }

        LindenBackupManager(target).restoreFrom(ByteArrayInputStream(bytes))

        target.accountQueries.selectAll().awaitAsList().map { it.name } shouldBe listOf("Cash", "Savings")
        target.categoryQueries.selectAll().awaitAsList().map { it.name } shouldBe listOf("Food")
        target.settingsQueries.selectAll().awaitAsList().map { it.key to it.value_ }
            .shouldBe(listOf(THEME_KEY to ThemeMode.DARK.name))
    }

    "backupTo on an empty database produces a backup that restoreFrom rejects" {
        val bytes = ByteArrayOutputStream().also { LindenBackupManager(lindenDatabase()).backupTo(it) }.toByteArray()

        val exception = shouldThrow<LindenBackupException> {
            LindenBackupManager(lindenDatabase()).restoreFrom(ByteArrayInputStream(bytes))
        }

        exception.message shouldContain "empty"
    }

    "backupTo writes a zip archive containing the backup JSON" {
        val bytes = ByteArrayOutputStream().also { LindenBackupManager(seedDatabase()).backupTo(it) }.toByteArray()

        val zip = ZipInputStream(ByteArrayInputStream(bytes))
        zip.use { zis ->
            val entry = zis.nextEntry
            entry?.name shouldBe "linden-backup.json"
            zis.readBytes().decodeToString() shouldContain "\"accounts\""
        }
    }

    "restoreFrom restores a manually zipped backup" {
        val backupJson = """
            {
              "formatVersion": 1,
              "accounts": [{"id": 1, "name": "Cash", "currency": "CHF", "initialBalance": 500}],
              "categories": [{"id": 1, "name": "Food", "type": "Expense"}],
              "entries": [{"id": 1, "type": "Expense", "categoryId": 1, "description": "Coffee", "accountId": 1, "amount": 450, "createdAt": 1700000000000, "createdZone": "Europe/Zurich"}]
            }
        """.trimIndent()

        val restored = lindenDatabase()
        val result = LindenBackupManager(restored).restoreFrom(ByteArrayInputStream(buildBackupZip(backupJson)))

        result.accounts shouldBe 1
        result.categories shouldBe 1
        result.entries shouldBe 1
        restored.accountQueries.selectAll().awaitAsList().map { it.name } shouldBe listOf("Cash")
        restored.categoryQueries.selectAll().awaitAsList().map { it.name to it.split } shouldBe
            listOf("Food" to CategorySplit.AlwaysWant.name)
        restored.entryQueries.selectAllRows().awaitAsList()
            .map { it.description to it.classification_override } shouldBe listOf("Coffee" to null)
    }

    "restoreFrom maps legacy classification fields onto the five-way split" {
        val backupJson = """
            {
              "formatVersion": 2,
              "accounts": [{"id": 1, "name": "Cash", "currency": "CHF", "initialBalance": 500}],
              "categories": [{"id": 1, "name": "Food", "type": "Expense", "defaultClassification": "Need"}],
              "entries": [{"id": 1, "type": "Expense", "categoryId": 1, "description": "Coffee", "accountId": 1, "amount": 450, "createdAt": 1700000000000, "createdZone": "Europe/Zurich", "classificationOverride": "Need"}]
            }
        """.trimIndent()

        val restored = lindenDatabase()
        LindenBackupManager(restored).restoreFrom(ByteArrayInputStream(buildBackupZip(backupJson)))

        restored.categoryQueries.selectAll().awaitAsList().map { it.name to it.split } shouldBe
            listOf("Food" to CategorySplit.AlwaysNeed.name)
        restored.entryQueries.selectAllRows().awaitAsList()
            .map { it.description to it.classification_override } shouldBe
            listOf("Coffee" to CategorySplit.AlwaysNeed.name)
    }

    "restoreFrom keeps accounts visible when the backup predates the hidden field" {
        val backupJson = """
            {
              "formatVersion": 1,
              "accounts": [{"id": 1, "name": "Cash", "currency": "CHF", "initialBalance": 500}]
            }
        """.trimIndent()

        val restored = lindenDatabase()
        LindenBackupManager(restored).restoreFrom(ByteArrayInputStream(buildBackupZip(backupJson)))

        restored.accountQueries.selectAll().awaitAsList().single().hidden shouldBe 0L
    }

    "backup and restore round-trip the hidden flag" {
        val source = lindenDatabase().apply {
            accountQueries.insert("Cash", "CHF", 0)
            accountQueries.insert("Old", "USD", 0)
            accountQueries.updateHidden(1, 2)
        }
        val bytes = ByteArrayOutputStream().also { LindenBackupManager(source).backupTo(it) }.toByteArray()

        val restored = lindenDatabase()
        LindenBackupManager(restored).restoreFrom(ByteArrayInputStream(bytes))

        restored.accountQueries.selectAll().awaitAsList().map { it.name to it.hidden } shouldBe
            listOf("Cash" to 0L, "Old" to 1L)
    }

    "restoreFrom rejects a zip archive without a JSON entry" {
        val zip = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zos ->
                zos.putNextEntry(ZipEntry("readme.txt"))
                zos.write("hello".encodeToByteArray())
                zos.closeEntry()
            }
        }.toByteArray()

        val exception = shouldThrow<LindenBackupException> {
            LindenBackupManager(lindenDatabase()).restoreFrom(ByteArrayInputStream(zip))
        }

        exception.message shouldContain "does not contain a Linden backup"
    }

    "restoreFrom rejects a truncated zip archive" {
        val valid = buildBackupZip("""{"formatVersion": 1}""")
        val truncated = valid.copyOfRange(0, valid.size / 2)

        shouldThrow<LindenBackupException> {
            LindenBackupManager(lindenDatabase()).restoreFrom(ByteArrayInputStream(truncated))
        }
    }

    "restoreFrom rejects a backup with an unsupported format version" {
        val exception = shouldThrow<LindenBackupException> {
            LindenBackupManager(lindenDatabase())
                .restoreFrom(ByteArrayInputStream(buildBackupZip("""{"formatVersion": 99}""")))
        }

        exception.message shouldContain "incompatible app version"
    }

    "restoreFrom rejects a zip whose JSON is not a Linden backup" {
        val exception = shouldThrow<LindenBackupException> {
            LindenBackupManager(lindenDatabase())
                .restoreFrom(ByteArrayInputStream(buildBackupZip("this is not json")))
        }

        exception.message shouldContain "not a valid Linden backup"
    }

    "restoreFrom rejects input that is not a zip archive" {
        val exception = shouldThrow<LindenBackupException> {
            LindenBackupManager(lindenDatabase())
                .restoreFrom(ByteArrayInputStream("this is not json".encodeToByteArray()))
        }

        exception.message shouldContain "not a zip archive"
    }

    "restoreFrom leaves the database untouched when the backup is invalid" {
        val database = seedDatabase()
        val before = database.accountQueries.selectAll().awaitAsList().size

        shouldThrow<LindenBackupException> {
            LindenBackupManager(database).restoreFrom(ByteArrayInputStream("garbage".encodeToByteArray()))
        }

        database.accountQueries.selectAll().awaitAsList().size shouldBe before
        database.entryQueries.selectAllRows().awaitAsList().size shouldBe 3
    }

    "restoreFrom rolls back when an insert fails mid-transaction" {
        val database = seedDatabase()
        val accountsBefore = database.accountQueries.selectAll().awaitAsList()
        val entriesBefore = database.entryQueries.selectAllRows().awaitAsList()
        val settingsBefore = database.settingsQueries.selectAll().awaitAsList()

        // Decodes fine, but the second account duplicates id 1 and violates the primary key.
        val corrupt = """
            {
              "formatVersion": 1,
              "accounts": [
                {"id": 1, "name": "A", "currency": "CHF", "initialBalance": 0},
                {"id": 1, "name": "B", "currency": "USD", "initialBalance": 0}
              ]
            }
        """.trimIndent()

        shouldThrow<Exception> {
            LindenBackupManager(database).restoreFrom(ByteArrayInputStream(buildBackupZip(corrupt)))
        }

        database.accountQueries.selectAll().awaitAsList() shouldBe accountsBefore
        database.entryQueries.selectAllRows().awaitAsList() shouldBe entriesBefore
        database.settingsQueries.selectAll().awaitAsList() shouldBe settingsBefore
    }

    "restoreFrom rejects an empty backup and leaves the database untouched" {
        val database = seedDatabase()
        val emptyBackup = buildBackupZip("""{"formatVersion": 1}""")

        shouldThrow<LindenBackupException> {
            LindenBackupManager(database).restoreFrom(ByteArrayInputStream(emptyBackup))
        }

        database.accountQueries.selectAll().awaitAsList().size shouldBe 2
        database.entryQueries.selectAllRows().awaitAsList().size shouldBe 3
        database.settingsQueries.selectAll().awaitAsList().size shouldBe 1
        database.fxRateQueries.selectAll().awaitAsList().size shouldBe 1
    }

    "backupFileName includes a zero-padded local date-time in the name" {
        backupFileName(LocalDateTime(2026, 8, 28, 15, 30, 45)) shouldBe "linden-backup-2026-08-28-153045.zip"
    }

    "backupFileName zero-pads single-digit date and time parts" {
        backupFileName(LocalDateTime(2026, 1, 3, 9, 5, 7)) shouldBe "linden-backup-2026-01-03-090507.zip"
    }
})

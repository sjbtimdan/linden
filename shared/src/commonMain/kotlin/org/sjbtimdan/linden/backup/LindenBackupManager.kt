package org.sjbtimdan.linden.backup

import app.cash.sqldelight.async.coroutines.awaitAsList
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.sjbtimdan.linden.db.LindenDatabase
import org.sjbtimdan.linden.io.readFirstJsonEntry
import org.sjbtimdan.linden.model.CategorySplit
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

const val BACKUP_FORMAT_VERSION = 2

/**
 * Maps a classification value read from a backup onto the five-way split names:
 * the pre-split names "Need"/"Want" become "AlwaysNeed"/"AlwaysWant", while
 * split names (and null) pass through unchanged.
 */
private fun normalizeClassification(value: String?): String? = when (value) {
    "Need" -> CategorySplit.AlwaysNeed.name
    "Want" -> CategorySplit.AlwaysWant.name
    else -> value
}

/** Name of the single JSON entry inside a zipped Linden backup. */
private const val BACKUP_ENTRY_NAME = "linden-backup.json"

/** "PK" — the first two bytes of every zip archive. */
private val ZIP_MAGIC = byteArrayOf(0x50, 0x4B)

class LindenBackupException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Summary of a restored backup, shown to the user after a successful restore. */
data class RestoreResult(
    val accounts: Int,
    val categories: Int,
    val entries: Int,
)

@Serializable
data class LindenBackup(
    val formatVersion: Int = BACKUP_FORMAT_VERSION,
    val accounts: List<BackupAccount> = emptyList(),
    val categories: List<BackupCategory> = emptyList(),
    val entries: List<BackupEntry> = emptyList(),
    val settings: List<BackupSetting> = emptyList(),
    val fxRates: List<BackupFxRate> = emptyList(),
    val budgets: List<BackupBudget> = emptyList(),
)

@Serializable
data class BackupAccount(
    val id: Long,
    val name: String,
    val currency: String,
    val initialBalance: Long,
    val hidden: Boolean = false,
)

@Serializable
data class BackupCategory(
    val id: Long,
    val name: String,
    val type: String,
    val icon: String? = null,
    val split: String? = null,
    /** Legacy field from before categories carried a five-way split; mapped onto [split] on restore. */
    val defaultClassification: String? = null,
)

@Serializable
data class BackupEntry(
    val id: Long,
    val type: String,
    val categoryId: Long? = null,
    val description: String? = null,
    val accountId: Long,
    val amount: Long,
    val toAccountId: Long? = null,
    val toAmount: Long? = null,
    val createdAt: Long,
    val createdZone: String,
    val classificationOverride: String? = null,
)

@Serializable
data class BackupSetting(val key: String, val value: String)

@Serializable
data class BackupFxRate(
    val baseCurrency: String,
    val quoteCurrency: String,
    val rate: Double,
    val date: String,
    val fetchedAt: Long,
)

@Serializable
data class BackupBudget(
    val id: Long,
    val categoryName: String,
    val limitMinor: Long,
)

/**
 * Serializes the whole database to a versioned, zipped JSON backup and restores
 * such backups transactionally. Ids are preserved so references between tables
 * stay intact; a failed restore rolls back and leaves the database untouched.
 */
class LindenBackupManager(private val database: LindenDatabase) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
    }

    suspend fun backupTo(output: OutputStream) {
        val bytes = json.encodeToString(readBackup()).encodeToByteArray()
        output.use { out ->
            ZipOutputStream(BufferedOutputStream(out)).use { zip ->
                zip.putNextEntry(ZipEntry(BACKUP_ENTRY_NAME))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
    }

    suspend fun restoreFrom(input: InputStream): RestoreResult {
        val backup = decode(input)
        val result = RestoreResult(
            accounts = backup.accounts.size,
            categories = backup.categories.size,
            entries = backup.entries.size,
        )
        database.transaction {
            database.entryQueries.deleteAll()
            database.categoryQueries.deleteAll()
            database.accountQueries.deleteAll()
            database.settingsQueries.deleteAll()
            database.fxRateQueries.deleteAll()
            database.budgetQueries.deleteAll()
            backup.accounts.forEach { account ->
                database.accountQueries.insertWithId(
                    account.id,
                    account.name,
                    account.currency,
                    account.initialBalance,
                    if (account.hidden) 1 else 0,
                )
            }
            backup.categories.forEach { category ->
                database.categoryQueries.insertWithId(
                    category.id,
                    category.name,
                    category.type,
                    category.icon,
                    category.split
                        ?: normalizeClassification(category.defaultClassification)
                        ?: CategorySplit.AlwaysWant.name,
                )
            }
            backup.entries.forEach { entry ->
                database.entryQueries.insertWithId(
                    id = entry.id,
                    type = entry.type,
                    categoryId = entry.categoryId,
                    description = entry.description,
                    accountId = entry.accountId,
                    amount = entry.amount,
                    toAccountId = entry.toAccountId,
                    toAmount = entry.toAmount,
                    createdAt = entry.createdAt,
                    createdZone = entry.createdZone,
                    classificationOverride = normalizeClassification(entry.classificationOverride),
                )
            }
            backup.settings.forEach { setting ->
                database.settingsQueries.insertOrReplace(setting.key, setting.value)
            }
            backup.fxRates.forEach { rate ->
                database.fxRateQueries.insertOrReplace(
                    rate.baseCurrency,
                    rate.quoteCurrency,
                    rate.rate,
                    rate.date,
                    rate.fetchedAt,
                )
            }
            backup.budgets.forEach { budget ->
                database.budgetQueries.insertWithId(
                    budget.id,
                    budget.categoryName,
                    budget.limitMinor,
                )
            }
        }
        return result
    }

    private fun decode(input: InputStream): LindenBackup {
        val bytes = input.use { it.readBytes() }
        val text = readBackupJson(bytes)
        val backup = try {
            json.decodeFromString<LindenBackup>(text)
        } catch (e: SerializationException) {
            throw LindenBackupException("The backup is not a valid Linden backup: ${e.message}", e)
        }
        if (backup.formatVersion !in 1..BACKUP_FORMAT_VERSION) {
            throw LindenBackupException(
                "The backup was created by an incompatible app version " +
                    "(expected format up to $BACKUP_FORMAT_VERSION, found ${backup.formatVersion})",
            )
        }
        if (backup.accounts.isEmpty() && backup.categories.isEmpty() && backup.entries.isEmpty()) {
            throw LindenBackupException("The backup is empty and cannot be restored")
        }
        return backup
    }

    /** Extracts the JSON payload from the backup entry of a zipped backup. */
    private fun readBackupJson(bytes: ByteArray): String {
        if (!isZipArchive(bytes)) {
            throw LindenBackupException("The backup is not a valid Linden backup: it is not a zip archive")
        }
        return try {
            readFirstJsonEntry(ByteArrayInputStream(bytes)) { it.decodeToString() }
                ?: throw LindenBackupException("The backup archive does not contain a Linden backup")
        } catch (e: IOException) {
            throw LindenBackupException("The backup is not a valid Linden backup: it is not a zip archive", e)
        }
    }

    private fun isZipArchive(bytes: ByteArray): Boolean =
        bytes.size >= ZIP_MAGIC.size && bytes[0] == ZIP_MAGIC[0] && bytes[1] == ZIP_MAGIC[1]

    /**
     * Reads every table in one transaction so the backup is a consistent
     * snapshot even while the app keeps writing.
     */
    private suspend fun readBackup(): LindenBackup = database.transactionWithResult {
        LindenBackup(
            accounts = database.accountQueries.selectAll().awaitAsList().map { account ->
                BackupAccount(account.id, account.name, account.currency, account.initialBalance, account.hidden != 0L)
            },
            categories = database.categoryQueries.selectAll().awaitAsList().map { category ->
                BackupCategory(
                    category.id,
                    category.name,
                    category.type,
                    category.icon,
                    category.split,
                )
            },
            entries = database.entryQueries.selectAllRows().awaitAsList().map { entry ->
                BackupEntry(
                    id = entry.id,
                    type = entry.type,
                    categoryId = entry.category_id,
                    description = entry.description,
                    accountId = entry.account_id,
                    amount = entry.amount,
                    toAccountId = entry.to_account_id,
                    toAmount = entry.to_amount,
                    createdAt = entry.created_at,
                    createdZone = entry.created_zone,
                    classificationOverride = entry.classification_override,
                )
            },
            settings = database.settingsQueries.selectAll().awaitAsList().map { setting ->
                BackupSetting(setting.key, setting.value_)
            },
            fxRates = database.fxRateQueries.selectAll().awaitAsList().map { rate ->
                BackupFxRate(rate.baseCurrency, rate.quoteCurrency, rate.rate, rate.date, rate.fetchedAt)
            },
            budgets = database.budgetQueries.selectAll().awaitAsList().map { budget ->
                BackupBudget(budget.id, budget.category_name, budget.limit_minor)
            },
        )
    }
}

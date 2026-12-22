package org.sjbtimdan.linden.data

import org.sjbtimdan.linden.model.CategoryClassification
import org.sjbtimdan.linden.model.CategoryIcon
import org.sjbtimdan.linden.model.CategoryType
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.model.Entry

/** Inserts, updates and deletes entries. Implemented by [EntryDao] and by test decorators. */
interface EntryWrites {
    suspend fun create(entry: Entry): Long
    suspend fun update(entry: Entry)
    suspend fun delete(id: Long)
}

/** Creates accounts. Implemented by [AccountDao] and by test decorators. */
interface AccountWrites {
    /** Inserts the account and returns its generated id. */
    suspend fun create(name: String, currency: Currency, initialBalance: Long): Long
}

/** Creates categories. Implemented by [CategoryDao] and by test decorators. */
interface CategoryWrites {
    /** Inserts the category and returns its generated id. */
    suspend fun create(
        name: String,
        type: CategoryType,
        icon: CategoryIcon?,
        classification: CategoryClassification = CategoryClassification.Want,
    ): Long
}

/**
 * Optional write seam for the ViewModels that insert or update rows. Reads stay
 * on the concrete DAOs; only writes go through these interfaces, so a test can
 * decorate one write method without losing live reads. Production uses the
 * default bundle, which delegates every write to the real DAO.
 */
data class DaoWrites(
    val entries: EntryWrites? = null,
    val accounts: AccountWrites? = null,
    val categories: CategoryWrites? = null,
)

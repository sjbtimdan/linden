package org.sjbtimdan.linden.data

import kotlinx.coroutines.CompletableDeferred
import org.sjbtimdan.linden.model.CategoryClassification
import org.sjbtimdan.linden.model.CategoryIcon
import org.sjbtimdan.linden.model.CategoryType
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.model.Entry

/** [EntryWrites] that fails every write once [failWrites] is set; reads stay on the delegate. */
internal class FailingEntryWrites(
    private val delegate: EntryWrites,
    var failWrites: Boolean = false,
) : EntryWrites by delegate {
    override suspend fun create(entry: Entry): Long {
        if (failWrites) throw IllegalStateException("write failed")
        return delegate.create(entry)
    }

    override suspend fun update(entry: Entry) {
        if (failWrites) throw IllegalStateException("write failed")
        delegate.update(entry)
    }

    override suspend fun delete(id: Long) {
        if (failWrites) throw IllegalStateException("write failed")
        delegate.delete(id)
    }
}

/** [EntryWrites] that suspends writes on [gate] once [gateWrites] is set. */
internal class GatedEntryWrites(
    private val delegate: EntryWrites,
) : EntryWrites by delegate {
    val gate = CompletableDeferred<Unit>()
    val createStarted = CompletableDeferred<Unit>()
    var gateWrites = false

    override suspend fun create(entry: Entry): Long {
        if (gateWrites) {
            createStarted.complete(Unit)
            gate.await()
        }
        return delegate.create(entry)
    }

    override suspend fun update(entry: Entry) {
        if (gateWrites) gate.await()
        delegate.update(entry)
    }
}

/** [AccountWrites] that fails once [failWrites] is set. */
internal class FailingAccountWrites(
    private val delegate: AccountWrites,
    var failWrites: Boolean = false,
) : AccountWrites by delegate {
    override suspend fun create(name: String, currency: Currency, initialBalance: Long): Long {
        if (failWrites) throw IllegalStateException("write failed")
        return delegate.create(name, currency, initialBalance)
    }
}

/** [CategoryWrites] that fails once [failWrites] is set. */
internal class FailingCategoryWrites(
    private val delegate: CategoryWrites,
    var failWrites: Boolean = false,
) : CategoryWrites by delegate {
    override suspend fun create(
        name: String,
        type: CategoryType,
        icon: CategoryIcon?,
        classification: CategoryClassification,
    ): Long {
        if (failWrites) throw IllegalStateException("write failed")
        return delegate.create(name, type, icon, classification)
    }
}

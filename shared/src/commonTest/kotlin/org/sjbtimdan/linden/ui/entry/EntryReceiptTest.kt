package org.sjbtimdan.linden.ui.entry

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import kotlinx.datetime.TimeZone
import org.sjbtimdan.linden.model.Account
import org.sjbtimdan.linden.model.Category
import org.sjbtimdan.linden.model.CategoryType
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.model.Entry
import org.sjbtimdan.linden.model.ExpenseEntry
import org.sjbtimdan.linden.time.TEST_NOW

class EntryReceiptTest : StringSpec({
    val account = Account(1, "Cash", Currency.CHF)
    val groceries = Category(1, "Groceries", CategoryType.Expense)
    val entry = ExpenseEntry(
        7,
        groceries,
        "Coffee",
        account,
        450,
        createdAt = TEST_NOW,
        createdZone = TimeZone.UTC,
    )

    "a recorded entry becomes the current receipt" {
        val receipt = EntryReceipt(onUndoAdd = {}, onEdit = {})

        receipt.record(entry, updated = false)

        receipt.lastAdded.value shouldBe entry
        receipt.updated.value shouldBe false
    }

    "an edited save is labelled as updated" {
        val receipt = EntryReceipt(onUndoAdd = {}, onEdit = {})

        receipt.record(entry, updated = true)

        receipt.updated.value shouldBe true
    }

    "dismiss clears the receipt but keeps the entry for the caller" {
        var undone = false
        val receipt = EntryReceipt(onUndoAdd = { undone = true }, onEdit = {})
        receipt.record(entry, updated = true)

        receipt.dismiss()

        receipt.lastAdded.value shouldBe null
        receipt.updated.value shouldBe false
        undone shouldBe false
    }

    "undoAdd hands the entry back and clears the receipt" {
        var undone: Entry? = null
        val receipt = EntryReceipt(onUndoAdd = { undone = it }, onEdit = {})
        receipt.record(entry, updated = false)

        receipt.undoAdd()

        undone shouldBe entry
        receipt.lastAdded.value shouldBe null
    }

    "edit hands the entry back and clears the receipt" {
        var edited: Entry? = null
        val receipt = EntryReceipt(onUndoAdd = {}, onEdit = { edited = it })
        receipt.record(entry, updated = false)

        receipt.edit()

        edited shouldBe entry
        receipt.lastAdded.value shouldBe null
    }

    "undo and edit do nothing without a receipt" {
        var called = false
        val receipt = EntryReceipt(onUndoAdd = { called = true }, onEdit = { called = true })

        receipt.undoAdd()
        receipt.edit()

        called shouldBe false
    }
})

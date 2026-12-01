package org.sjbtimdan.linden.ui.settings

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.sjbtimdan.linden.BuildInfo
import org.sjbtimdan.linden.backup.LindenBackupManager
import org.sjbtimdan.linden.data.lindenDatabase
import org.sjbtimdan.linden.imports.buildIvyZip
import org.sjbtimdan.linden.imports.minimalIvyJson
import org.sjbtimdan.linden.imports.splitCurrencyIvyJson
import org.sjbtimdan.linden.model.AppLanguage
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.model.ThemeMode
import org.sjbtimdan.linden.ui.withSettingsViewModel
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalTestApi::class)
class SettingsScreenTest : StringSpec({
    "clicking Light chip sets theme" {
        withSettingsViewModel(initialTheme = ThemeMode.SYSTEM) { viewModel ->
            setContent { SettingsScreen(viewModel) }
            onNodeWithTag("settingsExpand-theme").performScrollTo().performClick()
            onNodeWithText("System").assertIsSelected()
            onNodeWithText("Light").performScrollTo().performClick()
            onNodeWithText("Light").assertIsSelected()

            viewModel.themeMode.value shouldBe ThemeMode.LIGHT
        }
    }

    "clicking AMOLED chip sets the theme" {
        withSettingsViewModel(initialTheme = ThemeMode.SYSTEM) { viewModel ->
            setContent { SettingsScreen(viewModel) }
            onNodeWithTag("settingsExpand-theme").performScrollTo().performClick()
            onNodeWithText("System").assertIsSelected()
            onNodeWithText("AMOLED").performScrollTo().performClick()
            onNodeWithText("AMOLED").assertIsSelected()

            viewModel.themeMode.value shouldBe ThemeMode.AMOLED
        }
    }

    "the resolved system language is selected and picking another pins it" {
        // Test JVM is pinned to en-US, so the effective language is English.
        withSettingsViewModel { viewModel ->
            setContent { SettingsScreen(viewModel) }
            onNodeWithTag("settingsExpand-language").performScrollTo().performClick()
            onNodeWithText("English").assertIsSelected()
            onNodeWithText("Français").assertExists()
            onNodeWithText("Deutsch").assertExists()
            onNodeWithText("Bahasa Indonesia").assertExists()
            onNodeWithText("简体中文").assertExists()
            onNodeWithText("繁體中文（香港）").assertExists()

            onNodeWithText("Italiano").performClick()
            onNodeWithText("Italiano").assertIsSelected()
            onNodeWithText("English").assertIsNotSelected()

            viewModel.language.value shouldBe AppLanguage.ITALIAN
        }
    }

    "a pinned language shows selected in the picker" {
        withSettingsViewModel(initialLanguage = AppLanguage.CHINESE_TRADITIONAL_HK) { viewModel ->
            setContent { SettingsScreen(viewModel) }
            onNodeWithTag("settingsExpand-language").performScrollTo().performClick()
            onNodeWithText("繁體中文（香港）").assertIsSelected()
            onNodeWithText("English").assertIsNotSelected()

            viewModel.language.value shouldBe AppLanguage.CHINESE_TRADITIONAL_HK
        }
    }

    "shows the build version footer" {
        withSettingsViewModel { viewModel ->
            setContent { SettingsScreen(viewModel) }
            val commit = if (BuildInfo.GIT_TAGGED) "" else " (${BuildInfo.GIT_COMMIT})"
            onNodeWithText(
                "Linden v${BuildInfo.VERSION}$commit",
            ).assertExists()
        }
    }

    "clicking EUR chip sets default currency" {
        withSettingsViewModel(initialCurrency = Currency.CHF) { viewModel ->
            setContent { SettingsScreen(viewModel) }
            onNodeWithTag("settingsExpand-currency").performScrollTo().performClick()
            onNodeWithText("CHF").assertIsSelected()
            onNodeWithText("EUR").performScrollTo().performClick()
            onNodeWithText("EUR").assertIsSelected()

            viewModel.defaultCurrency.value shouldBe Currency.EUR
        }
    }

    "toggling the hide total switch updates the setting" {
        withSettingsViewModel { viewModel ->
            setContent { SettingsScreen(viewModel) }
            onNode(isToggleable()).assertIsOff()
            onNode(isToggleable()).performScrollTo().performClick()
            onNode(isToggleable()).assertIsOn()

            viewModel.hideEntryTotal.value shouldBe true
        }
    }

    "expanding one preference section collapses the previous one" {
        withSettingsViewModel { viewModel ->
            setContent { SettingsScreen(viewModel) }

            onNodeWithTag("settingsExpand-language").performScrollTo().performClick()
            onNodeWithTag("language-ENGLISH").assertIsDisplayed()

            onNodeWithTag("settingsExpand-currency").performScrollTo().performClick()
            onAllNodesWithTag("language-ENGLISH").assertCountEquals(0)
            onNodeWithText("CHF").assertIsSelected()
        }
    }

    "clicking Categories row triggers navigation" {
        withSettingsViewModel { viewModel ->
            var navigatedToCategories = false

            setContent {
                SettingsScreen(
                    viewModel = viewModel,
                    onNavigateToCategories = { navigatedToCategories = true },
                )
            }
            onNodeWithText("Categories").assertIsDisplayed().performClick()
            navigatedToCategories shouldBe true
        }
    }

    "clicking Accounts row triggers navigation" {
        withSettingsViewModel { viewModel ->
            var navigatedToAccounts = false

            setContent {
                SettingsScreen(
                    viewModel = viewModel,
                    onNavigateToAccounts = { navigatedToAccounts = true },
                )
            }
            onNodeWithText("Accounts").assertIsDisplayed().performClick()
            navigatedToAccounts shouldBe true
        }
    }

    "clicking Budgets row triggers navigation" {
        withSettingsViewModel { viewModel ->
            var navigatedToBudgets = false

            setContent {
                SettingsScreen(
                    viewModel = viewModel,
                    onNavigateToBudgets = { navigatedToBudgets = true },
                )
            }
            onNodeWithText("Budgets").performClick()
            navigatedToBudgets shouldBe true
        }
    }

    "clicking Insights row triggers navigation" {
        withSettingsViewModel { viewModel ->
            var navigatedToInsights = false

            setContent {
                SettingsScreen(
                    viewModel = viewModel,
                    onNavigateToInsights = { navigatedToInsights = true },
                )
            }
            onNodeWithText("Insights").performClick()
            navigatedToInsights shouldBe true
        }
    }

    "clicking Import in the confirmation dialog triggers the file picker" {
        withSettingsViewModel { viewModel ->
            var pickerInvoked = false

            setContent {
                SettingsScreen(
                    viewModel = viewModel,
                    pickImportFile = { pickerInvoked = true },
                )
            }

            onNodeWithText("Import from Ivy").performScrollTo().performClick()
            onNodeWithText(
                "This will replace all your current accounts, categories and transactions. Continue?",
            ).assertExists()
            onNodeWithText("Import").performClick()

            pickerInvoked shouldBe true
        }
    }

    "clicking Cancel in the confirmation dialog does not trigger the file picker" {
        withSettingsViewModel { viewModel ->
            var pickerInvoked = false

            setContent {
                SettingsScreen(
                    viewModel = viewModel,
                    pickImportFile = { pickerInvoked = true },
                )
            }

            onNodeWithText("Import from Ivy").performScrollTo().performClick()
            onNodeWithText("Cancel").performClick()

            pickerInvoked shouldBe false
            onAllNodesWithText(
                "This will replace all your current accounts, categories and transactions. Continue?",
            ).assertCountEquals(0)
        }
    }

    "clicking Currency rates row triggers navigation" {
        withSettingsViewModel { viewModel ->
            var navigatedToRates = false

            setContent {
                SettingsScreen(
                    viewModel = viewModel,
                    onNavigateToRates = { navigatedToRates = true },
                )
            }
            onNodeWithText("Currency rates").performClick()
            navigatedToRates shouldBe true
        }
    }

    "import success shows a note when transactions were routed to split accounts" {
        withSettingsViewModel { viewModel ->
            setContent { SettingsScreen(viewModel) }

            val json = splitCurrencyIvyJson

            viewModel.backup.importIvy(ByteArrayInputStream(buildIvyZip(json)))
            withTimeout(5_000.milliseconds) { viewModel.backup.importState.first { it is BackupState.Success } }

            onNodeWithText(
                "Note: 1 transaction(s) were in a different currency than their account " +
                    "and were imported into new \"IVY: …\" accounts.",
                substring = true,
            ).assertExists()
        }
    }

    "import success without conflicts shows no split-account note" {
        withSettingsViewModel { viewModel ->
            setContent { SettingsScreen(viewModel) }

            viewModel.backup.importIvy(ByteArrayInputStream(buildIvyZip(minimalIvyJson)))
            withTimeout(5_000.milliseconds) { viewModel.backup.importState.first { it is BackupState.Success } }

            onNodeWithText("Imported 3 accounts, 3 categories, 5 transactions").assertExists()
            onAllNodesWithText("different currency", substring = true).assertCountEquals(0)
        }
    }

    "clicking Back up database triggers the backup picker" {
        withSettingsViewModel { viewModel ->
            var pickerInvoked = false

            setContent {
                SettingsScreen(
                    viewModel = viewModel,
                    pickBackupFile = { pickerInvoked = true },
                )
            }

            onNodeWithText("Back up database").performScrollTo().performClick()

            pickerInvoked shouldBe true
        }
    }

    "clicking Restore in the confirmation dialog triggers the restore picker" {
        withSettingsViewModel { viewModel ->
            var pickerInvoked = false

            setContent {
                SettingsScreen(
                    viewModel = viewModel,
                    pickRestoreFile = { pickerInvoked = true },
                )
            }

            onNodeWithText("Restore from backup").performScrollTo().performClick()
            onNodeWithText(
                "This will replace all your current accounts, categories, transactions and settings. Continue?",
            ).assertExists()
            onNodeWithText("Restore").performClick()

            pickerInvoked shouldBe true
        }
    }

    "clicking Cancel in the restore confirmation dialog does not trigger the restore picker" {
        withSettingsViewModel { viewModel ->
            var pickerInvoked = false

            setContent {
                SettingsScreen(
                    viewModel = viewModel,
                    pickRestoreFile = { pickerInvoked = true },
                )
            }

            onNodeWithText("Restore from backup").performScrollTo().performClick()
            onNodeWithText("Cancel").performClick()

            pickerInvoked shouldBe false
            onAllNodesWithText(
                "This will replace all your current accounts, categories, transactions and settings. Continue?",
            ).assertCountEquals(0)
        }
    }

    "restore success shows the restored counts" {
        withSettingsViewModel { viewModel ->
            setContent { SettingsScreen(viewModel) }

            val source = lindenDatabase()
            source.accountQueries.insert("Cash", "CHF", 0)
            val bytes = ByteArrayOutputStream().also { LindenBackupManager(source).backupTo(it) }.toByteArray()
            viewModel.backup.restoreFrom(ByteArrayInputStream(bytes))
            withTimeout(5_000.milliseconds) { viewModel.backup.restoreState.first { it is BackupState.Success } }

            onNodeWithText("Restored 1 accounts, 0 categories, 0 entries").assertExists()
        }
    }

    "backup success shows a confirmation row" {
        withSettingsViewModel { viewModel ->
            setContent { SettingsScreen(viewModel) }

            viewModel.backup.backupTo(ByteArrayOutputStream())
            withTimeout(5_000.milliseconds) { viewModel.backup.backupState.first { it is BackupState.Success } }

            onNodeWithText("Backup saved.").assertExists()
        }
    }

    "restore error shows the failure message" {
        withSettingsViewModel { viewModel ->
            setContent { SettingsScreen(viewModel) }

            viewModel.backup.restoreFrom(ByteArrayInputStream("garbage".encodeToByteArray()))
            withTimeout(5_000.milliseconds) { viewModel.backup.restoreState.first { it is BackupState.Error } }

            onNodeWithText("Restore failed:", substring = true).assertExists()
        }
    }

    "restore error without an exception message shows the localized fallback" {
        withSettingsViewModel { viewModel ->
            setContent { SettingsScreen(viewModel) }

            val failingInput = object : InputStream() {
                override fun read(): Int = throw RuntimeException()
            }
            viewModel.backup.restoreFrom(failingInput)
            withTimeout(5_000.milliseconds) { viewModel.backup.restoreState.first { it is BackupState.Error } }

            onNodeWithText("Restore failed: unknown error").assertExists()
        }
    }
})

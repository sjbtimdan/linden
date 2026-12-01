package org.sjbtimdan.linden.ui

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.sjbtimdan.linden.data.AccountSeed
import org.sjbtimdan.linden.model.AppLanguage
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.model.ThemeMode
import org.sjbtimdan.linden.ui.capture.NotificationAccess
import java.util.Locale

/**
 * Runs a first-run test and restores the JVM locale afterwards: the screen
 * applies the language override during composition, which mutates the default
 * locale. Pinning US gives the locale-based currency suggestion a fixed input.
 */
@OptIn(ExperimentalTestApi::class)
private fun runFirstRunTest(block: suspend ComposeUiTest.() -> Unit) {
    onTestMain {
        runComposeUiTest {
            val originalLocale = Locale.getDefault()
            Locale.setDefault(Locale.US)
            try {
                block()
            } finally {
                Locale.setDefault(originalLocale)
            }
        }
    }
}

/** Clicks the wizard's Continue/Get started button [times] times. */
@OptIn(ExperimentalTestApi::class)
private suspend fun ComposeUiTest.advance(times: Int = 1) {
    repeat(times) { onNodeWithTag("firstRunContinue").performClick() }
}

private fun access(supported: Boolean, granted: Boolean = false, onOpen: () -> Unit = {}) =
    NotificationAccess(supported = supported, granted = granted, openSettings = onOpen)

@OptIn(ExperimentalTestApi::class)
class FirstRunScreenTest : StringSpec({

    "firstRunSteps opens on welcome, collects preferences, accounts and categories, then optional capture" {
        firstRunSteps(captureSupported = false) shouldBe
            listOf(FirstRunStep.Welcome, FirstRunStep.Setup, FirstRunStep.Accounts, FirstRunStep.Categories)

        firstRunSteps(captureSupported = true) shouldBe
            listOf(
                FirstRunStep.Welcome,
                FirstRunStep.Setup,
                FirstRunStep.Accounts,
                FirstRunStep.Categories,
                FirstRunStep.Capture,
            )
    }

    "the categories step shows the sample categories a fresh install starts with" {
        runFirstRunTest {
            setContent {
                FirstRunScreen(onComplete = { _, _, _, _, _ -> })
            }

            advance(3)

            onNodeWithText("Set up your categories").assertIsDisplayed()
            onNodeWithText(
                "Linden starts with a few sample categories. You can add or edit them at any time in Settings.",
            )
                .assertIsDisplayed()
            listOf("Groceries", "Car", "Bills", "Salary", "Interest", "Dividends").forEach {
                onNodeWithText(it).assertIsDisplayed()
            }
        }
    }

    "back returns from the categories step to the accounts step" {
        runFirstRunTest {
            setContent {
                FirstRunScreen(onComplete = { _, _, _, _, _ -> })
            }

            advance(3)
            onNodeWithTag("firstRunBack").performClick()

            onNodeWithText("Set up your accounts").assertIsDisplayed()
        }
    }

    "starts on the welcome step with the app's promise and features" {
        runFirstRunTest {
            setContent {
                FirstRunScreen(onComplete = { _, _, _, _, _ -> })
            }

            onNodeWithText("Welcome to Linden").assertIsDisplayed()
            onNodeWithText("Linden helps you to track your income and expenses.").assertIsDisplayed()
            onNodeWithText("Multiple currencies").assertIsDisplayed()
            onNodeWithText("Stored on your device").assertIsDisplayed()
            onNodeWithText("Fast entry").assertIsDisplayed()
            onNodeWithText("Ledger").assertIsDisplayed()
            onNodeWithText("Get started").assertIsDisplayed()
            onNodeWithTag("firstRunBack").assertDoesNotExist()
        }
    }

    "shows language, currency and theme together with pre-selected choices" {
        runFirstRunTest {
            setContent {
                FirstRunScreen(onComplete = { _, _, _, _, _ -> })
            }

            advance()
            onNodeWithText("Make it yours").assertIsDisplayed()
            onNodeWithTag("firstRunLanguage-ENGLISH").assertIsSelected()
            onNodeWithTag("firstRunCurrency-USD").assertIsSelected()
            onNodeWithTag("firstRunTheme-SYSTEM").assertIsSelected()
            onNodeWithText("Continue").assertIsDisplayed()
        }
    }

    "uses an injected initial currency instead of the locale suggestion" {
        runFirstRunTest {
            setContent {
                FirstRunScreen(initialCurrency = Currency.JPY, onComplete = { _, _, _, _, _ -> })
            }

            advance()
            onNodeWithTag("firstRunCurrency-JPY").assertIsSelected()
        }
    }

    "completes with the pre-selected choices by advancing to the end" {
        runFirstRunTest {
            var completed: Triple<AppLanguage, Currency, ThemeMode>? = null
            var accounts: List<AccountSeed>? = null
            setContent {
                FirstRunScreen { language, currency, theme, chosenAccounts, _ ->
                    completed = Triple(language, currency, theme)
                    accounts = chosenAccounts
                }
            }

            advance(4)

            completed shouldBe Triple(AppLanguage.ENGLISH, Currency.USD, ThemeMode.SYSTEM)
            accounts shouldBe listOf(
                AccountSeed("Current Account", Currency.USD),
                AccountSeed("Savings Account", Currency.USD),
            )
        }
    }

    "completes with the selected currency from the combined screen" {
        runFirstRunTest {
            var completed: Currency? = null
            setContent {
                FirstRunScreen { _, currency, _, _, _ -> completed = currency }
            }

            advance()
            onNodeWithTag("firstRunCurrency-CHF").performClick()
            advance(3)

            completed shouldBe Currency.CHF
        }
    }

    "completes with the selected language and theme" {
        runFirstRunTest {
            var completed: Triple<AppLanguage, Currency, ThemeMode>? = null
            setContent {
                FirstRunScreen { language, currency, theme, _, _ ->
                    completed = Triple(language, currency, theme)
                }
            }

            advance()
            onNodeWithTag("firstRunLanguage-FRENCH").performClick()
            onNodeWithTag("firstRunTheme-DARK").performClick()
            advance(3)

            completed shouldBe Triple(AppLanguage.FRENCH, Currency.USD, ThemeMode.DARK)
        }
    }

    "completes with the AMOLED theme" {
        runFirstRunTest {
            var completed: ThemeMode? = null
            setContent {
                FirstRunScreen { _, _, theme, _, _ -> completed = theme }
            }

            advance()
            onNodeWithTag("firstRunTheme-AMOLED").performClick()
            advance(3)

            completed shouldBe ThemeMode.AMOLED
        }
    }

    "picking a language previews it immediately" {
        runFirstRunTest {
            setContent {
                FirstRunScreen(onComplete = { _, _, _, _, _ -> })
            }

            advance()
            onNodeWithTag("firstRunLanguage-FRENCH").performClick()

            onNodeWithText("Continuer").assertIsDisplayed()
        }
    }

    "the combined screen renders in the picked language" {
        runFirstRunTest {
            setContent {
                FirstRunScreen(onComplete = { _, _, _, _, _ -> })
            }

            advance()
            onNodeWithTag("firstRunLanguage-FRENCH").performClick()

            onNodeWithText("Personnalisez").assertIsDisplayed()
            onNodeWithText("Choisissez votre devise").assertIsDisplayed()
            onNodeWithText("Choisissez votre thème").assertIsDisplayed()
        }
    }

    "back returns from the setup screen to the welcome step" {
        runFirstRunTest {
            setContent {
                FirstRunScreen(onComplete = { _, _, _, _, _ -> })
            }

            advance()
            onNodeWithTag("firstRunBack").performClick()

            onNodeWithText("Welcome to Linden").assertIsDisplayed()
        }
    }

    "the accounts step starts with the two editable presets in the chosen currency" {
        runFirstRunTest {
            setContent {
                FirstRunScreen(onComplete = { _, _, _, _, _ -> })
            }

            advance(2)

            onNodeWithText("Set up your accounts").assertIsDisplayed()
            onNodeWithTag("firstRunAccountName-0").assertTextEquals("Name", "Current Account")
            onNodeWithTag("firstRunAccountName-1").assertTextEquals("Name", "Savings Account")
            onNodeWithTag("firstRunAccountCurrency-0-USD").assertIsSelected()
            onNodeWithTag("firstRunAccountCurrency-1-USD").assertIsSelected()
            onNodeWithTag("firstRunAccountBalance-0").assertTextEquals("Initial balance", "")
        }
    }

    "account presets follow the setup currency until given their own" {
        runFirstRunTest {
            var accounts: List<AccountSeed>? = null
            setContent {
                FirstRunScreen { _, _, _, chosenAccounts, _ -> accounts = chosenAccounts }
            }

            advance()
            onNodeWithTag("firstRunCurrency-JPY").performClick()
            advance(3)

            accounts shouldBe listOf(
                AccountSeed("Current Account", Currency.JPY),
                AccountSeed("Savings Account", Currency.JPY),
            )
        }
    }

    "renamed accounts, per-account currencies and opening balances reach completion" {
        runFirstRunTest {
            var accounts: List<AccountSeed>? = null
            setContent {
                FirstRunScreen { _, _, _, chosenAccounts, _ -> accounts = chosenAccounts }
            }

            advance(2)
            onNodeWithTag("firstRunAccountName-0").performTextClearance()
            onNodeWithTag("firstRunAccountName-0").performTextInput("Everyday")
            onNodeWithTag("firstRunAccountCurrency-0-JPY").performClick()
            onNodeWithTag("firstRunAccountBalance-0").performTextInput("12,500")
            onNodeWithTag("firstRunAccountName-1").performTextClearance()
            onNodeWithTag("firstRunAccountName-1").performTextInput("Rainy day")
            onNodeWithTag("firstRunAccountBalance-1").performTextInput("2.50")
            advance(2)

            accounts shouldBe listOf(
                AccountSeed("Everyday", Currency.JPY, 1_250_000),
                AccountSeed("Rainy day", Currency.USD, 250),
            )
        }
    }

    "the opening balance field filters out non-amount characters" {
        runFirstRunTest {
            var accounts: List<AccountSeed>? = null
            setContent {
                FirstRunScreen { _, _, _, chosenAccounts, _ -> accounts = chosenAccounts }
            }

            advance(2)
            onNodeWithTag("firstRunAccountBalance-0").performTextInput("abc1x00.5")
            advance(2)

            accounts?.first()?.initialBalance shouldBe 10_050
        }
    }

    "continue stays disabled while an account name or balance is invalid" {
        runFirstRunTest {
            setContent {
                FirstRunScreen(onComplete = { _, _, _, _, _ -> })
            }

            advance(2)
            onNodeWithTag("firstRunAccountName-0").performTextClearance()
            onNodeWithTag("firstRunContinue").assertIsNotEnabled()

            onNodeWithTag("firstRunAccountName-0").performTextInput("Everyday")
            onNodeWithTag("firstRunAccountCurrency-0-JPY").performClick()
            onNodeWithTag("firstRunAccountBalance-0").performTextInput("1000.50")
            onNodeWithText("Enter a valid amount").assertIsDisplayed()
            onNodeWithTag("firstRunContinue").assertIsNotEnabled()

            onNodeWithTag("firstRunAccountBalance-0").performTextClearance()
            onNodeWithTag("firstRunAccountBalance-0").performTextInput("1,000")
            onNodeWithTag("firstRunContinue").assertIsEnabled()
        }
    }

    "back returns from the accounts step to the setup screen" {
        runFirstRunTest {
            setContent {
                FirstRunScreen(onComplete = { _, _, _, _, _ -> })
            }

            advance(2)
            onNodeWithTag("firstRunBack").performClick()

            onNodeWithText("Make it yours").assertIsDisplayed()
        }
    }

    "payment capture is introduced with its grant on its own step when supported" {
        runFirstRunTest {
            var opened = false
            setContent {
                FirstRunScreen(
                    onComplete = { _, _, _, _, _ -> },
                    access = access(supported = true, onOpen = { opened = true }),
                )
            }

            advance(4)
            onNodeWithText("Payment capture").assertIsDisplayed()
            onNodeWithTag("firstRunCaptureAccess").assertIsDisplayed()
            onNodeWithTag("firstRunCaptureFind").assertIsDisplayed()
            onNodeWithTag("firstRunCaptureAllowed").assertDoesNotExist()

            onNodeWithTag("firstRunCaptureAccess").performClick()

            opened shouldBe true
        }
    }

    "payment capture is not offered where the platform cannot capture" {
        runFirstRunTest {
            var completed = false
            setContent {
                FirstRunScreen(
                    onComplete = { _, _, _, _, _ -> completed = true },
                    access = access(supported = false),
                )
            }

            advance(4)

            onNodeWithText("Payment capture").assertDoesNotExist()
            onNodeWithTag("firstRunCaptureAccess").assertDoesNotExist()
            completed shouldBe true
        }
    }

    "granted notification access replaces the button with its state" {
        runFirstRunTest {
            setContent {
                FirstRunScreen(
                    onComplete = { _, _, _, _, _ -> },
                    access = access(supported = true, granted = true),
                )
            }

            advance(4)
            onNodeWithTag("firstRunCaptureAllowed").assertIsDisplayed()
            onNodeWithTag("firstRunCaptureAccess").assertDoesNotExist()
            onNodeWithTag("firstRunCaptureFind").assertDoesNotExist()
        }
    }

    "the capture step explains the setup and how apps are added" {
        runFirstRunTest {
            setContent {
                FirstRunScreen(
                    onComplete = { _, _, _, _, _ -> },
                    access = access(supported = true),
                )
            }

            advance(4)

            onNodeWithText("How it works").assertIsDisplayed()
            onNodeWithText("Grant access to Linden.").assertIsDisplayed()
            onNodeWithText("Finish setup.").assertIsDisplayed()
            onNodeWithText(
                "Open Settings → Payment capture, tap Add app, pick a banking app, " +
                    "then choose the account its payments post to.",
            ).assertIsDisplayed()
            onNodeWithText("You can add or remove apps any time in Settings → Payment capture.")
                .assertIsDisplayed()
            onNodeWithTag("firstRunCaptureChooseApps").assertDoesNotExist()
        }
    }

    "choose apps now completes setup and asks for payment capture" {
        runFirstRunTest {
            var completed: Triple<AppLanguage, Currency, ThemeMode>? = null
            var openCapture: Boolean? = null
            setContent {
                FirstRunScreen(
                    onComplete = { language, currency, theme, _, capture ->
                        completed = Triple(language, currency, theme)
                        openCapture = capture
                    },
                    access = access(supported = true, granted = true),
                )
            }

            advance(4)
            onNodeWithTag("firstRunCaptureChooseApps").performClick()

            completed shouldBe Triple(AppLanguage.ENGLISH, Currency.USD, ThemeMode.SYSTEM)
            openCapture shouldBe true
        }
    }

    "continue from the capture step leaves payment capture closed" {
        runFirstRunTest {
            var openCapture: Boolean? = null
            setContent {
                FirstRunScreen(
                    onComplete = { _, _, _, _, capture -> openCapture = capture },
                    access = access(supported = true, granted = true),
                )
            }

            advance(5)

            openCapture shouldBe false
        }
    }

    "system back is disabled on the first step" {
        runFirstRunTest {
            var backEnabled: Boolean? = null
            setContent {
                FirstRunScreen(
                    onComplete = { _, _, _, _, _ -> },
                    systemBackHandler = { enabled, _ -> backEnabled = enabled },
                )
            }

            onNodeWithText("Welcome to Linden").assertIsDisplayed()
            onNodeWithTag("firstRunBack").assertDoesNotExist()

            backEnabled shouldBe false
        }
    }

    "system back walks the wizard back instead of leaving it" {
        runFirstRunTest {
            var systemBack: (() -> Unit)? = null
            setContent {
                FirstRunScreen(
                    onComplete = { _, _, _, _, _ -> },
                    access = access(supported = true),
                    systemBackHandler = { enabled, onBack -> if (enabled) systemBack = onBack },
                )
            }

            advance(4)
            onNodeWithText("Payment capture").assertIsDisplayed()
            waitForIdle()

            systemBack shouldNotBe null
            systemBack!!.invoke()
            waitForIdle()

            onNodeWithText("Set up your categories").assertIsDisplayed()
        }
    }
})

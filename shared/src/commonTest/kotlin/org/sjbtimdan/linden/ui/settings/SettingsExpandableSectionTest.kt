package org.sjbtimdan.linden.ui.settings

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import org.sjbtimdan.linden.ui.onTestMain

@OptIn(ExperimentalTestApi::class)
class SettingsExpandableSectionTest : StringSpec({

    "shows the title and current value while collapsed" {
        onTestMain {
            runComposeUiTest {
                setContent {
                    SettingsExpandableSection(
                        key = "theme",
                        title = "Theme",
                        value = "System",
                        expanded = false,
                        onToggle = {},
                    ) {
                        Text("Light")
                    }
                }

                onNodeWithText("Theme").assertIsDisplayed()
                onNodeWithText("System").assertIsDisplayed()
                onAllNodesWithText("Light").assertCountEquals(0)
            }
        }
    }

    "reveals its content and hides the value when expanded" {
        onTestMain {
            runComposeUiTest {
                setContent {
                    SettingsExpandableSection(
                        key = "theme",
                        title = "Theme",
                        value = "System",
                        expanded = true,
                        onToggle = {},
                    ) {
                        Text("Light")
                    }
                }

                onNodeWithText("Light").assertIsDisplayed()
                onAllNodesWithText("System").assertCountEquals(0)
            }
        }
    }

    "hides its content again when collapsed" {
        onTestMain {
            runComposeUiTest {
                setContent {
                    var expanded by remember { mutableStateOf(true) }
                    SettingsExpandableSection(
                        key = "theme",
                        title = "Theme",
                        value = "System",
                        expanded = expanded,
                        onToggle = { expanded = !expanded },
                    ) {
                        Text("Light")
                    }
                }

                onNodeWithTag("settingsExpand-theme").performClick()
                onAllNodesWithText("Light").assertCountEquals(0)
                onNodeWithText("System").assertIsDisplayed()
            }
        }
    }

    "reports every header click" {
        onTestMain {
            runComposeUiTest {
                var toggles = 0
                setContent {
                    SettingsExpandableSection(
                        key = "theme",
                        title = "Theme",
                        value = "System",
                        expanded = false,
                        onToggle = { toggles++ },
                    ) {
                        Text("Light")
                    }
                }

                onNodeWithTag("settingsExpand-theme").performClick()
                onNodeWithTag("settingsExpand-theme").performClick()

                toggles shouldBe 2
            }
        }
    }
})

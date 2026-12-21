package org.sjbtimdan.linden.ui.entry

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput

@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.waitForText(text: String) {
    waitUntil(timeoutMillis = 5_000) {
        onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }
}

/**
 * Taps dead space to drop focus, as a user would to close the keyboard and
 * bring the full form back. The horizontal centre is used (not the left edge)
 * so the tap always lands inside the centred content column, whose max width
 * (720dp) is narrower than the test canvas on wide surfaces.
 */
@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.tapOutside() {
    onRoot().performTouchInput {
        click(Offset(centerX, bottom - 40f))
    }
}

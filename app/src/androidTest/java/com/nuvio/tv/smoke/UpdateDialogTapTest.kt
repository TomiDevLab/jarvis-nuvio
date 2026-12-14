package com.nuvio.tv.smoke

import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.updater.ui.UpdateUnknownSourcesDialog
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * Regression (user screenshot 2026-12-14): the "Aktualizácia aplikácie"
 * unknown-sources dialog buttons did not respond to touch. Both buttons
 * must have a click action and fire on tap.
 */
class UpdateDialogTapTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun bothButtonsRespondToTap() {
        var opened = 0
        var dismissed = 0
        compose.setContent {
            NuvioTheme {
                UpdateUnknownSourcesDialog(
                    onOpenSettings = { opened++ },
                    onDismiss = { dismissed++ }
                )
            }
        }

        compose.onNodeWithText("Open Settings")
            .assertHasClickAction()
            .performClick()
        compose.onNodeWithText("Close")
            .assertHasClickAction()
            .performClick()

        assertEquals(1, opened)
        assertEquals(1, dismissed)
    }
}

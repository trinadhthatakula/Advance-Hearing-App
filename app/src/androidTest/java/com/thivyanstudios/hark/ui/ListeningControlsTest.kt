package com.thivyanstudios.hark.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.thivyanstudios.hark.R
import com.thivyanstudios.hark.ui.screens.LoudnessDial
import com.thivyanstudios.hark.ui.theme.HarkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ListeningControlsTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun adjustingBoostDoesNotToggleListening() {
        val boost = mutableFloatStateOf(12f)
        var toggles = 0
        compose.setContent {
            HarkTheme {
                LoudnessDial(boost.floatValue, false, false, { boost.floatValue = it }, { toggles++ }, Modifier.size(204.dp))
            }
        }
        val dial = compose.onNodeWithContentDescription(context.getString(R.string.dial_label))
        dial.performTouchInput { click(Offset(center.x, height * 0.08f)) }
        compose.runOnIdle { assertEquals(12f, boost.floatValue, 0f) }
        dial.performTouchInput {
            swipe(Offset(center.x, height * 0.08f), Offset(width * 0.92f, center.y))
        }
        compose.runOnIdle {
            assertEquals(20f, boost.floatValue, 0f)
            assertEquals(0, toggles)
        }
        dial.performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(19f)) }
        compose.runOnIdle {
            assertEquals(19f, boost.floatValue, 0f)
            assertEquals(0, toggles)
        }
        compose.onNodeWithText(context.getString(R.string.dial_listen)).performClick()
        compose.runOnIdle { assertEquals(1, toggles) }
    }

    @Test
    fun permissionDialogKeepsCancelSeparateFromOpeningSettings() {
        var dismissals = 0
        var settingsRequests = 0
        compose.setContent {
            HarkTheme { MicrophonePermissionDialog({ dismissals++ }, { settingsRequests++ }) }
        }
        compose.onNodeWithText(context.getString(android.R.string.cancel)).performClick()
        compose.runOnIdle {
            assertEquals(1, dismissals)
            assertEquals(0, settingsRequests)
        }
        compose.onNodeWithText(context.getString(R.string.open_app_settings)).performClick()
        compose.runOnIdle { assertEquals(1, settingsRequests) }
    }
}

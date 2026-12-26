package com.example.dragodino

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DragoUiRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `home screen renders controls and navigates across Home History Settings`() {
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("start_dino_button").assertIsDisplayed()
        composeRule.onNodeWithTag("emergency_stop_button").assertIsDisplayed()
        composeRule.onNodeWithText("DRAGO DINO AI").assertIsDisplayed()

        // Navigate to History — starts cleanly empty with no fake sessions
        composeRule.onNodeWithTag("nav_history").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("NO REAL SESSIONS RECORDED").assertIsDisplayed()

        // Navigate to Settings — shows honest unsupported ducking and clear controls
        composeRule.onNodeWithTag("nav_settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("toggle_auto_restart").assertIsDisplayed()
        composeRule.onNodeWithTag("theme_plasma_purple").assertIsDisplayed()

        // Return to Home
        composeRule.onNodeWithTag("nav_home").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("start_dino_button").assertIsDisplayed()
    }

    @Test
    fun `tapping Start Dino without Accessibility fails honestly`() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("start_dino_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("ERROR").assertIsDisplayed()
    }
}

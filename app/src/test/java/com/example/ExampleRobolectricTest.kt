package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun appNameMatchesSolace() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Solace", context.getString(R.string.app_name))
    }

    @Test
    fun mainScreenRendersDotMatrixAndTextBox() {
        composeRule.mainClock.autoAdvance = false
        composeRule.mainClock.advanceTimeBy(100L)
        composeRule.onNodeWithTag("solace_title").assertIsDisplayed()
        composeRule.onNodeWithTag("solace_dot_matrix").assertIsDisplayed()
        composeRule.onNodeWithTag("solace_text_input").assertIsDisplayed()
        composeRule.onNodeWithTag("solace_voice_button").assertIsDisplayed()
        composeRule.onNodeWithTag("solace_send_button").assertIsDisplayed()
    }

    @Test
    fun typingInTextBoxUpdatesInputAndControlsRespond() {
        composeRule.mainClock.autoAdvance = false
        composeRule.mainClock.advanceTimeBy(100L)
        composeRule.onNodeWithTag("solace_text_input").performTextInput("Hello Solace")
        composeRule.mainClock.advanceTimeBy(100L)
        composeRule.onNodeWithTag("solace_text_input").assertTextContains("Hello Solace")
        composeRule.onNodeWithTag("toggle_speech_button").performClick()
        composeRule.mainClock.advanceTimeBy(100L)
        composeRule.onNodeWithTag("solace_send_button").assertIsDisplayed()
    }
}

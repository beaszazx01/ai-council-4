package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun appName_matchesAiCouncil4() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("AI Council 4", appName)
    }

    @Test
    fun ui_displaysAllFourCouncilCardsAndNavigatesToSettingsWithRenderUrl() {
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("AI Council 4").assertIsDisplayed()
        composeTestRule.onNodeWithTag("team_card_openrouter").assertIsDisplayed()
        composeTestRule.onNodeWithTag("team_card_gemini").assertIsDisplayed()
        composeTestRule.onNodeWithTag("team_card_cloudflare").assertIsDisplayed()
        composeTestRule.onNodeWithTag("team_card_sambanova").assertIsDisplayed()

        // Navigate to Settings via header settings button
        composeTestRule.onNodeWithTag("header_settings_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("ตั้งค่า HTTPS Backend & ความปลอดภัย").assertIsDisplayed()
        composeTestRule.onNodeWithTag("backend_proxy_card").assertIsDisplayed()
        composeTestRule.onNodeWithText("https://ai-council-4.onrender.com").assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_lazy_list")
            .performScrollToNode(hasTestTag("settings_card_openrouter"))
        composeTestRule.onNodeWithTag("settings_card_openrouter").assertIsDisplayed()

        // Navigate to History tab
        composeTestRule.onNodeWithTag("nav_bar_history").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("ประวัติการประชุม (ในเครื่อง)").assertIsDisplayed()
    }
}

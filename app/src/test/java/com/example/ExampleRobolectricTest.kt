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
import com.example.data.local.SettingsRepository
import com.example.data.remote.AiApiClient
import com.example.data.remote.AiCallResult
import com.example.data.security.BackendConfigStore
import com.example.domain.model.AiProvider
import com.example.domain.model.KeySource
import com.example.domain.model.ProviderCatalog
import com.example.domain.model.QuotaStatus
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
    fun costGuardrail_enforcesFreeModelsOnlyByDefault() {
        // OpenRouter requires :free suffix
        assertTrue(
            ProviderCatalog.isModelVerifiedFree(
                AiProvider.OPENROUTER,
                "meta-llama/llama-3.3-70b-instruct:free"
            )
        )
        assertFalse(
            ProviderCatalog.isModelVerifiedFree(
                AiProvider.OPENROUTER,
                "openai/gpt-4o-mini"
            )
        )
        // SambaNova (Optional) defaults to unverified until user confirms quota
        assertFalse(
            ProviderCatalog.isModelVerifiedFree(
                AiProvider.SAMBANOVA,
                "Meta-Llama-3.3-70B-Instruct"
            )
        )
        // Gemini & Cloudflare Workers AI verified free tier models
        assertTrue(ProviderCatalog.isModelVerifiedFree(AiProvider.GEMINI, "gemini-2.5-flash"))
        assertTrue(
            ProviderCatalog.isModelVerifiedFree(
                AiProvider.CLOUDFLARE,
                "@cf/meta/llama-3.1-8b-instruct"
            )
        )
    }

    @Test
    fun backendConfigStore_rejectsHttpAndAcceptsHttps() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = BackendConfigStore(context)
        store.clearBackendUrl()

        assertFalse(BackendConfigStore.isValidHttpsUrl("http://example.com"))
        assertFalse(BackendConfigStore.isValidHttpsUrl("not-a-url"))
        assertFalse(store.saveBackendUrl("http://insecure-backend.example.com"))
        assertEquals("", store.getBackendUrl())

        assertTrue(store.saveBackendUrl("https://ai-council-backend.run.app/"))
        assertEquals("https://ai-council-backend.run.app", store.getBackendUrl())

        store.clearBackendUrl()
    }

    @Test
    fun apiClient_blocksUnverifiedPaidModelBeforeNetworkCall() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = BackendConfigStore(context)
        val client = AiApiClient(store)

        val result = client.generateCompletion(
            provider = AiProvider.OPENROUTER,
            modelId = "openai/gpt-4o-mini",
            allowUnverifiedConfirmed = false,
            systemPrompt = "sys",
            userPrompt = "hello"
        )

        assertTrue(result is AiCallResult.Failure)
        val failure = result as AiCallResult.Failure
        assertEquals(QuotaStatus.PAID_BLOCKED, failure.newQuotaStatus)
    }

    @Test
    fun apiClient_blocksWhenNoHttpsBackendConfigured() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = BackendConfigStore(context)
        store.clearBackendUrl()
        val client = AiApiClient(store)

        val result = client.generateCompletion(
            provider = AiProvider.OPENROUTER,
            modelId = "meta-llama/llama-3.3-70b-instruct:free",
            allowUnverifiedConfirmed = false,
            systemPrompt = "sys",
            userPrompt = "hello"
        )

        assertTrue(result is AiCallResult.Failure)
        val failure = result as AiCallResult.Failure
        assertEquals(QuotaStatus.UNAVAILABLE, failure.newQuotaStatus)
    }

    @Test
    fun settingsRepository_autoDisablesProvidersWithoutBackendOrServerSecret() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = BackendConfigStore(context)
        val repo = SettingsRepository(context, store)
        repo.clearAllSettingsAndBackend()

        // Without HTTPS backend URL, all 4 providers are auto-disabled
        val initialConfigs = repo.getProviderConfigsSnapshot()
        initialConfigs.forEach { cfg ->
            assertFalse(cfg.enabled)
            assertFalse(cfg.isEligibleToRun)
            assertEquals(KeySource.NONE, cfg.keySource)
            assertEquals(QuotaStatus.UNAVAILABLE, cfg.quotaStatus)
        }

        // With HTTPS backend URL + server availability only for OpenRouter
        assertTrue(store.saveBackendUrl("https://ai-council-backend.run.app"))
        repo.applyServerAvailability(
            mapOf(
                AiProvider.OPENROUTER to true,
                AiProvider.GEMINI to false,
                AiProvider.CLOUDFLARE to false,
                AiProvider.SAMBANOVA to false
            )
        )

        val afterSync = repo.getProviderConfigsSnapshot()
        val orConfig = afterSync.first { it.provider == AiProvider.OPENROUTER }
        val geminiConfig = afterSync.first { it.provider == AiProvider.GEMINI }
        assertTrue(orConfig.enabled)
        assertTrue(orConfig.isEligibleToRun)
        assertEquals(KeySource.SERVER_SECRET, orConfig.keySource)
        assertEquals(QuotaStatus.FREE, orConfig.quotaStatus)

        assertFalse(geminiConfig.enabled)
        assertFalse(geminiConfig.isEligibleToRun)
        assertEquals(KeySource.SERVER_UNCONFIGURED, geminiConfig.keySource)
        assertEquals(QuotaStatus.UNAVAILABLE, geminiConfig.quotaStatus)

        repo.clearAllSettingsAndBackend()
    }

    @Test
    fun ui_displaysAllFourCouncilCardsAndNavigatesToSettings() {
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
        composeTestRule.onNodeWithTag("settings_lazy_list")
            .performScrollToNode(hasTestTag("settings_card_openrouter"))
        composeTestRule.onNodeWithTag("settings_card_openrouter").assertIsDisplayed()

        // Navigate to History tab
        composeTestRule.onNodeWithTag("nav_bar_history").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("ประวัติการประชุม (ในเครื่อง)").assertIsDisplayed()
    }
}

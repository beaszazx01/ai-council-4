package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.SettingsRepository
import com.example.data.remote.AiApiClient
import com.example.data.remote.AiCallResult
import com.example.data.security.BackendConfigStore
import com.example.domain.council.CouncilOrchestrator
import com.example.domain.model.AiProvider
import com.example.domain.model.CouncilPhase
import com.example.domain.model.KeySource
import com.example.domain.model.ProviderCatalog
import com.example.domain.model.QuotaStatus
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CouncilBackendUnitTest {

    @Test
    fun costGuardrail_enforcesFreeModelsOnlyByDefault() {
        assertTrue(
            ProviderCatalog.isModelVerifiedFree(
                AiProvider.OPENROUTER,
                "openrouter/free"
            )
        )
        assertTrue(
            ProviderCatalog.isModelVerifiedFree(
                AiProvider.OPENROUTER,
                "google/gemma-3-27b-it:free"
            )
        )
        assertFalse(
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
        assertFalse(
            ProviderCatalog.isModelVerifiedFree(
                AiProvider.OPENROUTER,
                "openrouter/auto"
            )
        )
        assertFalse(
            ProviderCatalog.isModelVerifiedFree(
                AiProvider.SAMBANOVA,
                "Meta-Llama-3.3-70B-Instruct"
            )
        )
        // Gemini (active docs/models Free Tier models; deprecated gemini-2.5-flash & unverified gemini-3.8-flash blocked)
        assertTrue(ProviderCatalog.isModelVerifiedFree(AiProvider.GEMINI, "gemini-3.5-flash-lite"))
        assertTrue(ProviderCatalog.isModelVerifiedFree(AiProvider.GEMINI, "gemini-4-hydrogen"))
        assertFalse(ProviderCatalog.isModelVerifiedFree(AiProvider.GEMINI, "gemini-3.8-flash"))
        assertFalse(ProviderCatalog.isModelVerifiedFree(AiProvider.GEMINI, "gemini-2.5-flash"))
        assertFalse(ProviderCatalog.isModelVerifiedFree(AiProvider.GEMINI, "gemini-2.5-pro"))
        assertTrue(
            ProviderCatalog.isModelVerifiedFree(
                AiProvider.CLOUDFLARE,
                "@cf/meta/llama-3.1-8b-instruct-fast"
            )
        )
        assertFalse(
            ProviderCatalog.isModelVerifiedFree(
                AiProvider.CLOUDFLARE,
                "@cf/meta/llama-3.1-8b-instruct"
            )
        )
    }

    @Test
    fun backendConfigStore_defaultsToRenderAndRejectsHttp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = BackendConfigStore(context)
        store.resetToDefaultBackendUrl()

        assertEquals("https://ai-council-4.onrender.com", store.getBackendUrl())

        store.clearBackendUrl()
        assertEquals("", store.getBackendUrl())

        assertFalse(BackendConfigStore.isValidHttpsUrl("http://ai-council-4.onrender.com"))
        assertFalse(BackendConfigStore.isValidHttpsUrl("not-a-url"))
        assertFalse(store.saveBackendUrl("http://insecure-backend.example.com"))
        assertEquals("", store.getBackendUrl())

        assertTrue(store.saveBackendUrl("https://ai-council-4.onrender.com/"))
        assertEquals("https://ai-council-4.onrender.com", store.getBackendUrl())

        store.resetToDefaultBackendUrl()
    }

    @Test
    fun apiClient_blocksUnverifiedPaidModelBeforeNetworkCall() = runBlocking {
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
    fun apiClient_blocksWhenNoHttpsBackendConfigured() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = BackendConfigStore(context)
        store.clearBackendUrl()
        val client = AiApiClient(store)

        val result = client.generateCompletion(
            provider = AiProvider.OPENROUTER,
            modelId = "openrouter/free",
            allowUnverifiedConfirmed = false,
            systemPrompt = "sys",
            userPrompt = "hello"
        )

        assertTrue(result is AiCallResult.Failure)
        val failure = result as AiCallResult.Failure
        assertEquals(QuotaStatus.UNAVAILABLE, failure.newQuotaStatus)
        store.resetToDefaultBackendUrl()
    }

    @Test
    fun settingsRepository_autoDisablesProvidersWithoutBackendOrServerSecret() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = BackendConfigStore(context)
        val repo = SettingsRepository(context, store)
        repo.clearAllSettingsAndBackend()

        val initialConfigs = repo.getProviderConfigsSnapshot()
        initialConfigs.forEach { cfg ->
            assertFalse(cfg.enabled)
            assertFalse(cfg.isEligibleToRun)
            assertEquals(KeySource.NONE, cfg.keySource)
            assertEquals(QuotaStatus.UNAVAILABLE, cfg.quotaStatus)
        }

        assertTrue(store.saveBackendUrl("https://ai-council-4.onrender.com"))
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
        store.resetToDefaultBackendUrl()
    }

    @Test
    fun apiClient_verifiesGetHealthBeforeProvidersStatusOnRenderHttpsUrl() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = BackendConfigStore(context)
        store.resetToDefaultBackendUrl()

        val calledUrls = mutableListOf<String>()
        val mockHttp = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val url = req.url.toString()
                calledUrls += "${req.method} $url"
                assertNull(req.header("Authorization"))
                assertNull(req.header("x-goog-api-key"))

                val bodyJson = when {
                    url.endsWith("/health") ->
                        """{"ok":true,"service":"ai-council-4-backend","status":"healthy"}"""
                    url.endsWith("/v1/providers/status") ->
                        """{"ok":true,"providers":{"openrouter":true,"gemini":false,"cloudflare":false,"sambanova":false}}"""
                    else -> """{"ok":false}"""
                }
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(bodyJson.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val client = AiApiClient(store, mockHttp)
        val result = client.fetchServerProviderStatus()

        assertTrue(result.success)
        assertTrue(result.healthOk)
        assertTrue(result.messageTh.contains("Connected"))
        assertEquals(
            listOf(
                "GET https://ai-council-4.onrender.com/health",
                "GET https://ai-council-4.onrender.com/v1/providers/status"
            ),
            calledUrls
        )
        assertEquals(true, result.availability[AiProvider.OPENROUTER])
        assertEquals(false, result.availability[AiProvider.GEMINI])
    }

    @Test
    fun apiClient_failsCleanlyWhenGetHealthFails() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = BackendConfigStore(context)
        store.resetToDefaultBackendUrl()

        val calledUrls = mutableListOf<String>()
        val mockHttp = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                calledUrls += "${req.method} ${req.url}"
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(503)
                    .message("Service Unavailable")
                    .body("""{"ok":false}""".toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val client = AiApiClient(store, mockHttp)
        val result = client.fetchServerProviderStatus()

        assertFalse(result.success)
        assertFalse(result.healthOk)
        assertEquals(listOf("GET https://ai-council-4.onrender.com/health"), calledUrls)
    }

    @Test
    fun orchestrator_forwardsQuestionToRenderBackendWithOpenRouterFreeModelAndZeroClientKeys() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = BackendConfigStore(context)
        store.resetToDefaultBackendUrl()
        val repo = SettingsRepository(context, store)
        repo.applyServerAvailability(
            mapOf(
                AiProvider.OPENROUTER to true,
                AiProvider.GEMINI to false,
                AiProvider.CLOUDFLARE to false,
                AiProvider.SAMBANOVA to false
            )
        )

        val generatePayloads = mutableListOf<JSONObject>()
        val mockHttp = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val url = req.url.toString()
                assertEquals("https://ai-council-4.onrender.com/v1/ai/generate", url)
                assertNull(req.header("Authorization"))
                assertNull(req.header("x-goog-api-key"))

                val sink = Buffer()
                req.body?.writeTo(sink)
                val reqJson = JSONObject(sink.readUtf8())
                generatePayloads += reqJson

                val responseJson = JSONObject().apply {
                    put("ok", true)
                    put("text", "คำตอบจำลองจาก Backend สำหรับโมเดล :free")
                    put("latencyMs", 120)
                }.toString()

                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(responseJson.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val client = AiApiClient(store, mockHttp)
        val orchestrator = CouncilOrchestrator(client, repo)
        val configs = repo.getProviderConfigsSnapshot()
        var lastPhase = CouncilPhase.IDLE

        val meeting = orchestrator.runCouncil(
            userQuestion = "เปรียบเทียบข้อดีข้อเสียของพลังงานแสงอาทิตย์",
            roundCount = 2,
            configs = configs,
            onPhaseChanged = { lastPhase = it },
            onPartialUpdate = {}
        )

        assertEquals(CouncilPhase.COMPLETED, lastPhase)
        assertEquals(1, meeting.phase1Outputs.size)
        assertFalse(meeting.phase1Outputs.first().isError)
        assertNotNull(meeting.consensus)
        assertEquals(AiProvider.OPENROUTER, meeting.consensus?.chairProvider)
        assertTrue(ProviderCatalog.isOpenRouterFreeSlug(meeting.consensus?.chairModelId.orEmpty()))
        assertTrue(generatePayloads.isNotEmpty())
        generatePayloads.forEach { payload ->
            assertEquals("openrouter", payload.getString("provider"))
            assertTrue(ProviderCatalog.isOpenRouterFreeSlug(payload.getString("model")))
        }

        repo.clearAllSettingsAndBackend()
        store.resetToDefaultBackendUrl()
    }

    @Test
    fun apiClient_handles401And404FromBackendAsUnavailableWithoutFallback() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = BackendConfigStore(context)
        store.resetToDefaultBackendUrl()

        val mockHttp401 = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(401)
                    .message("Unauthorized")
                    .body(
                        """{"ok":false,"quotaStatus":"UNAVAILABLE","message":"OpenRouter HTTP 401"}"""
                            .toResponseBody("application/json".toMediaType())
                    )
                    .build()
            }
            .build()

        val client401 = AiApiClient(store, mockHttp401)
        val res401 = client401.generateCompletion(
            provider = AiProvider.OPENROUTER,
            modelId = "openrouter/free",
            allowUnverifiedConfirmed = false,
            systemPrompt = "sys",
            userPrompt = "hello"
        )
        assertTrue(res401 is AiCallResult.Failure)
        assertEquals(QuotaStatus.UNAVAILABLE, (res401 as AiCallResult.Failure).newQuotaStatus)

        val mockHttp404 = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(404)
                    .message("Not Found")
                    .body(
                        """{"ok":false,"quotaStatus":"UNAVAILABLE","message":"openrouter HTTP 404"}"""
                            .toResponseBody("application/json".toMediaType())
                    )
                    .build()
            }
            .build()

        val client404 = AiApiClient(store, mockHttp404)
        val res404 = client404.generateCompletion(
            provider = AiProvider.OPENROUTER,
            modelId = "openrouter/free",
            allowUnverifiedConfirmed = false,
            systemPrompt = "sys",
            userPrompt = "hello"
        )
        assertTrue(res404 is AiCallResult.Failure)
        assertEquals(QuotaStatus.UNAVAILABLE, (res404 as AiCallResult.Failure).newQuotaStatus)

        val mockHttp429 = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(429)
                    .message("Too Many Requests")
                    .body(
                        """{"ok":false,"quotaStatus":"LIMIT_REACHED","message":"openrouter HTTP 429"}"""
                            .toResponseBody("application/json".toMediaType())
                    )
                    .build()
            }
            .build()

        val client429 = AiApiClient(store, mockHttp429)
        val res429 = client429.generateCompletion(
            provider = AiProvider.OPENROUTER,
            modelId = "openrouter/free",
            allowUnverifiedConfirmed = false,
            systemPrompt = "sys",
            userPrompt = "hello"
        )
        assertTrue(res429 is AiCallResult.Failure)
        assertEquals(QuotaStatus.LIMIT_REACHED, (res429 as AiCallResult.Failure).newQuotaStatus)
    }

    @Test
    fun settingsRepository_migratesDeprecatedOpenRouterModelToFreeRouter() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = BackendConfigStore(context)
        val repo = SettingsRepository(context, store)
        repo.clearAllSettingsAndBackend()
        store.resetToDefaultBackendUrl()

        repo.setSelectedModel(AiProvider.OPENROUTER, "meta-llama/llama-3.3-70b-instruct:free")
        repo.applyServerAvailability(
            mapOf(
                AiProvider.OPENROUTER to true,
                AiProvider.GEMINI to false,
                AiProvider.CLOUDFLARE to false,
                AiProvider.SAMBANOVA to false
            )
        )

        val orConfig = repo.getProviderConfigsSnapshot().first { it.provider == AiProvider.OPENROUTER }
        assertEquals("openrouter/free", orConfig.selectedModelId)
        assertTrue(orConfig.isEligibleToRun)

        repo.setSelectedModel(AiProvider.CLOUDFLARE, "@cf/meta/llama-3.1-8b-instruct")
        repo.applyServerAvailability(
            mapOf(
                AiProvider.OPENROUTER to false,
                AiProvider.GEMINI to false,
                AiProvider.CLOUDFLARE to true,
                AiProvider.SAMBANOVA to false
            )
        )
        val cfConfig = repo.getProviderConfigsSnapshot().first { it.provider == AiProvider.CLOUDFLARE }
        assertEquals("@cf/meta/llama-3.1-8b-instruct-fast", cfConfig.selectedModelId)
        assertTrue(cfConfig.isEligibleToRun)

        repo.clearAllSettingsAndBackend()
        store.resetToDefaultBackendUrl()
    }
}

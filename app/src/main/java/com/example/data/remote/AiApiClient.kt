package com.example.data.remote

import com.example.data.security.BackendConfigStore
import com.example.domain.model.AiProvider
import com.example.domain.model.ProviderCatalog
import com.example.domain.model.QuotaStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

sealed interface AiCallResult {
    data class Success(
        val text: String,
        val latencyMs: Long
    ) : AiCallResult

    data class Failure(
        val reasonTh: String,
        val newQuotaStatus: QuotaStatus? = null,
        val latencyMs: Long = 0L
    ) : AiCallResult
}

data class ConnectionTestResult(
    val success: Boolean,
    val messageTh: String,
    val detectedQuotaStatus: QuotaStatus
)

data class BackendSyncResult(
    val success: Boolean,
    val healthOk: Boolean = false,
    val availability: Map<AiProvider, Boolean>,
    val messageTh: String
)

/**
 * Routes 100% of AI requests through the user's Server-side HTTPS Backend Proxy.
 * Contains ZERO provider API keys and ZERO direct third-party AI endpoints.
 */
class AiApiClient(
    private val backendConfigStore: BackendConfigStore,
    private val okHttpClient: OkHttpClient = defaultOkHttpClient()
) {
    companion object {
        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(75, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .callTimeout(85, TimeUnit.SECONDS)
            .build()
    }

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun fetchServerProviderStatus(): BackendSyncResult = withContext(Dispatchers.IO) {
        val backendUrl = backendConfigStore.getBackendUrl()
        if (!BackendConfigStore.isValidHttpsUrl(backendUrl)) {
            return@withContext BackendSyncResult(
                success = false,
                healthOk = false,
                availability = emptyMap(),
                messageTh = "กรุณาระบุ URL ของ Backend ที่ขึ้นต้นด้วย https:// ก่อนเชื่อมต่อ"
            )
        }

        try {
            // Step 1: Verify GET /health first
            val healthRequest = Request.Builder()
                .url("$backendUrl/health")
                .get()
                .build()

            val healthPassed = okHttpClient.newCall(healthRequest).execute().use { healthRes ->
                if (!healthRes.isSuccessful) {
                    return@withContext BackendSyncResult(
                        success = false,
                        healthOk = false,
                        availability = emptyMap(),
                        messageTh = "Health Check (/health) ไม่ผ่าน HTTP ${healthRes.code}"
                    )
                }
                val healthBody = healthRes.body?.string().orEmpty()
                val healthJson = runCatching { JSONObject(healthBody) }.getOrNull()
                healthJson?.optBoolean("ok", false) == true
            }

            if (!healthPassed) {
                return@withContext BackendSyncResult(
                    success = false,
                    healthOk = false,
                    availability = emptyMap(),
                    messageTh = "Health Check (/health) ไม่ตอบกลับสถานะ ok=true"
                )
            }

            // Step 2: Fetch provider secret availability (boolean only, never keys)
            val request = Request.Builder()
                .url("$backendUrl/v1/providers/status")
                .get()
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext BackendSyncResult(
                        success = false,
                        healthOk = true,
                        availability = emptyMap(),
                        messageTh = "Backend /v1/providers/status ตอบกลับ HTTP ${response.code}"
                    )
                }
                val root = JSONObject(body)
                val providersObj = root.optJSONObject("providers") ?: JSONObject()
                val availability = AiProvider.entries.associateWith { p ->
                    providersObj.optBoolean(p.id, false)
                }
                val readyCount = availability.values.count { it }
                BackendSyncResult(
                    success = true,
                    healthOk = true,
                    availability = availability,
                    messageTh = "Connected (/health OK) • พร้อมใช้ $readyCount/4 Provider"
                )
            }
        } catch (e: SocketTimeoutException) {
            BackendSyncResult(
                success = false,
                healthOk = false,
                availability = emptyMap(),
                messageTh = "หมดเวลาเชื่อมต่อ HTTPS Backend (Timeout)"
            )
        } catch (e: IOException) {
            BackendSyncResult(
                success = false,
                healthOk = false,
                availability = emptyMap(),
                messageTh = "ไม่สามารถเชื่อมต่อ HTTPS Backend ได้ (${e.localizedMessage ?: "Network error"})"
            )
        } catch (e: Exception) {
            BackendSyncResult(
                success = false,
                healthOk = false,
                availability = emptyMap(),
                messageTh = "ข้อมูลสถานะจาก Backend ไม่ถูกต้อง"
            )
        }
    }

    suspend fun testConnection(provider: AiProvider): ConnectionTestResult = withContext(Dispatchers.IO) {
        val backendUrl = backendConfigStore.getBackendUrl()
        if (!BackendConfigStore.isValidHttpsUrl(backendUrl)) {
            return@withContext ConnectionTestResult(
                success = false,
                messageTh = "ยังไม่ได้เชื่อมต่อ HTTPS Backend Proxy",
                detectedQuotaStatus = QuotaStatus.UNAVAILABLE
            )
        }

        try {
            val payload = JSONObject().apply {
                put("provider", provider.id)
            }
            val request = Request.Builder()
                .url("$backendUrl/v1/ai/test")
                .addHeader("Content-Type", "application/json")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                val json = runCatching { JSONObject(rawBody) }.getOrNull()
                val ok = response.isSuccessful && (json?.optBoolean("ok", false) == true)
                val statusStr = json?.optString("quotaStatus").orEmpty()
                val msg = json?.optString("message").orEmpty()
                    .ifBlank { "HTTP ${response.code}" }

                val quota = when (statusStr) {
                    "FREE" -> QuotaStatus.FREE
                    "LIMIT_REACHED" -> QuotaStatus.LIMIT_REACHED
                    "PAID_BLOCKED" -> QuotaStatus.PAID_BLOCKED
                    else -> if (ok) QuotaStatus.FREE else QuotaStatus.UNAVAILABLE
                }

                ConnectionTestResult(
                    success = ok,
                    messageTh = msg,
                    detectedQuotaStatus = quota
                )
            }
        } catch (e: SocketTimeoutException) {
            ConnectionTestResult(
                success = false,
                messageTh = "หมดเวลาทดสอบผ่าน Backend (Timeout)",
                detectedQuotaStatus = QuotaStatus.UNAVAILABLE
            )
        } catch (e: IOException) {
            ConnectionTestResult(
                success = false,
                messageTh = "เชื่อมต่อ HTTPS Backend ไม่สำเร็จ",
                detectedQuotaStatus = QuotaStatus.UNAVAILABLE
            )
        }
    }

    suspend fun generateCompletion(
        provider: AiProvider,
        modelId: String,
        allowUnverifiedConfirmed: Boolean,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int = 900
    ): AiCallResult = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()

        // Client-side defense-in-depth cost guardrail before calling backend
        val isVerifiedFree = ProviderCatalog.isModelVerifiedFree(provider, modelId)
        if (provider == AiProvider.OPENROUTER && !ProviderCatalog.isOpenRouterFreeSlug(modelId)) {
            return@withContext AiCallResult.Failure(
                reasonTh = "บล็อก OpenRouter: อนุญาตเฉพาะโมเดล openrouter/free หรือลงท้ายด้วย :free เท่านั้น",
                newQuotaStatus = QuotaStatus.PAID_BLOCKED
            )
        }
        if (!isVerifiedFree && !allowUnverifiedConfirmed) {
            return@withContext AiCallResult.Failure(
                reasonTh = "บล็อกการเรียกใช้งาน: โมเดล $modelId ยังไม่ยืนยันว่าฟรี",
                newQuotaStatus = QuotaStatus.PAID_BLOCKED
            )
        }

        val backendUrl = backendConfigStore.getBackendUrl()
        if (!BackendConfigStore.isValidHttpsUrl(backendUrl)) {
            return@withContext AiCallResult.Failure(
                reasonTh = "ยังไม่ได้ตั้งค่า HTTPS Backend Proxy (APK ไม่เก็บ API Key ไว้ในเครื่อง)",
                newQuotaStatus = QuotaStatus.UNAVAILABLE
            )
        }

        try {
            val payload = JSONObject().apply {
                put("provider", provider.id)
                put("model", modelId.trim())
                put("systemPrompt", systemPrompt)
                put("userPrompt", userPrompt)
                put("maxTokens", maxTokens)
            }

            val request = Request.Builder()
                .url("$backendUrl/v1/ai/generate")
                .addHeader("Content-Type", "application/json")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                val elapsed = System.currentTimeMillis() - startMs
                val rawBody = response.body?.string().orEmpty()
                val json = runCatching { JSONObject(rawBody) }.getOrNull()

                if (!response.isSuccessful || json?.optBoolean("ok", false) != true) {
                    val serverMsg = json?.optString("message").orEmpty()
                    val statusStr = json?.optString("quotaStatus").orEmpty()
                    val mappedQuota = when {
                        response.code == 429 || statusStr == "LIMIT_REACHED" -> QuotaStatus.LIMIT_REACHED
                        response.code == 402 || response.code == 403 || statusStr == "PAID_BLOCKED" -> QuotaStatus.PAID_BLOCKED
                        response.code == 503 || response.code == 404 || response.code == 401 || statusStr == "UNAVAILABLE" -> QuotaStatus.UNAVAILABLE
                        else -> null
                    }
                    return@withContext AiCallResult.Failure(
                        reasonTh = serverMsg.ifBlank { "Backend Error HTTP ${response.code}" },
                        newQuotaStatus = mappedQuota,
                        latencyMs = elapsed
                    )
                }

                val text = json.optString("text", "").trim()
                if (text.isEmpty()) {
                    AiCallResult.Failure(
                        reasonTh = "Backend คืนค่าคำตอบว่างจาก ${provider.shortName}",
                        latencyMs = elapsed
                    )
                } else {
                    AiCallResult.Success(text = text, latencyMs = elapsed)
                }
            }
        } catch (e: SocketTimeoutException) {
            AiCallResult.Failure(
                reasonTh = "หมดเวลาเชื่อมต่อ Backend (Timeout) — กรุณาลองใหม่",
                latencyMs = System.currentTimeMillis() - startMs
            )
        } catch (e: IOException) {
            AiCallResult.Failure(
                reasonTh = "เชื่อมต่อ HTTPS Backend ไม่สำเร็จ: เครือข่ายขัดข้อง",
                latencyMs = System.currentTimeMillis() - startMs
            )
        } catch (e: Exception) {
            AiCallResult.Failure(
                reasonTh = "ข้อผิดพลาดจาก Backend: ${e.localizedMessage ?: "ไม่ทราบสาเหตุ"}",
                latencyMs = System.currentTimeMillis() - startMs
            )
        }
    }
}

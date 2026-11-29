package com.example.domain.model

import androidx.compose.ui.graphics.Color
import com.example.ui.theme.CloudflareAccent
import com.example.ui.theme.GeminiAccent
import com.example.ui.theme.OpenRouterAccent
import com.example.ui.theme.SambaNovaAccent

enum class AiProvider(
    val id: String,
    val displayName: String,
    val shortName: String,
    val roleTitle: String,
    val accentColor: Color,
    val freeTierSummary: String,
    val isOptional: Boolean = false
) {
    OPENROUTER(
        id = "openrouter",
        displayName = "OpenRouter (หลัก)",
        shortName = "OpenRouter",
        roleTitle = "สมาชิกหลัก (Free Endpoint :free)",
        accentColor = OpenRouterAccent,
        freeTierSummary = "เฉพาะโมเดล :free เท่านั้น • Key อยู่บน Server เท่านั้น"
    ),
    GEMINI(
        id = "gemini",
        displayName = "Google Gemini",
        shortName = "Gemini",
        roleTitle = "หัวหน้าทีม & สรุปมติ",
        accentColor = GeminiAccent,
        freeTierSummary = "Google AI Studio Free Tier • Key อยู่บน Server เท่านั้น",
        isOptional = true
    ),
    CLOUDFLARE(
        id = "cloudflare",
        displayName = "Cloudflare Workers AI",
        shortName = "Cloudflare",
        roleTitle = "Edge AI (Free Tier)",
        accentColor = CloudflareAccent,
        freeTierSummary = "Workers AI Free Tier (10,000 Neurons/วัน) • Optional",
        isOptional = true
    ),
    SAMBANOVA(
        id = "sambanova",
        displayName = "SambaNova Cloud (Optional)",
        shortName = "SambaNova",
        roleTitle = "ผู้ตรวจตรรกะ (Optional)",
        accentColor = SambaNovaAccent,
        freeTierSummary = "Optional • ใช้เมื่อมี Secret บน Server และเชื่อมสำเร็จ",
        isOptional = true
    )
}

data class ModelOption(
    val id: String,
    val label: String,
    val isVerifiedFree: Boolean,
    val note: String
)

object ProviderCatalog {
    val modelsByProvider: Map<AiProvider, List<ModelOption>> = mapOf(
        AiProvider.OPENROUTER to listOf(
            ModelOption(
                id = "openrouter/free",
                label = "openrouter/free (Auto Free $0)",
                isVerifiedFree = true,
                note = "Free Models Router ($0 เท่านั้น) — Backend ตรวจราคา $0 จริงและสลับรุ่นฟรีให้อัตโนมัติ"
            ),
            ModelOption(
                id = "google/gemma-3-27b-it:free",
                label = "gemma-3-27b-it:free",
                isVerifiedFree = true,
                note = "Free endpoint (:free) รองรับภาษาไทยดี"
            ),
            ModelOption(
                id = "deepseek/deepseek-r1-0528:free",
                label = "deepseek-r1-0528:free",
                isVerifiedFree = true,
                note = "Free endpoint (:free) เด่นด้านวิเคราะห์เหตุผล"
            ),
            ModelOption(
                id = "mistralai/mistral-small-3.1-24b-instruct:free",
                label = "mistral-small-3.1-24b-instruct:free",
                isVerifiedFree = true,
                note = "Free endpoint (:free) เบาและรวดเร็ว"
            ),
            ModelOption(
                id = "openai/gpt-4o-mini",
                label = "openai/gpt-4o-mini (Paid)",
                isVerifiedFree = false,
                note = "เสียค่าใช้จ่าย! ถูกบล็อกทั้งฝั่ง App และ Server"
            )
        ),
        AiProvider.GEMINI to listOf(
            ModelOption(
                id = "gemini-3.5-flash-lite",
                label = "gemini-3.5-flash-lite",
                isVerifiedFree = true,
                note = "ฟรีใน Google AI Studio Free Tier (แนะนำ — เร็วและโควตาสูง)"
            ),
            ModelOption(
                id = "gemini-4-hydrogen",
                label = "gemini-4-hydrogen",
                isVerifiedFree = true,
                note = "ฟรีใน Google AI Studio Free Tier (สมดุลและแม่นยำ)"
            ),
            ModelOption(
                id = "gemini-3-flash-preview",
                label = "gemini-3-flash-preview",
                isVerifiedFree = true,
                note = "ฟรีใน Google AI Studio Free Tier"
            ),
            ModelOption(
                id = "gemini-2.5-flash-lite",
                label = "gemini-2.5-flash-lite",
                isVerifiedFree = true,
                note = "Free Tier รุ่นประหยัด (สำหรับโปรเจกต์ที่รองรับ)"
            ),
            ModelOption(
                id = "gemini-2.5-pro",
                label = "gemini-2.5-pro",
                isVerifiedFree = false,
                note = "โควตาฟรีจำกัดมากหรืออาจมีค่าใช้จ่าย — ถูกปิดไว้เป็นค่าเริ่มต้น"
            )
        ),
        AiProvider.CLOUDFLARE to listOf(
            ModelOption(
                id = "@cf/meta/llama-3.1-8b-instruct-fast",
                label = "@cf/meta/llama-3.1-8b-instruct-fast",
                isVerifiedFree = true,
                note = "ใช้ Neurons ต่ำสุดใน Workers AI Free Tier (แนะนำ — Active)"
            ),
            ModelOption(
                id = "@cf/google/gemma-4-26b-a4b-it",
                label = "@cf/google/gemma-4-26b-a4b-it",
                isVerifiedFree = true,
                note = "Workers AI Free Tier (Gemma 4 MoE) รองรับภาษาไทยได้ดี"
            ),
            ModelOption(
                id = "@cf/mistralai/mistral-small-3.1-24b-instruct",
                label = "@cf/mistralai/mistral-small-3.1-24b-instruct",
                isVerifiedFree = true,
                note = "Workers AI Free Tier เหมาะกับงานวิเคราะห์เหตุผล"
            ),
            ModelOption(
                id = "@cf/meta/llama-3.3-70b-instruct-fp8-fast",
                label = "@cf/meta/llama-3.3-70b-instruct-fp8-fast",
                isVerifiedFree = true,
                note = "Workers AI Free Tier (โมเดลใหญ่ ใช้ Neurons ต่อครั้งมากขึ้น)"
            )
        ),
        AiProvider.SAMBANOVA to listOf(
            ModelOption(
                id = "Meta-Llama-3.3-70B-Instruct",
                label = "Meta-Llama-3.3-70B-Instruct",
                isVerifiedFree = false,
                note = "Optional • ใช้ Free quota บน Server (ต้องยืนยันว่าฟรี)"
            ),
            ModelOption(
                id = "DeepSeek-R1-Distill-Llama-70B",
                label = "DeepSeek-R1-Distill-Llama-70B",
                isVerifiedFree = false,
                note = "Optional • โควตาขึ้นกับบัญชีบน Server — ต้องยืนยันก่อนใช้"
            ),
            ModelOption(
                id = "Meta-Llama-3.1-8B-Instruct",
                label = "Meta-Llama-3.1-8B-Instruct",
                isVerifiedFree = false,
                note = "Optional • โมเดลเบาสำหรับ SambaNova Free Tier"
            )
        )
    )

    fun defaultModelFor(provider: AiProvider): ModelOption =
        modelsByProvider.getValue(provider).first()

    fun isOpenRouterFreeSlug(modelId: String): Boolean {
        val trimmed = modelId.trim()
        if (trimmed.isEmpty() || trimmed.contains("..") || trimmed.any { it.isWhitespace() }) {
            return false
        }
        return trimmed == "openrouter/free" || trimmed.endsWith(":free")
    }

    fun isModelVerifiedFree(provider: AiProvider, modelId: String): Boolean {
        val trimmed = modelId.trim()
        if (trimmed.isEmpty()) return false
        if (provider == AiProvider.OPENROUTER && !isOpenRouterFreeSlug(trimmed)) {
            return false
        }
        return modelsByProvider[provider]?.any { it.id == trimmed && it.isVerifiedFree } == true
    }

    fun findModelOption(provider: AiProvider, modelId: String): ModelOption {
        val trimmed = modelId.trim()
        return modelsByProvider[provider]?.firstOrNull { it.id == trimmed }
            ?: ModelOption(
                id = trimmed,
                label = trimmed,
                isVerifiedFree = provider == AiProvider.OPENROUTER && isOpenRouterFreeSlug(trimmed),
                note = if (provider == AiProvider.OPENROUTER && isOpenRouterFreeSlug(trimmed)) {
                    "โมเดลกำหนดเองแบบ Free ($0) — ตรวจสอบจาก OpenRouter API ก่อนเรียกจริง"
                } else {
                    "โมเดลกำหนดเอง — ยังไม่ยืนยันว่าฟรี (ปิดไว้เป็นค่าเริ่มต้น)"
                }
            )
    }
}

enum class QuotaStatus(val labelTh: String) {
    FREE("Free"),
    UNAVAILABLE("Unavailable"),
    LIMIT_REACHED("Limit reached"),
    PAID_BLOCKED("Paid Blocked")
}

enum class KeySource(val labelTh: String) {
    NONE("ยังไม่เชื่อมต่อ Backend"),
    SERVER_SECRET("Server Secret (HTTPS)"),
    SERVER_UNCONFIGURED("ไม่มี Secret บน Server")
}

enum class ConnectionTestState {
    IDLE,
    TESTING,
    SUCCESS,
    FAILED
}

data class ProviderUiConfig(
    val provider: AiProvider,
    val enabled: Boolean,
    val selectedModelId: String,
    val customModelConfirmedFree: Boolean,
    val quotaStatus: QuotaStatus,
    val keySource: KeySource,
    val serverStatusLabel: String,
    val statusDetail: String = "",
    val connectionTestState: ConnectionTestState = ConnectionTestState.IDLE,
    val connectionTestMessage: String = ""
) {
    val isModelVerifiedFree: Boolean
        get() = ProviderCatalog.isModelVerifiedFree(provider, selectedModelId)

    val isEligibleToRun: Boolean
        get() = enabled &&
            keySource == KeySource.SERVER_SECRET &&
            quotaStatus == QuotaStatus.FREE &&
            (provider != AiProvider.OPENROUTER || ProviderCatalog.isOpenRouterFreeSlug(selectedModelId)) &&
            (isModelVerifiedFree || customModelConfirmedFree)
}

enum class CouncilPhase(val labelTh: String, val stepIndex: Int) {
    IDLE("พร้อมประชุม", 0),
    PHASE_1_THINKING("กำลังวิเคราะห์อิสระ (Phase 1)", 1),
    PHASE_2_READING("กำลังอ่านความเห็นทีม (Phase 2)", 2),
    PHASE_2_DEBATING("กำลังโต้แย้งและตรวจสอบ (Phase 2)", 3),
    PHASE_3_CONSENSUS("กำลังสรุปผลมติสภา (Phase 3)", 4),
    COMPLETED("สรุปผลการประชุมเสร็จสิ้น", 5),
    STOPPED("หยุดการประชุมโดยผู้ใช้", 0),
    ERROR("เกิดข้อผิดพลาดระหว่างประชุม", 0)
}

data class MemberRoundOutput(
    val provider: AiProvider,
    val modelId: String,
    val roundLabel: String,
    val phaseNumber: Int,
    val content: String,
    val isError: Boolean = false,
    val errorReason: String? = null,
    val latencyMs: Long = 0L
)

data class ConsensusOutput(
    val chairProvider: AiProvider,
    val chairModelId: String,
    val fallbackNotice: String? = null,
    val content: String,
    val participatingProviders: List<AiProvider>,
    val unavailableProviders: List<Pair<AiProvider, String>>
)

data class CouncilMeetingResult(
    val sessionId: Long = 0L,
    val prompt: String,
    val roundCount: Int,
    val phase1Outputs: List<MemberRoundOutput> = emptyList(),
    val phase2Outputs: List<MemberRoundOutput> = emptyList(),
    val consensus: ConsensusOutput? = null,
    val notices: List<String> = emptyList(),
    val createdAtMillis: Long = System.currentTimeMillis()
)

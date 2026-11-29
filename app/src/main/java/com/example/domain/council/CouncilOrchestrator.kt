package com.example.domain.council

import com.example.data.local.SettingsRepository
import com.example.data.remote.AiApiClient
import com.example.data.remote.AiCallResult
import com.example.domain.model.AiProvider
import com.example.domain.model.ConsensusOutput
import com.example.domain.model.CouncilMeetingResult
import com.example.domain.model.CouncilPhase
import com.example.domain.model.MemberRoundOutput
import com.example.domain.model.ProviderUiConfig
import com.example.domain.model.QuotaStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

class CouncilOrchestrator(
    private val apiClient: AiApiClient,
    private val settingsRepository: SettingsRepository
) {
    companion object {
        private const val CONTEXT_CHAR_LIMIT_PER_MEMBER = 1100
        private const val PHASE_TIMEOUT_MS = 90_000L
    }

    suspend fun runCouncil(
        userQuestion: String,
        roundCount: Int,
        configs: List<ProviderUiConfig>,
        onPhaseChanged: (CouncilPhase) -> Unit,
        onPartialUpdate: (CouncilMeetingResult) -> Unit
    ): CouncilMeetingResult {
        val clampedRounds = roundCount.coerceIn(1, 3)
        val notices = mutableListOf<String>()

        val eligibleConfigs = configs.filter { it.isEligibleToRun }
        val skippedConfigs = configs.filterNot { it.isEligibleToRun }

        skippedConfigs.forEach { cfg ->
            val reason = when {
                !cfg.enabled -> "ปิดใช้งานอยู่"
                cfg.quotaStatus == QuotaStatus.LIMIT_REACHED -> "โควตาฟรีเต็มแล้ว"
                cfg.quotaStatus == QuotaStatus.PAID_BLOCKED -> "ปิดอัตโนมัติ (โมเดลไม่ยืนยันว่าฟรี)"
                else -> "ยังไม่ตั้งค่า Secret บน Backend หรือไม่พร้อมใช้งาน"
            }
            notices += "${cfg.provider.shortName}: ไม่ได้เข้าร่วม ($reason)"
        }

        if (eligibleConfigs.isEmpty()) {
            onPhaseChanged(CouncilPhase.ERROR)
            return CouncilMeetingResult(
                prompt = userQuestion,
                roundCount = clampedRounds,
                notices = listOf("ไม่มี AI ที่พร้อมใช้งาน กรุณาตรวจสอบ HTTPS Backend และเลือกโมเดลฟรี (:free) ในหน้าตั้งค่า") + notices
            )
        }

        var currentResult = CouncilMeetingResult(
            prompt = userQuestion,
            roundCount = clampedRounds,
            notices = notices.toList()
        )
        onPartialUpdate(currentResult)

        // =========================================================================
        // PHASE 1 — INDEPENDENT THINKING (Parallel, isolated)
        // =========================================================================
        onPhaseChanged(CouncilPhase.PHASE_1_THINKING)
        val phase1Outputs = withTimeout(PHASE_TIMEOUT_MS) {
            coroutineScope {
                eligibleConfigs.map { cfg ->
                    async {
                        val result = apiClient.generateCompletion(
                            provider = cfg.provider,
                            modelId = cfg.selectedModelId,
                            allowUnverifiedConfirmed = cfg.customModelConfirmedFree,
                            systemPrompt = buildPhase1SystemPrompt(cfg.provider),
                            userPrompt = "คำถามจากผู้ใช้:\n$userQuestion",
                            maxTokens = 850
                        )
                        handleApiOutcome(cfg, phaseNumber = 1, roundLabel = "Phase 1 — วิเคราะห์อิสระ", result)
                    }
                }.awaitAll()
            }
        }

        currentResult = currentResult.copy(phase1Outputs = phase1Outputs)
        onPartialUpdate(currentResult)

        val successfulPhase1 = phase1Outputs.filter { !it.isError }
        if (successfulPhase1.isEmpty()) {
            onPhaseChanged(CouncilPhase.ERROR)
            return currentResult.copy(
                notices = currentResult.notices + "สมาชิก AI ทั้งหมดไม่สามารถตอบกลับได้ใน Phase 1"
            )
        }

        // =========================================================================
        // PHASE 2 — COUNCIL REVIEW (1 round for 2-round mode, 2 rounds for 3-round mode)
        // =========================================================================
        val allPhase2Outputs = mutableListOf<MemberRoundOutput>()
        val reviewIterations = when (clampedRounds) {
            1 -> 0
            2 -> 1
            else -> 2
        }

        val activeConfigsAfterP1 = eligibleConfigs.filter { cfg ->
            successfulPhase1.any { it.provider == cfg.provider }
        }

        if (reviewIterations > 0 && activeConfigsAfterP1.size >= 2) {
            var latestPeerSnapshot = successfulPhase1
            for (reviewRound in 1..reviewIterations) {
                onPhaseChanged(CouncilPhase.PHASE_2_READING)
                val peerSummaryBlock = buildCompactPeerDigest(latestPeerSnapshot)

                onPhaseChanged(CouncilPhase.PHASE_2_DEBATING)
                val roundLabel = if (reviewIterations == 1) {
                    "Phase 2 — ตรวจสอบและโต้แย้ง"
                } else {
                    "Phase 2 (รอบโต้แย้ง $reviewRound/$reviewIterations)"
                }

                val currentRoundOutputs = withTimeout(PHASE_TIMEOUT_MS) {
                    coroutineScope {
                        activeConfigsAfterP1.map { cfg ->
                            async {
                                val ownPrev = latestPeerSnapshot.firstOrNull { it.provider == cfg.provider }?.content
                                    ?.take(700).orEmpty()
                                val reviewPrompt = buildPhase2UserPrompt(
                                    userQuestion = userQuestion,
                                    ownPrevious = ownPrev,
                                    peerDigest = peerSummaryBlock,
                                    reviewRound = reviewRound
                                )
                                val result = apiClient.generateCompletion(
                                    provider = cfg.provider,
                                    modelId = cfg.selectedModelId,
                                    allowUnverifiedConfirmed = cfg.customModelConfirmedFree,
                                    systemPrompt = buildPhase2SystemPrompt(cfg.provider),
                                    userPrompt = reviewPrompt,
                                    maxTokens = 750
                                )
                                handleApiOutcome(cfg, phaseNumber = 2, roundLabel = roundLabel, result)
                            }
                        }.awaitAll()
                    }
                }

                allPhase2Outputs += currentRoundOutputs
                currentResult = currentResult.copy(phase2Outputs = allPhase2Outputs.toList())
                onPartialUpdate(currentResult)

                val roundSuccesses = currentRoundOutputs.filter { !it.isError }
                if (roundSuccesses.isNotEmpty()) {
                    latestPeerSnapshot = roundSuccesses
                }
            }
        } else if (reviewIterations > 0 && activeConfigsAfterP1.size < 2) {
            currentResult = currentResult.copy(
                notices = currentResult.notices + "มี AI ตอบได้เพียง 1 ตัว จึงข้าม Phase 2 ไปยังการสรุปผล"
            )
            onPartialUpdate(currentResult)
        }

        // =========================================================================
        // PHASE 3 — FINAL CONSENSUS (Gemini leads; fallback to remaining active member)
        // =========================================================================
        onPhaseChanged(CouncilPhase.PHASE_3_CONSENSUS)

        val latestConfigs = settingsRepository.getProviderConfigsSnapshot()
        val workingProviders = (phase1Outputs + allPhase2Outputs)
            .filter { !it.isError }
            .map { it.provider }
            .distinct()

        val geminiEligible = latestConfigs.firstOrNull {
            it.provider == AiProvider.GEMINI && it.isEligibleToRun && AiProvider.GEMINI in workingProviders
        }

        val chairConfig = geminiEligible
            ?: latestConfigs.firstOrNull {
                it.provider == AiProvider.OPENROUTER && it.isEligibleToRun && AiProvider.OPENROUTER in workingProviders
            }
            ?: latestConfigs.firstOrNull {
                it.isEligibleToRun && it.provider in workingProviders
            }
            ?: latestConfigs.firstOrNull { it.isEligibleToRun }

        if (chairConfig == null) {
            onPhaseChanged(CouncilPhase.ERROR)
            return currentResult.copy(
                notices = currentResult.notices + "ไม่มีสมาชิกที่เหลือโควตาฟรีสำหรับสรุปมติใน Phase 3"
            )
        }

        val fallbackNotice = if (chairConfig.provider != AiProvider.GEMINI) {
            "ใช้ ${chairConfig.provider.shortName} (${chairConfig.selectedModelId}) สรุปมติหลักแทน Gemini ที่ปิดใช้งานอยู่"
        } else {
            null
        }

        val failedList = (phase1Outputs + allPhase2Outputs)
            .filter { it.isError }
            .distinctBy { it.provider }
            .map { it.provider to (it.errorReason ?: "ไม่สามารถตอบได้") }

        val consensusPrompt = buildPhase3UserPrompt(
            userQuestion = userQuestion,
            phase1 = phase1Outputs,
            phase2 = allPhase2Outputs
        )

        val consensusCall = withTimeout(PHASE_TIMEOUT_MS) {
            apiClient.generateCompletion(
                provider = chairConfig.provider,
                modelId = chairConfig.selectedModelId,
                allowUnverifiedConfirmed = chairConfig.customModelConfirmedFree,
                systemPrompt = buildPhase3SystemPrompt(chairConfig.provider),
                userPrompt = consensusPrompt,
                maxTokens = 1100
            )
        }

        val consensusOutput = when (consensusCall) {
            is AiCallResult.Success -> ConsensusOutput(
                chairProvider = chairConfig.provider,
                chairModelId = chairConfig.selectedModelId,
                fallbackNotice = fallbackNotice,
                content = consensusCall.text,
                participatingProviders = workingProviders,
                unavailableProviders = failedList
            )
            is AiCallResult.Failure -> {
                if (consensusCall.newQuotaStatus != null) {
                    settingsRepository.updateQuotaStatus(
                        chairConfig.provider,
                        consensusCall.newQuotaStatus,
                        consensusCall.reasonTh
                    )
                }
                // Try another active member if Gemini failed right at Phase 3
                val backupChair = latestConfigs.firstOrNull {
                    it.provider != chairConfig.provider && it.isEligibleToRun && it.provider in workingProviders
                }
                if (backupChair != null) {
                    val backupNotice = "${chairConfig.provider.shortName} ล้มเหลวใน Phase 3 (${consensusCall.reasonTh}) — ให้ ${backupChair.provider.shortName} สรุปแทน"
                    val retryCall = apiClient.generateCompletion(
                        provider = backupChair.provider,
                        modelId = backupChair.selectedModelId,
                        allowUnverifiedConfirmed = backupChair.customModelConfirmedFree,
                        systemPrompt = buildPhase3SystemPrompt(backupChair.provider),
                        userPrompt = consensusPrompt,
                        maxTokens = 1100
                    )
                    when (retryCall) {
                        is AiCallResult.Success -> ConsensusOutput(
                            chairProvider = backupChair.provider,
                            chairModelId = backupChair.selectedModelId,
                            fallbackNotice = backupNotice,
                            content = retryCall.text,
                            participatingProviders = workingProviders,
                            unavailableProviders = failedList + (chairConfig.provider to consensusCall.reasonTh)
                        )
                        is AiCallResult.Failure -> null
                    }
                } else {
                    null
                }
            }
        }

        val finalResult = currentResult.copy(
            consensus = consensusOutput,
            notices = if (consensusOutput == null) {
                currentResult.notices + "ไม่สามารถสรุป Final Consensus ได้เนื่องจากหัวหน้าทีมเกิดข้อผิดพลาด"
            } else {
                currentResult.notices
            }
        )
        onPhaseChanged(if (consensusOutput != null) CouncilPhase.COMPLETED else CouncilPhase.ERROR)
        onPartialUpdate(finalResult)
        return finalResult
    }

    private suspend fun handleApiOutcome(
        cfg: ProviderUiConfig,
        phaseNumber: Int,
        roundLabel: String,
        result: AiCallResult
    ): MemberRoundOutput {
        return when (result) {
            is AiCallResult.Success -> MemberRoundOutput(
                provider = cfg.provider,
                modelId = cfg.selectedModelId,
                roundLabel = roundLabel,
                phaseNumber = phaseNumber,
                content = result.text,
                latencyMs = result.latencyMs
            )
            is AiCallResult.Failure -> {
                if (result.newQuotaStatus != null) {
                    settingsRepository.updateQuotaStatus(
                        cfg.provider,
                        result.newQuotaStatus,
                        result.reasonTh
                    )
                }
                MemberRoundOutput(
                    provider = cfg.provider,
                    modelId = cfg.selectedModelId,
                    roundLabel = roundLabel,
                    phaseNumber = phaseNumber,
                    content = "",
                    isError = true,
                    errorReason = result.reasonTh,
                    latencyMs = result.latencyMs
                )
            }
        }
    }

    private fun buildPhase1SystemPrompt(provider: AiProvider): String = """
คุณคือสมาชิกสภา AI (${provider.displayName}) ในทีม "AI Council 4"
นี่คือ PHASE 1 — INDEPENDENT THINKING (วิเคราะห์อิสระ ห้ามเดาคำตอบของสมาชิกอื่น)
ตอบเป็นภาษาไทยที่ชัดเจน กระชับ และเป็นระบบ โดยต้องมีหัวข้อต่อไปนี้ครบถ้วน:
1. คำตอบหลัก
2. เหตุผล
3. ข้อดี
4. ข้อเสีย
5. ความเสี่ยง
6. ระดับความมั่นใจ (ระบุเป็น % พร้อมเหตุผลสั้นๆ)
""".trimIndent()

    private fun buildPhase2SystemPrompt(provider: AiProvider): String = """
คุณคือสมาชิกสภา AI (${provider.displayName}) ใน PHASE 2 — COUNCIL REVIEW
กติกาสำคัญ: ห้ามเห็นด้วยกับทุกอย่างโดยไม่มีเหตุผล!
จงวิพากษ์อย่างสร้างสรรค์และตรงไปตรงมาเป็นภาษาไทย โดยต้องครอบคลุม:
1. จุดผิดพลาดหรือช่องโหว่ของคำตอบทีม
2. การตรวจตรรกะ (จุดไหนไม่สมเหตุสมผล)
3. สิ่งที่สมาชิกอื่นตกหล่น
4. ข้อโต้แย้งต่อข้อเสนอของสมาชิกอื่น
5. วิธีหรือข้อเสนอแนะที่ดีกว่า
""".trimIndent()

    private fun buildPhase2UserPrompt(
        userQuestion: String,
        ownPrevious: String,
        peerDigest: String,
        reviewRound: Int
    ): String = """
คำถามตั้งต้น:
${userQuestion.take(800)}

คำตอบก่อนหน้าของคุณ (สรุปย่อ):
$ownPrevious

ความเห็นของสมาชิกสภาคนอื่น (รอบตรวจ $reviewRound):
$peerDigest

โปรดตรวจสอบ โต้แย้ง และเสนอทางเลือกที่ดีกว่าตามกติกา Phase 2
""".trimIndent()

    private fun buildPhase3SystemPrompt(chair: AiProvider): String = """
คุณคือหัวหน้าทีมสภา AI (${chair.displayName}) ใน PHASE 3 — FINAL CONSENSUS
หน้าที่ของคุณคือสังเคราะห์คำตอบ Phase 1 และข้อโต้แย้ง Phase 2 ของสมาชิกทั้งหมดอย่างเป็นกลางและแม่นยำ
ต้องตอบเป็นภาษาไทยและจัดโครงสร้างเป็น 6 หัวข้อนี้เท่านั้น:
1. ข้อสรุป
2. ความเห็นที่ AI ทั้งทีมเห็นตรงกัน
3. ประเด็นที่ยังมีความเห็นต่าง
4. ข้อเสนอแนะที่ดีที่สุด
5. ความเสี่ยง
6. สิ่งที่ควรทำต่อ
""".trimIndent()

    private fun buildPhase3UserPrompt(
        userQuestion: String,
        phase1: List<MemberRoundOutput>,
        phase2: List<MemberRoundOutput>
    ): String {
        val p1Digest = buildCompactPeerDigest(phase1.filter { !it.isError })
        val p2Digest = if (phase2.any { !it.isError }) {
            buildCompactPeerDigest(phase2.filter { !it.isError })
        } else {
            "(ไม่มีรอบโต้แย้ง Phase 2)"
        }
        return """
คำถามจากผู้ใช้:
${userQuestion.take(900)}

=== สรุปผล Phase 1 (Independent Thinking) ===
$p1Digest

=== สรุปผล Phase 2 (Council Review & Debate) ===
$p2Digest

โปรดสรุปมติสุดท้ายของสภา AI 4 ให้ครบทั้ง 6 หัวข้อ
""".trimIndent()
    }

    private fun buildCompactPeerDigest(outputs: List<MemberRoundOutput>): String {
        return outputs.joinToString("\n\n") { out ->
            val trimmed = out.content.take(CONTEXT_CHAR_LIMIT_PER_MEMBER)
            "[${out.provider.shortName} | ${out.modelId}]\n$trimmed"
        }
    }

    fun serializeMeetingResult(result: CouncilMeetingResult): String {
        val root = JSONObject()
        root.put("phase1", JSONArray().apply {
            result.phase1Outputs.forEach { put(serializeMemberOutput(it)) }
        })
        root.put("phase2", JSONArray().apply {
            result.phase2Outputs.forEach { put(serializeMemberOutput(it)) }
        })
        root.put("notices", JSONArray(result.notices))
        result.consensus?.let { c ->
            root.put("consensus", JSONObject().apply {
                put("chairProvider", c.chairProvider.name)
                put("chairModelId", c.chairModelId)
                put("fallbackNotice", c.fallbackNotice)
                put("content", c.content)
                put("participating", JSONArray(c.participatingProviders.map { it.name }))
                put("unavailable", JSONArray().apply {
                    c.unavailableProviders.forEach { (p, r) ->
                        put(JSONObject().apply {
                            put("provider", p.name)
                            put("reason", r)
                        })
                    }
                })
            })
        }
        return root.toString()
    }

    fun deserializeMeetingResult(
        sessionId: Long,
        prompt: String,
        roundCount: Int,
        createdAtMillis: Long,
        jsonString: String
    ): CouncilMeetingResult {
        return runCatching {
            val root = JSONObject(jsonString)
            val p1 = parseMemberArray(root.optJSONArray("phase1"))
            val p2 = parseMemberArray(root.optJSONArray("phase2"))
            val noticesArr = root.optJSONArray("notices")
            val notices = buildList {
                if (noticesArr != null) {
                    for (i in 0 until noticesArr.length()) add(noticesArr.optString(i))
                }
            }
            val cObj = root.optJSONObject("consensus")
            val consensus = if (cObj != null) {
                val partArr = cObj.optJSONArray("participating")
                val participating = buildList {
                    if (partArr != null) {
                        for (i in 0 until partArr.length()) {
                            runCatching { AiProvider.valueOf(partArr.getString(i)) }.getOrNull()?.let(::add)
                        }
                    }
                }
                val unavailArr = cObj.optJSONArray("unavailable")
                val unavailable = buildList {
                    if (unavailArr != null) {
                        for (i in 0 until unavailArr.length()) {
                            val item = unavailArr.getJSONObject(i)
                            val p = runCatching { AiProvider.valueOf(item.getString("provider")) }.getOrNull()
                            if (p != null) add(p to item.optString("reason"))
                        }
                    }
                }
                ConsensusOutput(
                    chairProvider = runCatching { AiProvider.valueOf(cObj.getString("chairProvider")) }
                        .getOrDefault(AiProvider.GEMINI),
                    chairModelId = cObj.optString("chairModelId"),
                    fallbackNotice = cObj.optString("fallbackNotice").takeIf { it.isNotBlank() && it != "null" },
                    content = cObj.optString("content"),
                    participatingProviders = participating,
                    unavailableProviders = unavailable
                )
            } else null

            CouncilMeetingResult(
                sessionId = sessionId,
                prompt = prompt,
                roundCount = roundCount,
                phase1Outputs = p1,
                phase2Outputs = p2,
                consensus = consensus,
                notices = notices,
                createdAtMillis = createdAtMillis
            )
        }.getOrElse {
            CouncilMeetingResult(
                sessionId = sessionId,
                prompt = prompt,
                roundCount = roundCount,
                createdAtMillis = createdAtMillis
            )
        }
    }

    private fun serializeMemberOutput(item: MemberRoundOutput): JSONObject = JSONObject().apply {
        put("provider", item.provider.name)
        put("modelId", item.modelId)
        put("roundLabel", item.roundLabel)
        put("phaseNumber", item.phaseNumber)
        put("content", item.content)
        put("isError", item.isError)
        put("errorReason", item.errorReason)
        put("latencyMs", item.latencyMs)
    }

    private fun parseMemberArray(arr: JSONArray?): List<MemberRoundOutput> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val provider = runCatching { AiProvider.valueOf(obj.getString("provider")) }.getOrNull()
                    ?: continue
                add(
                    MemberRoundOutput(
                        provider = provider,
                        modelId = obj.optString("modelId"),
                        roundLabel = obj.optString("roundLabel"),
                        phaseNumber = obj.optInt("phaseNumber", 1),
                        content = obj.optString("content"),
                        isError = obj.optBoolean("isError", false),
                        errorReason = obj.optString("errorReason").takeIf { it.isNotBlank() && it != "null" },
                        latencyMs = obj.optLong("latencyMs", 0L)
                    )
                )
            }
        }
    }
}

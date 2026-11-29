package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.security.BackendConfigStore
import com.example.domain.model.AiProvider
import com.example.domain.model.KeySource
import com.example.domain.model.ProviderCatalog
import com.example.domain.model.ProviderUiConfig
import com.example.domain.model.QuotaStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "ai_council_settings"
)

class SettingsRepository(
    private val context: Context,
    private val backendConfigStore: BackendConfigStore
) {
    companion object {
        private val KEY_ROUND_COUNT = intPreferencesKey("council_round_count")
        private fun keyEnabled(p: AiProvider) = booleanPreferencesKey("enabled_${p.id}")
        private fun keyModel(p: AiProvider) = stringPreferencesKey("model_${p.id}")
        private fun keyConfirmedFree(p: AiProvider) = booleanPreferencesKey("confirmed_free_${p.id}")
        private fun keyQuotaStatus(p: AiProvider) = stringPreferencesKey("quota_status_${p.id}")
        private fun keyStatusDetail(p: AiProvider) = stringPreferencesKey("status_detail_${p.id}")
        private fun keyServerConfigured(p: AiProvider) = booleanPreferencesKey("server_configured_${p.id}")
    }

    val backendUrlFlow: Flow<String> = backendConfigStore.backendUrlFlow

    val roundCountFlow: Flow<Int> = context.settingsDataStore.data.map { prefs ->
        (prefs[KEY_ROUND_COUNT] ?: 2).coerceIn(1, 3)
    }

    val providerConfigsFlow: Flow<List<ProviderUiConfig>> = combine(
        context.settingsDataStore.data,
        backendConfigStore.backendUrlFlow
    ) { prefs, backendUrl ->
        val hasBackend = BackendConfigStore.isValidHttpsUrl(backendUrl)
        AiProvider.entries.map { provider ->
            buildProviderUiConfig(provider, prefs, hasBackend)
        }
    }

    suspend fun getProviderConfigsSnapshot(): List<ProviderUiConfig> {
        val prefs = context.settingsDataStore.data.first()
        val hasBackend = BackendConfigStore.isValidHttpsUrl(backendConfigStore.getBackendUrl())
        return AiProvider.entries.map { buildProviderUiConfig(it, prefs, hasBackend) }
    }

    private fun buildProviderUiConfig(
        provider: AiProvider,
        prefs: Preferences,
        hasBackend: Boolean
    ): ProviderUiConfig {
        val defaultModel = ProviderCatalog.defaultModelFor(provider)
        val rawSavedModel = prefs[keyModel(provider)]
        val selectedModel = when {
            provider == AiProvider.GEMINI &&
                (rawSavedModel == "gemini-2.5-flash" || rawSavedModel == "gemini-3.8-flash") -> {
                defaultModel.id
            }
            provider == AiProvider.OPENROUTER &&
                rawSavedModel == "meta-llama/llama-3.3-70b-instruct:free" -> {
                defaultModel.id
            }
            provider == AiProvider.CLOUDFLARE &&
                (rawSavedModel == "@cf/meta/llama-3.1-8b-instruct" ||
                    rawSavedModel == "@cf/google/gemma-3-12b-it") -> {
                defaultModel.id
            }
            else -> rawSavedModel ?: defaultModel.id
        }
        val isVerifiedFree = ProviderCatalog.isModelVerifiedFree(provider, selectedModel)
        val confirmedFree = prefs[keyConfirmedFree(provider)] ?: false
        val isConfiguredOnServer = hasBackend && (prefs[keyServerConfigured(provider)] ?: false)

        val keySource = when {
            !hasBackend -> KeySource.NONE
            isConfiguredOnServer -> KeySource.SERVER_SECRET
            else -> KeySource.SERVER_UNCONFIGURED
        }

        val serverStatusLabel = when (keySource) {
            KeySource.NONE -> "ยังไม่เชื่อมต่อ HTTPS Backend"
            KeySource.SERVER_UNCONFIGURED -> "ไม่มี Secret บน Server (ปิดอยู่)"
            KeySource.SERVER_SECRET -> "พร้อมใช้งานบน Server (Secret)"
        }

        val rawEnabled = prefs[keyEnabled(provider)] ?: (isVerifiedFree && isConfiguredOnServer)
        val effectiveEnabled = when {
            keySource != KeySource.SERVER_SECRET -> false
            !isVerifiedFree && !confirmedFree -> false
            else -> rawEnabled
        }

        val storedQuota = prefs[keyQuotaStatus(provider)]?.let { name ->
            runCatching { QuotaStatus.valueOf(name) }.getOrNull()
        }

        val resolvedQuota = when {
            keySource != KeySource.SERVER_SECRET -> QuotaStatus.UNAVAILABLE
            !isVerifiedFree && !confirmedFree -> QuotaStatus.PAID_BLOCKED
            storedQuota != null && storedQuota != QuotaStatus.UNAVAILABLE -> storedQuota
            else -> QuotaStatus.FREE
        }

        val detail = prefs[keyStatusDetail(provider)].orEmpty().ifBlank {
            when (resolvedQuota) {
                QuotaStatus.UNAVAILABLE -> serverStatusLabel
                QuotaStatus.PAID_BLOCKED -> "ปิดอัตโนมัติ: โมเดลนี้ยังไม่ยืนยันว่าฟรี"
                QuotaStatus.LIMIT_REACHED -> "โควตาฟรีเต็มแล้ว — หยุดเรียก API อัตโนมัติ"
                QuotaStatus.FREE -> "พร้อมใช้งานผ่าน HTTPS Backend (Free Tier)"
            }
        }

        return ProviderUiConfig(
            provider = provider,
            enabled = effectiveEnabled,
            selectedModelId = selectedModel,
            customModelConfirmedFree = confirmedFree,
            quotaStatus = resolvedQuota,
            keySource = keySource,
            serverStatusLabel = serverStatusLabel,
            statusDetail = detail
        )
    }

    suspend fun setRoundCount(rounds: Int) {
        context.settingsDataStore.edit { prefs ->
            prefs[KEY_ROUND_COUNT] = rounds.coerceIn(1, 3)
        }
    }

    suspend fun applyServerAvailability(availability: Map<AiProvider, Boolean>) {
        context.settingsDataStore.edit { prefs ->
            AiProvider.entries.forEach { provider ->
                val ready = availability[provider] == true
                prefs[keyServerConfigured(provider)] = ready
                if (ready) {
                    val savedModelId = prefs[keyModel(provider)]
                    val modelId = when {
                        provider == AiProvider.OPENROUTER &&
                            savedModelId == "meta-llama/llama-3.3-70b-instruct:free" -> {
                            val migrated = ProviderCatalog.defaultModelFor(provider).id
                            prefs[keyModel(provider)] = migrated
                            migrated
                        }
                        provider == AiProvider.CLOUDFLARE &&
                            (savedModelId == "@cf/meta/llama-3.1-8b-instruct" ||
                                savedModelId == "@cf/google/gemma-3-12b-it") -> {
                            val migrated = ProviderCatalog.defaultModelFor(provider).id
                            prefs[keyModel(provider)] = migrated
                            migrated
                        }
                        else -> savedModelId ?: ProviderCatalog.defaultModelFor(provider).id
                    }
                    val isVerifiedFree = ProviderCatalog.isModelVerifiedFree(provider, modelId)
                    val confirmed = prefs[keyConfirmedFree(provider)] ?: false
                    if (isVerifiedFree || confirmed) {
                        prefs[keyQuotaStatus(provider)] = QuotaStatus.FREE.name
                        prefs[keyStatusDetail(provider)] = "พร้อมใช้งานบน Server (Secret)"
                        prefs[keyEnabled(provider)] = true
                    }
                } else {
                    prefs[keyEnabled(provider)] = false
                    prefs[keyQuotaStatus(provider)] = QuotaStatus.UNAVAILABLE.name
                    prefs[keyStatusDetail(provider)] = "ปิดใช้งานอัตโนมัติ (ไม่มี Secret บน Server)"
                }
            }
        }
    }

    suspend fun resetServerAvailability() {
        context.settingsDataStore.edit { prefs ->
            AiProvider.entries.forEach { provider ->
                prefs[keyServerConfigured(provider)] = false
                prefs[keyEnabled(provider)] = false
                prefs[keyQuotaStatus(provider)] = QuotaStatus.UNAVAILABLE.name
                prefs[keyStatusDetail(provider)] = "ยังไม่เชื่อมต่อ HTTPS Backend"
            }
        }
    }

    suspend fun setProviderEnabled(provider: AiProvider, enabled: Boolean) {
        val current = getProviderConfigsSnapshot().firstOrNull { it.provider == provider }
        context.settingsDataStore.edit { prefs ->
            val modelId = prefs[keyModel(provider)] ?: ProviderCatalog.defaultModelFor(provider).id
            val isVerifiedFree = ProviderCatalog.isModelVerifiedFree(provider, modelId)
            val confirmed = prefs[keyConfirmedFree(provider)] ?: false
            val serverReady = current?.keySource == KeySource.SERVER_SECRET

            if (enabled && !serverReady) {
                prefs[keyEnabled(provider)] = false
                prefs[keyQuotaStatus(provider)] = QuotaStatus.UNAVAILABLE.name
                prefs[keyStatusDetail(provider)] = "ปิดใช้งานอัตโนมัติ (ยังไม่พบ Secret บน Server)"
            } else if (enabled && !isVerifiedFree && !confirmed) {
                prefs[keyEnabled(provider)] = false
                prefs[keyQuotaStatus(provider)] = QuotaStatus.PAID_BLOCKED.name
                prefs[keyStatusDetail(provider)] = "กรุณายืนยันว่าโมเดลนี้ใช้งานฟรีและรับทราบคำเตือนก่อนเปิดใช้งาน"
            } else {
                prefs[keyEnabled(provider)] = enabled
            }
        }
    }

    suspend fun setSelectedModel(provider: AiProvider, modelId: String) {
        val cleaned = modelId.trim()
        if (cleaned.isEmpty()) return
        val isVerifiedFree = ProviderCatalog.isModelVerifiedFree(provider, cleaned)
        context.settingsDataStore.edit { prefs ->
            prefs[keyModel(provider)] = cleaned
            if (!isVerifiedFree) {
                prefs[keyConfirmedFree(provider)] = false
                prefs[keyEnabled(provider)] = false
                prefs[keyQuotaStatus(provider)] = QuotaStatus.PAID_BLOCKED.name
                prefs[keyStatusDetail(provider)] = "ปิดไว้เป็นค่าเริ่มต้น: โมเดลนี้ไม่ยืนยันว่าฟรี"
            } else {
                val ready = prefs[keyServerConfigured(provider)] ?: false
                prefs[keyQuotaStatus(provider)] = if (ready) QuotaStatus.FREE.name else QuotaStatus.UNAVAILABLE.name
                prefs[keyStatusDetail(provider)] = if (ready) "พร้อมใช้งานบน Server (Free Tier)" else "รอเชื่อมต่อ HTTPS Backend"
            }
        }
    }

    suspend fun setCustomModelConfirmedFree(provider: AiProvider, confirmed: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[keyConfirmedFree(provider)] = confirmed
            if (confirmed) {
                val ready = prefs[keyServerConfigured(provider)] ?: false
                prefs[keyQuotaStatus(provider)] = if (ready) QuotaStatus.FREE.name else QuotaStatus.UNAVAILABLE.name
                prefs[keyStatusDetail(provider)] = "ผู้ใช้ยืนยันว่าใช้ฟรีแล้ว"
            } else {
                prefs[keyEnabled(provider)] = false
                prefs[keyQuotaStatus(provider)] = QuotaStatus.PAID_BLOCKED.name
                prefs[keyStatusDetail(provider)] = "ปิดอัตโนมัติ: ยังไม่ยืนยันว่าฟรี"
            }
        }
    }

    suspend fun updateQuotaStatus(provider: AiProvider, status: QuotaStatus, detail: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[keyQuotaStatus(provider)] = status.name
            prefs[keyStatusDetail(provider)] = detail
            if (status == QuotaStatus.LIMIT_REACHED || status == QuotaStatus.PAID_BLOCKED) {
                prefs[keyEnabled(provider)] = false
            }
        }
    }

    suspend fun clearAllSettingsAndBackend() {
        backendConfigStore.clearBackendUrl()
        context.settingsDataStore.edit { it.clear() }
    }
}

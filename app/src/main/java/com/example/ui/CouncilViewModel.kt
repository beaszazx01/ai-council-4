package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.CouncilDatabase
import com.example.data.local.CouncilSessionEntity
import com.example.data.local.SettingsRepository
import com.example.data.remote.AiApiClient
import com.example.data.security.BackendConfigStore
import com.example.domain.council.CouncilOrchestrator
import com.example.domain.model.AiProvider
import com.example.domain.model.ConnectionTestState
import com.example.domain.model.CouncilMeetingResult
import com.example.domain.model.CouncilPhase
import com.example.domain.model.KeySource
import com.example.domain.model.ProviderUiConfig
import com.example.domain.model.QuotaStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppTab {
    COUNCIL,
    HISTORY,
    SETTINGS
}

data class HistoryDetailUi(
    val entity: CouncilSessionEntity,
    val decodedResult: CouncilMeetingResult
)

data class MainUiState(
    val activeTab: AppTab = AppTab.COUNCIL,
    val draftPrompt: String = "",
    val roundCount: Int = 2,
    val backendUrl: String = "",
    val isSyncingBackend: Boolean = false,
    val backendSyncMessage: String = "",
    val backendSyncSuccess: Boolean? = null,
    val providerConfigs: List<ProviderUiConfig> = emptyList(),
    val currentPhase: CouncilPhase = CouncilPhase.IDLE,
    val isRunning: Boolean = false,
    val activeMeeting: CouncilMeetingResult? = null,
    val historySessions: List<CouncilSessionEntity> = emptyList(),
    val selectedHistoryDetail: HistoryDetailUi? = null,
    val snackbarMessage: String? = null
)

class CouncilViewModel(application: Application) : AndroidViewModel(application) {

    private val backendConfigStore = BackendConfigStore(application)
    private val settingsRepository = SettingsRepository(application, backendConfigStore)
    private val apiClient = AiApiClient(backendConfigStore)
    private val orchestrator = CouncilOrchestrator(apiClient, settingsRepository)
    private val sessionDao = CouncilDatabase.getInstance(application).councilSessionDao()

    private val _activeTab = MutableStateFlow(AppTab.COUNCIL)
    private val _draftPrompt = MutableStateFlow("")
    private val _currentPhase = MutableStateFlow(CouncilPhase.IDLE)
    private val _isRunning = MutableStateFlow(false)
    private val _activeMeeting = MutableStateFlow<CouncilMeetingResult?>(null)
    private val _selectedHistoryDetail = MutableStateFlow<HistoryDetailUi?>(null)
    private val _snackbarMessage = MutableStateFlow<String?>(null)
    private val _connectionTests = MutableStateFlow<Map<AiProvider, Pair<ConnectionTestState, String>>>(emptyMap())
    private val _isSyncingBackend = MutableStateFlow(false)
    private val _backendSyncStatus = MutableStateFlow<Pair<Boolean?, String>>(null to "")

    private var activeCouncilJob: Job? = null

    val uiState: StateFlow<MainUiState> = combine(
        _activeTab,
        _draftPrompt,
        settingsRepository.roundCountFlow,
        settingsRepository.backendUrlFlow,
        _isSyncingBackend,
        _backendSyncStatus,
        settingsRepository.providerConfigsFlow,
        _connectionTests,
        _currentPhase,
        _isRunning,
        _activeMeeting,
        sessionDao.observeAllSessions(),
        _selectedHistoryDetail,
        _snackbarMessage
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val tab = values[0] as AppTab
        val prompt = values[1] as String
        val rounds = values[2] as Int
        val backendUrl = values[3] as String
        val syncing = values[4] as Boolean
        @Suppress("UNCHECKED_CAST")
        val syncStatus = values[5] as Pair<Boolean?, String>
        @Suppress("UNCHECKED_CAST")
        val configs = values[6] as List<ProviderUiConfig>
        @Suppress("UNCHECKED_CAST")
        val testMap = values[7] as Map<AiProvider, Pair<ConnectionTestState, String>>
        val phase = values[8] as CouncilPhase
        val running = values[9] as Boolean
        val meeting = values[10] as CouncilMeetingResult?
        @Suppress("UNCHECKED_CAST")
        val history = values[11] as List<CouncilSessionEntity>
        val historyDetail = values[12] as HistoryDetailUi?
        val snackbar = values[13] as String?

        val enrichedConfigs = configs.map { cfg ->
            val testInfo = testMap[cfg.provider]
            if (testInfo != null) {
                cfg.copy(
                    connectionTestState = testInfo.first,
                    connectionTestMessage = testInfo.second
                )
            } else {
                cfg
            }
        }

        MainUiState(
            activeTab = tab,
            draftPrompt = prompt,
            roundCount = rounds,
            backendUrl = backendUrl,
            isSyncingBackend = syncing,
            backendSyncMessage = syncStatus.second,
            backendSyncSuccess = syncStatus.first,
            providerConfigs = enrichedConfigs,
            currentPhase = phase,
            isRunning = running,
            activeMeeting = meeting,
            historySessions = history,
            selectedHistoryDetail = historyDetail,
            snackbarMessage = snackbar
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = MainUiState()
    )

    init {
        viewModelScope.launch {
            val currentUrl = backendConfigStore.getBackendUrl()
            if (BackendConfigStore.isValidHttpsUrl(currentUrl)) {
                syncBackendProviders(showSnackbar = false)
            }
        }
    }

    fun selectTab(tab: AppTab) {
        _activeTab.value = tab
    }

    fun updateDraftPrompt(text: String) {
        _draftPrompt.value = text
    }

    fun setRoundCount(rounds: Int) {
        viewModelScope.launch {
            settingsRepository.setRoundCount(rounds)
        }
    }

    fun saveAndSyncBackendUrl(rawUrl: String) {
        viewModelScope.launch {
            val saved = backendConfigStore.saveBackendUrl(rawUrl)
            if (!saved) {
                _backendSyncStatus.value = false to "URL ไม่ถูกต้อง: ต้องขึ้นต้นด้วย https:// เท่านั้น"
                _snackbarMessage.value = "กรุณาใส่ Backend URL ที่ขึ้นต้นด้วย https:// เท่านั้น"
                return@launch
            }
            syncBackendProviders(showSnackbar = true)
        }
    }

    fun syncBackendProviders(showSnackbar: Boolean = true) {
        viewModelScope.launch {
            _isSyncingBackend.value = true
            val result = apiClient.fetchServerProviderStatus()
            if (result.success) {
                settingsRepository.applyServerAvailability(result.availability)
                _backendSyncStatus.value = true to result.messageTh
            } else {
                settingsRepository.resetServerAvailability()
                _backendSyncStatus.value = false to result.messageTh
            }
            _connectionTests.value = emptyMap()
            _isSyncingBackend.value = false
            if (showSnackbar) {
                _snackbarMessage.value = result.messageTh
            }
        }
    }

    fun clearBackendUrl() {
        viewModelScope.launch {
            backendConfigStore.clearBackendUrl()
            settingsRepository.resetServerAvailability()
            _connectionTests.value = emptyMap()
            _backendSyncStatus.value = null to ""
            _snackbarMessage.value = "ลบการเชื่อมต่อ Backend URL แล้ว"
        }
    }

    fun toggleProviderEnabled(provider: AiProvider, enabled: Boolean) {
        viewModelScope.launch {
            val snapshot = settingsRepository.getProviderConfigsSnapshot()
                .firstOrNull { it.provider == provider }
            if (enabled && snapshot != null && snapshot.keySource != KeySource.SERVER_SECRET) {
                _snackbarMessage.value = "ปิดใช้งาน ${provider.shortName} อัตโนมัติ (ยังไม่พบ Secret บน HTTPS Backend)"
                return@launch
            }
            if (enabled && snapshot != null && !snapshot.isModelVerifiedFree && !snapshot.customModelConfirmedFree) {
                _snackbarMessage.value = "กรุณายืนยันว่าโมเดลของ ${provider.shortName} ใช้ฟรีก่อนเปิดใช้งาน"
                return@launch
            }
            if (enabled && snapshot?.quotaStatus == QuotaStatus.LIMIT_REACHED) {
                settingsRepository.updateQuotaStatus(provider, QuotaStatus.FREE, "เปิดใช้งานใหม่โดยผู้ใช้")
            }
            settingsRepository.setProviderEnabled(provider, enabled)
        }
    }

    fun selectModel(provider: AiProvider, modelId: String) {
        viewModelScope.launch {
            settingsRepository.setSelectedModel(provider, modelId)
        }
    }

    fun setCustomModelConfirmedFree(provider: AiProvider, confirmed: Boolean) {
        viewModelScope.launch {
            settingsRepository.setCustomModelConfirmedFree(provider, confirmed)
        }
    }

    fun testConnection(provider: AiProvider) {
        viewModelScope.launch {
            _connectionTests.update {
                it + (provider to (ConnectionTestState.TESTING to "กำลังทดสอบผ่าน HTTPS Backend..."))
            }
            val result = apiClient.testConnection(provider)
            settingsRepository.updateQuotaStatus(
                provider = provider,
                status = result.detectedQuotaStatus,
                detail = result.messageTh
            )
            _connectionTests.update {
                val status = if (result.success) ConnectionTestState.SUCCESS else ConnectionTestState.FAILED
                it + (provider to Pair(status, result.messageTh))
            }
        }
    }

    fun startCouncilMeeting() {
        val question = _draftPrompt.value.trim()
        if (question.isEmpty()) {
            _snackbarMessage.value = "กรุณาพิมพ์คำถามหรือหัวข้อที่ต้องการให้สภา AI ประชุม"
            return
        }
        if (_isRunning.value) return

        activeCouncilJob?.cancel()
        activeCouncilJob = viewModelScope.launch {
            val currentState = uiState.value
            val eligibleCount = currentState.providerConfigs.count { it.isEligibleToRun }
            if (eligibleCount == 0) {
                _snackbarMessage.value = "ยังไม่มี HTTPS Backend ที่พร้อมใช้งาน กรุณาตั้งค่าในแท็บตั้งค่า"
                _activeTab.value = AppTab.SETTINGS
                return@launch
            }

            _isRunning.value = true
            _currentPhase.value = CouncilPhase.PHASE_1_THINKING
            _activeMeeting.value = CouncilMeetingResult(
                prompt = question,
                roundCount = currentState.roundCount
            )

            try {
                val result = orchestrator.runCouncil(
                    userQuestion = question,
                    roundCount = currentState.roundCount,
                    configs = currentState.providerConfigs,
                    onPhaseChanged = { phase -> _currentPhase.value = phase },
                    onPartialUpdate = { partial -> _activeMeeting.value = partial }
                )

                _activeMeeting.value = result
                saveSessionToHistory(result)
            } catch (e: CancellationException) {
                _currentPhase.value = CouncilPhase.STOPPED
                _snackbarMessage.value = "หยุดการประชุมสภา AI แล้ว"
                throw e
            } catch (e: Exception) {
                _currentPhase.value = CouncilPhase.ERROR
                _snackbarMessage.value = "เกิดข้อผิดพลาด: ${e.localizedMessage ?: "ไม่ทราบสาเหตุ"}"
            } finally {
                _isRunning.value = false
            }
        }
    }

    fun stopCouncilMeeting() {
        activeCouncilJob?.cancel()
        activeCouncilJob = null
        _isRunning.value = false
        _currentPhase.value = CouncilPhase.STOPPED
    }

    private suspend fun saveSessionToHistory(result: CouncilMeetingResult) {
        val consensus = result.consensus ?: return
        val jsonPayload = orchestrator.serializeMeetingResult(result)
        val entity = CouncilSessionEntity(
            prompt = result.prompt,
            roundCount = result.roundCount,
            chairProviderId = consensus.chairProvider.id,
            chairModelId = consensus.chairModelId,
            consensusContent = consensus.content,
            fallbackNotice = consensus.fallbackNotice,
            payloadJson = jsonPayload,
            createdAtMillis = result.createdAtMillis
        )
        sessionDao.insertSession(entity)
    }

    fun openHistorySession(entity: CouncilSessionEntity) {
        val decoded = orchestrator.deserializeMeetingResult(
            sessionId = entity.id,
            prompt = entity.prompt,
            roundCount = entity.roundCount,
            createdAtMillis = entity.createdAtMillis,
            jsonString = entity.payloadJson
        )
        _selectedHistoryDetail.value = HistoryDetailUi(entity, decoded)
    }

    fun closeHistoryDetail() {
        _selectedHistoryDetail.value = null
    }

    fun deleteHistorySession(id: Long) {
        viewModelScope.launch {
            sessionDao.deleteSessionById(id)
            if (_selectedHistoryDetail.value?.entity?.id == id) {
                _selectedHistoryDetail.value = null
            }
            _snackbarMessage.value = "ลบประวัติการประชุมแล้ว"
        }
    }

    fun restartFromHistory(entity: CouncilSessionEntity) {
        _draftPrompt.value = entity.prompt
        _selectedHistoryDetail.value = null
        _activeTab.value = AppTab.COUNCIL
        startCouncilMeeting()
    }

    fun clearAllData() {
        viewModelScope.launch {
            stopCouncilMeeting()
            sessionDao.deleteAllSessions()
            settingsRepository.clearAllSettingsAndBackend()
            _connectionTests.value = emptyMap()
            _backendSyncStatus.value = null to ""
            _activeMeeting.value = null
            _selectedHistoryDetail.value = null
            _draftPrompt.value = ""
            _currentPhase.value = CouncilPhase.IDLE
            _snackbarMessage.value = "ล้างข้อมูล ประวัติ และการเชื่อมต่อ Backend ทั้งหมดแล้ว"
        }
    }

    fun notifyCopied(label: String) {
        _snackbarMessage.value = "คัดลอก$label แล้ว"
    }

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }
}

package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Https
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.model.AiProvider
import com.example.domain.model.ConnectionTestState
import com.example.domain.model.KeySource
import com.example.domain.model.ProviderCatalog
import com.example.domain.model.ProviderUiConfig
import com.example.ui.components.QuotaBadge
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberGold
import com.example.ui.theme.BorderBright
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldAccent
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.ErrorContainer
import com.example.ui.theme.ErrorCrimson
import com.example.ui.theme.SurfaceContainer
import com.example.ui.theme.SurfaceContainerHigh
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VoidBackground

@Composable
fun SettingsScreen(
    backendUrl: String,
    isSyncingBackend: Boolean,
    backendSyncMessage: String,
    backendSyncSuccess: Boolean?,
    configs: List<ProviderUiConfig>,
    onSaveBackendUrl: (String) -> Unit,
    onSyncBackend: () -> Unit,
    onClearBackendUrl: () -> Unit,
    onToggleProvider: (AiProvider, Boolean) -> Unit,
    onSelectModel: (AiProvider, String) -> Unit,
    onConfirmCustomModelFree: (AiProvider, Boolean) -> Unit,
    onTestConnection: (AiProvider) -> Unit,
    onClearAllData: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showClearDialog by remember { mutableStateOf(false) }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            containerColor = SurfaceContainer,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text("ยืนยันการล้างข้อมูลทั้งหมด") },
            text = {
                Text("การดำเนินการนี้จะลบ HTTPS Backend URL ประวัติการประชุมทั้งหมดในเครื่อง และรีเซ็ตการตั้งค่ากลับเป็นค่าเริ่มต้น คุณแน่ใจหรือไม่?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearDialog = false
                        onClearAllData()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ErrorCrimson,
                        contentColor = TextPrimary
                    )
                ) {
                    Text("ล้างข้อมูลทั้งหมด")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("ยกเลิก", color = CyanPrimary)
                }
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(VoidBackground)
    ) {
        Surface(color = SurfaceDark, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "ตั้งค่า HTTPS Backend & ความปลอดภัย",
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary
                )
                Text(
                    text = "APK ไม่เก็บ API Key • เรียกเฉพาะโมเดล :free ผ่าน Server Secrets",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(BorderSubtle)
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 880.dp)
                    .fillMaxSize()
                    .testTag("settings_lazy_list"),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item(key = "security_notice") {
                    BackendSecurityLimitationCard(hasBackend = backendUrl.isNotBlank())
                }

                item(key = "backend_proxy_card") {
                    BackendProxyCard(
                        savedBackendUrl = backendUrl,
                        isSyncing = isSyncingBackend,
                        syncMessage = backendSyncMessage,
                        syncSuccess = backendSyncSuccess,
                        onSaveAndSync = onSaveBackendUrl,
                        onSync = onSyncBackend,
                        onClear = onClearBackendUrl
                    )
                }

                items(configs, key = { it.provider.id }) { config ->
                    ProviderSettingsCard(
                        config = config,
                        onToggleEnabled = { onToggleProvider(config.provider, it) },
                        onSelectModel = { onSelectModel(config.provider, it) },
                        onConfirmFree = { onConfirmCustomModelFree(config.provider, it) },
                        onTestConnection = { onTestConnection(config.provider) }
                    )
                }

                item(key = "beginner_guide") {
                    BackendDeployGuideCard()
                }

                item(key = "clear_all_data") {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = ErrorContainer.copy(alpha = 0.4f)),
                        border = BorderStroke(1.dp, ErrorCrimson.copy(alpha = 0.5f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "โซนอันตราย (Reset)",
                                style = MaterialTheme.typography.titleSmall,
                                color = ErrorCrimson
                            )
                            Text(
                                text = "ลบประวัติการประชุมทั้งหมดในเครื่อง และการเชื่อมต่อ Backend URL",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                            Button(
                                onClick = { showClearDialog = true },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ErrorCrimson,
                                    contentColor = TextPrimary
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("clear_all_data_button")
                            ) {
                                Icon(imageVector = Icons.Filled.DeleteForever, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Clear all data")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BackendSecurityLimitationCard(hasBackend: Boolean) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (hasBackend) CyanContainer.copy(alpha = 0.55f) else AmberContainer.copy(alpha = 0.7f)
        ),
        border = BorderStroke(
            1.dp,
            if (hasBackend) CyanPrimary.copy(alpha = 0.5f) else AmberGold.copy(alpha = 0.7f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (hasBackend) Icons.Filled.Security else Icons.Filled.WarningAmber,
                    contentDescription = null,
                    tint = if (hasBackend) CyanPrimary else AmberGold
                )
                Text(
                    text = if (hasBackend) {
                        "สถาปัตยกรรม Server-Side Secrets (Zero Key in APK)"
                    } else {
                        "ข้อจำกัด: ยังไม่ได้เชื่อมต่อ Backend ที่ปลอดภัย"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary
                )
            }
            Text(
                text = "• แอปนี้ถอด OPENROUTER_API_KEY และ Key อื่นทั้งหมดออกจาก Android APK และ Client code แล้ว\n" +
                    "• การเรียก AI ทั้งหมดส่งผ่าน HTTPS Backend Proxy (ค่าเริ่มต้น: https://ai-council-4.onrender.com) โดยเก็บ Key ใน Server Environment Secrets เท่านั้น และไม่ส่ง Key กลับมายังแอป\n" +
                    "• เฉพาะ Provider ที่ตั้งค่า Secret บน Server แล้วเท่านั้นที่จะเปิดใช้งานได้ (OpenRouter อนุญาตเฉพาะโมเดล :free)",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }
    }
}

@Composable
private fun BackendProxyCard(
    savedBackendUrl: String,
    isSyncing: Boolean,
    syncMessage: String,
    syncSuccess: Boolean?,
    onSaveAndSync: (String) -> Unit,
    onSync: () -> Unit,
    onClear: () -> Unit
) {
    var urlDraft by remember(savedBackendUrl) { mutableStateOf(savedBackendUrl) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("backend_proxy_card"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceContainer),
        border = BorderStroke(1.dp, CyanPrimary.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.CloudDone,
                    contentDescription = null,
                    tint = CyanPrimary
                )
                Column {
                    Text(
                        text = "HTTPS Backend Proxy",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = when {
                            isSyncing -> "กำลังตรวจสอบ GET /health..."
                            savedBackendUrl.isBlank() -> "Disconnected — บังคับใช้ HTTPS เท่านั้น"
                            syncSuccess == true -> "Connected • $savedBackendUrl"
                            syncSuccess == false -> "Disconnected • เชื่อมต่อ /health ไม่สำเร็จ"
                            else -> "รอตรวจสอบ /health • $savedBackendUrl"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = when {
                            syncSuccess == true -> EmeraldAccent
                            syncSuccess == false -> ErrorCrimson
                            else -> AmberGold
                        }
                    )
                }
            }

            OutlinedTextField(
                value = urlDraft,
                onValueChange = { urlDraft = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("backend_url_input"),
                label = { Text("Backend HTTPS URL") },
                placeholder = { Text("https://ai-council-4.onrender.com") },
                leadingIcon = {
                    Icon(imageVector = Icons.Filled.Https, contentDescription = null, tint = CyanPrimary)
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = CyanPrimary,
                    unfocusedBorderColor = BorderBright,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onSaveAndSync(urlDraft) },
                    enabled = urlDraft.isNotBlank() && !isSyncing,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CyanPrimary,
                        contentColor = VoidBackground
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("save_backend_url_btn")
                ) {
                    if (isSyncing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = VoidBackground
                        )
                    } else {
                        Icon(imageVector = Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("บันทึก & เชื่อมต่อ")
                }

                OutlinedButton(
                    onClick = onSync,
                    enabled = savedBackendUrl.isNotBlank() && !isSyncing,
                    border = BorderStroke(1.dp, EmeraldAccent.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = EmeraldAccent),
                    modifier = Modifier.testTag("sync_backend_btn")
                ) {
                    Icon(imageVector = Icons.Filled.Refresh, contentDescription = "ซิงค์สถานะ Server", modifier = Modifier.size(16.dp))
                }

                OutlinedButton(
                    onClick = onClear,
                    enabled = savedBackendUrl.isNotBlank() && !isSyncing,
                    border = BorderStroke(1.dp, ErrorCrimson.copy(alpha = 0.55f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ErrorCrimson),
                    modifier = Modifier.testTag("delete_backend_url_btn")
                ) {
                    Icon(imageVector = Icons.Filled.DeleteOutline, contentDescription = "ลบ Backend URL", modifier = Modifier.size(16.dp))
                }
            }

            if (syncMessage.isNotBlank()) {
                val isOk = syncSuccess == true
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isOk) EmeraldContainer else ErrorContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (isOk) Icons.Filled.CheckCircle else Icons.Filled.WarningAmber,
                            contentDescription = null,
                            tint = if (isOk) EmeraldAccent else ErrorCrimson,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = syncMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProviderSettingsCard(
    config: ProviderUiConfig,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectModel: (String) -> Unit,
    onConfirmFree: (Boolean) -> Unit,
    onTestConnection: () -> Unit
) {
    var modelMenuExpanded by remember { mutableStateOf(false) }
    var customModelDraft by remember(config.selectedModelId) { mutableStateOf(config.selectedModelId) }
    var showCustomInput by remember { mutableStateOf(false) }

    val catalogModels = remember(config.provider) {
        ProviderCatalog.modelsByProvider[config.provider].orEmpty()
    }
    val currentModelInfo = remember(config.provider, config.selectedModelId) {
        ProviderCatalog.findModelOption(config.provider, config.selectedModelId)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_card_${config.provider.id}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceContainer),
        border = BorderStroke(1.dp, config.provider.accentColor.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(config.provider.accentColor)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = config.provider.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = config.provider.freeTierSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
                Switch(
                    checked = config.enabled,
                    onCheckedChange = onToggleEnabled,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = VoidBackground,
                        checkedTrackColor = config.provider.accentColor,
                        uncheckedTrackColor = SurfaceContainerHigh
                    ),
                    modifier = Modifier.testTag("settings_switch_${config.provider.id}")
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                QuotaBadge(status = config.quotaStatus)
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = SurfaceContainerHigh
                ) {
                    Text(
                        text = config.serverStatusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (config.keySource == KeySource.SERVER_SECRET) EmeraldAccent else TextMuted,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            OutlinedButton(
                onClick = onTestConnection,
                enabled = config.keySource == KeySource.SERVER_SECRET &&
                    config.connectionTestState != ConnectionTestState.TESTING,
                border = BorderStroke(1.dp, EmeraldAccent.copy(alpha = 0.6f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = EmeraldAccent),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("test_conn_btn_${config.provider.id}")
            ) {
                if (config.connectionTestState == ConnectionTestState.TESTING) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = EmeraldAccent
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.NetworkCheck,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text("ทดสอบผ่าน HTTPS Backend")
            }

            if (config.connectionTestMessage.isNotBlank()) {
                val isOk = config.connectionTestState == ConnectionTestState.SUCCESS
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isOk) EmeraldContainer else ErrorContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (isOk) Icons.Filled.CheckCircle else Icons.Filled.WarningAmber,
                            contentDescription = null,
                            tint = if (isOk) EmeraldAccent else ErrorCrimson,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = config.connectionTestMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary
                        )
                    }
                }
            }

            // Model Selector
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "โมเดลที่เลือกใช้",
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary
                    )
                    Text(
                        text = if (showCustomInput) "เลือกจากรายการ" else "กรอกชื่อโมเดลเอง",
                        style = MaterialTheme.typography.bodySmall,
                        color = CyanPrimary,
                        modifier = Modifier.clickable { showCustomInput = !showCustomInput }
                    )
                }

                if (!showCustomInput) {
                    Box {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { modelMenuExpanded = true }
                                .testTag("model_dropdown_${config.provider.id}"),
                            shape = RoundedCornerShape(12.dp),
                            color = SurfaceContainerHigh,
                            border = BorderStroke(1.dp, BorderBright)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = config.selectedModelId,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = currentModelInfo.note,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Filled.ExpandMore,
                                    contentDescription = "เลือกโมเดล",
                                    tint = CyanPrimary
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = modelMenuExpanded,
                            onDismissRequest = { modelMenuExpanded = false },
                            modifier = Modifier.background(SurfaceContainerHigh)
                        ) {
                            catalogModels.forEach { option ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = option.label,
                                                    color = TextPrimary,
                                                    fontWeight = FontWeight.Medium
                                                )
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = if (option.isVerifiedFree) EmeraldContainer else AmberContainer
                                                ) {
                                                    Text(
                                                        text = if (option.isVerifiedFree) "FREE" else "WARN",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (option.isVerifiedFree) EmeraldAccent else AmberGold,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                            Text(
                                                text = option.note,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = TextSecondary
                                            )
                                        }
                                    },
                                    onClick = {
                                        modelMenuExpanded = false
                                        onSelectModel(option.id)
                                    }
                                )
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = customModelDraft,
                            onValueChange = { customModelDraft = it },
                            modifier = Modifier.weight(1f),
                            label = { Text("รหัสโมเดล (Model ID)") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp)
                        )
                        Button(
                            onClick = {
                                onSelectModel(customModelDraft)
                                showCustomInput = false
                            }
                        ) {
                            Text("ใช้")
                        }
                    }
                }
            }

            if (!config.isModelVerifiedFree) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AmberContainer,
                    border = BorderStroke(1.dp, AmberGold.copy(alpha = 0.6f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.WarningAmber,
                                contentDescription = null,
                                tint = AmberGold,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "คำเตือน: โมเดลนี้ไม่ได้ยืนยันว่าใช้ฟรี",
                                style = MaterialTheme.typography.titleSmall,
                                color = AmberGold
                            )
                        }
                        Text(
                            text = "ระบบปิดการใช้งานไว้เป็นค่าเริ่มต้น (OpenRouter บังคับเฉพาะโมเดล :free และถูกตรวจสอบซ้ำบน Server)",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onConfirmFree(!config.customModelConfirmedFree) },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = config.customModelConfirmedFree,
                                onCheckedChange = onConfirmFree,
                                colors = CheckboxDefaults.colors(
                                    checkedColor = AmberGold,
                                    checkmarkColor = VoidBackground
                                ),
                                modifier = Modifier.testTag("confirm_free_checkbox_${config.provider.id}")
                            )
                            Text(
                                text = "ฉันตรวจสอบโควตาบัญชีแล้วว่าโมเดลนี้ใช้งานฟรี",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BackendDeployGuideCard() {
    var expanded by remember { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceContainer),
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.HelpOutline,
                        contentDescription = null,
                        tint = CyanPrimary
                    )
                    Text(
                        text = "ขั้นตอนตั้งค่า Backend Proxy & Server Secrets",
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null,
                    tint = TextSecondary
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GuideStep(
                        title = "ขั้นที่ 1: เก็บ API Key บน Server เท่านั้น",
                        body = "นำโฟลเดอร์ backend/ ในโปรเจกต์ไป Deploy บน Google Cloud Run / Render / Railway แล้วตั้งค่า OPENROUTER_API_KEY (และ GEMINI_API_KEY หากต้องการ) ใน Server Environment Secrets"
                    )
                    GuideStep(
                        title = "ขั้นที่ 2: เชื่อมต่อผ่าน HTTPS",
                        body = "นำ URL ที่ขึ้นต้นด้วย https:// ของ Server มากรอกในช่อง 'HTTPS Backend Proxy' ด้านบน แล้วกด 'บันทึก & เชื่อมต่อ'"
                    )
                    GuideStep(
                        title = "ขั้นที่ 3: ใช้งานเฉพาะ Free Tier (:free)",
                        body = "Server Proxy จะตรวจสอบอนุญาตเฉพาะโมเดล OpenRouter ที่ลงท้ายด้วย :free และจำกัด Rate Limit ให้อัตโนมัติ โดยไม่ส่ง API Key กลับมายังแอป"
                    )
                }
            }
        }
    }
}

@Composable
private fun GuideStep(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text = title, style = MaterialTheme.typography.labelLarge, color = CyanPrimary)
        Text(text = body, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
    }
}

package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.AiProvider
import com.example.ui.MainUiState
import com.example.ui.components.AiTeamCardGrid
import com.example.ui.components.ChatInputDock
import com.example.ui.components.CommandCenterHeader
import com.example.ui.components.ConsensusSpotlightCard
import com.example.ui.components.CouncilProgressBanner
import com.example.ui.components.MemberResultCard
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.SurfaceContainer
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VoidBackground

@Composable
fun CouncilScreen(
    uiState: MainUiState,
    onOpenSettings: () -> Unit,
    onToggleProvider: (AiProvider, Boolean) -> Unit,
    onPromptChange: (String) -> Unit,
    onRoundCountChange: (Int) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onCopied: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val readyCount = uiState.providerConfigs.count { it.isEligibleToRun }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(VoidBackground)
    ) {
        CommandCenterHeader(
            readyCount = readyCount,
            totalCount = uiState.providerConfigs.size,
            onOpenSettings = onOpenSettings
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 920.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item(key = "team_cards") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "สมาชิกสภา AI (Free Team)",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                            Text(
                                text = "แตะการ์ดเพื่อตั้งค่า Backend/โมเดล",
                                style = MaterialTheme.typography.bodySmall,
                                color = CyanPrimary,
                                modifier = Modifier.clickable(onClick = onOpenSettings)
                            )
                        }
                        AiTeamCardGrid(
                            configs = uiState.providerConfigs,
                            isRunning = uiState.isRunning,
                            onToggleProvider = onToggleProvider,
                            onCardClick = onOpenSettings
                        )
                    }
                }

                if (uiState.activeMeeting == null) {
                    item(key = "hero_empty_state") {
                        CouncilHeroEmptyCard(
                            hasReadyProvider = readyCount > 0,
                            onOpenSettings = onOpenSettings,
                            onPickSamplePrompt = onPromptChange
                        )
                    }
                }

                if (uiState.currentPhase != com.example.domain.model.CouncilPhase.IDLE) {
                    item(key = "progress_banner") {
                        CouncilProgressBanner(
                            phase = uiState.currentPhase,
                            isRunning = uiState.isRunning,
                            roundCount = uiState.roundCount
                        )
                    }
                }

                val meeting = uiState.activeMeeting
                if (meeting != null) {
                    if (meeting.notices.isNotEmpty()) {
                        item(key = "notices_card") {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = SurfaceContainer,
                                border = BorderStroke(1.dp, BorderSubtle)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Info,
                                            contentDescription = null,
                                            tint = CyanPrimary
                                        )
                                        Text(
                                            text = "สถานะการเข้าร่วมประชุม",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = TextPrimary
                                        )
                                    }
                                    meeting.notices.forEach { note ->
                                        Text(
                                            text = "• $note",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    meeting.consensus?.let { consensus ->
                        item(key = "final_consensus") {
                            ConsensusSpotlightCard(
                                consensus = consensus,
                                onCopied = { onCopied("Final Consensus") }
                            )
                        }
                    }

                    if (meeting.phase1Outputs.isNotEmpty()) {
                        item(key = "phase1_header") {
                            Text(
                                text = "Phase 1 — การวิเคราะห์อิสระ (${meeting.phase1Outputs.size} ตัว)",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        items(
                            items = meeting.phase1Outputs,
                            key = { "p1_${it.provider.id}" }
                        ) { output ->
                            MemberResultCard(
                                output = output,
                                onCopied = { onCopied(output.provider.shortName) },
                                defaultExpanded = meeting.consensus == null
                            )
                        }
                    }

                    if (meeting.phase2Outputs.isNotEmpty()) {
                        item(key = "phase2_header") {
                            Text(
                                text = "Phase 2 — การตรวจสอบและโต้แย้งของทีม",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        items(
                            items = meeting.phase2Outputs,
                            key = { "p2_${it.provider.id}_${it.roundLabel}" }
                        ) { output ->
                            MemberResultCard(
                                output = output,
                                onCopied = { onCopied("${output.provider.shortName} (Phase 2)") },
                                defaultExpanded = false
                            )
                        }
                    }
                }
            }
        }

        ChatInputDock(
            prompt = uiState.draftPrompt,
            roundCount = uiState.roundCount,
            isRunning = uiState.isRunning,
            onPromptChange = onPromptChange,
            onRoundCountChange = onRoundCountChange,
            onSend = onSend,
            onStop = onStop,
            applyNavBarInsets = false
        )
    }
}

@Composable
private fun CouncilHeroEmptyCard(
    hasReadyProvider: Boolean,
    onOpenSettings: () -> Unit,
    onPickSamplePrompt: (String) -> Unit
) {
    val samples = listOf(
        "ช่วยวิเคราะห์ข้อดี-ข้อเสียระหว่างเริ่มธุรกิจ SaaS ขนาดเล็ก vs รับงาน Freelance ในปีนี้",
        "วางแผนเรียนเขียนแอป Android Kotlin + Jetpack Compose จากศูนย์ภายใน 8 สัปดาห์"
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceContainer),
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_council_banner_1795877953808),
                    contentDescription = stringResource(R.string.cd_hero_banner),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, SurfaceContainer.copy(alpha = 0.96f))
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(16.dp)
                ) {
                    Text(
                        text = "ศูนย์บัญชาการ AI Council 4",
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary
                    )
                    Text(
                        text = "วิเคราะห์อิสระ → โต้แย้งตรวจสอบ → Gemini สรุปมติ (เน้นโควตาฟรี)",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }

            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!hasReadyProvider) {
                    Button(
                        onClick = onOpenSettings,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanPrimary,
                            contentColor = VoidBackground
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("empty_setup_api_button")
                    ) {
                        Icon(imageVector = Icons.Filled.Tune, contentDescription = null)
                        Spacer(modifier = Modifier.padding(4.dp))
                        Text("เชื่อมต่อ HTTPS Backend เพื่อเริ่มต้น")
                    }
                }

                Text(
                    text = "ตัวอย่างคำถามเริ่มต้น (แตะเพื่อใส่ในช่องข้อความ):",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary
                )

                samples.forEachIndexed { idx, sample ->
                    OutlinedButton(
                        onClick = { onPickSamplePrompt(sample) },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, BorderSubtle),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = CyanContainer.copy(alpha = 0.25f),
                            contentColor = TextPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sample_prompt_$idx")
                    ) {
                        Text(
                            text = sample,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

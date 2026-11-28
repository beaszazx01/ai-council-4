package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.AiProvider
import com.example.domain.model.ConsensusOutput
import com.example.domain.model.CouncilPhase
import com.example.domain.model.MemberRoundOutput
import com.example.domain.model.ProviderUiConfig
import com.example.domain.model.QuotaStatus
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
fun CommandCenterHeader(
    readyCount: Int,
    totalCount: Int,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = SurfaceDark.copy(alpha = 0.96f),
        tonalElevation = 2.dp
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(CyanPrimary.copy(alpha = 0.25f), EmeraldAccent.copy(alpha = 0.2f))
                                )
                            )
                            .border(1.dp, CyanPrimary.copy(alpha = 0.4f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Hub,
                            contentDescription = null,
                            tint = CyanPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "AI Council 4",
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val dotColor = if (readyCount > 0) EmeraldAccent else AmberGold
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (readyCount > 0) {
                                    "ออนไลน์ $readyCount/$totalCount โมเดล (Free Team)"
                                } else {
                                    "ยังไม่เชื่อม Backend • แตะตั้งค่า"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (readyCount > 0) TextSecondary else AmberGold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("header_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = stringResource(R.string.cd_settings_button),
                        tint = CyanPrimary
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(BorderSubtle)
            )
        }
    }
}

@Composable
fun AiTeamCardGrid(
    configs: List<ProviderUiConfig>,
    isRunning: Boolean,
    onToggleProvider: (AiProvider, Boolean) -> Unit,
    onCardClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val columns = if (maxWidth >= 720.dp) 4 else 2
        val rows = configs.chunked(columns)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            rows.forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowItems.forEach { cfg ->
                        AiTeamMemberMiniCard(
                            config = cfg,
                            isRunning = isRunning,
                            onToggle = { onToggleProvider(cfg.provider, it) },
                            onClick = onCardClick,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    repeat(columns - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun AiTeamMemberMiniCard(
    config: ProviderUiConfig,
    isRunning: Boolean,
    onToggle: (Boolean) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isReady = config.isEligibleToRun
    val borderColor = if (isReady) {
        config.provider.accentColor.copy(alpha = 0.55f)
    } else {
        BorderSubtle
    }

    Card(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("team_card_${config.provider.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isReady) SurfaceContainer else SurfaceDark
        ),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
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
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(
                                if (isReady) config.provider.accentColor else TextMuted
                            )
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = config.provider.shortName,
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Switch(
                    checked = config.enabled,
                    onCheckedChange = onToggle,
                    enabled = !isRunning,
                    modifier = Modifier.testTag("switch_member_${config.provider.id}"),
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = VoidBackground,
                        checkedTrackColor = config.provider.accentColor,
                        uncheckedTrackColor = SurfaceContainerHigh
                    )
                )
            }

            Text(
                text = config.selectedModelId,
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                QuotaBadge(status = config.quotaStatus)
                Text(
                    text = if (isReady) "ออนไลน์" else "ออฟไลน์",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isReady) EmeraldAccent else TextMuted
                )
            }
        }
    }
}

@Composable
fun QuotaBadge(status: QuotaStatus, modifier: Modifier = Modifier) {
    val (bg, fg) = when (status) {
        QuotaStatus.FREE -> EmeraldContainer to EmeraldAccent
        QuotaStatus.UNAVAILABLE -> SurfaceContainerHigh to TextSecondary
        QuotaStatus.LIMIT_REACHED -> AmberContainer to AmberGold
        QuotaStatus.PAID_BLOCKED -> ErrorContainer to ErrorCrimson
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = bg
    ) {
        Text(
            text = status.labelTh,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun CouncilProgressBanner(
    phase: CouncilPhase,
    isRunning: Boolean,
    roundCount: Int,
    modifier: Modifier = Modifier
) {
    if (phase == CouncilPhase.IDLE) return

    val transition = rememberInfiniteTransition(label = "council_pulse")
    val pulseAlpha by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )

    val stages = remember(roundCount) {
        if (roundCount == 1) {
            listOf(
                1 to "วิเคราะห์อิสระ",
                4 to "สรุปมติ"
            )
        } else {
            listOf(
                1 to "วิเคราะห์อิสระ",
                2 to "อ่านความเห็น",
                3 to "โต้แย้งทีม",
                4 to "สรุปมติ"
            )
        }
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceContainer),
        border = BorderStroke(
            1.dp,
            when (phase) {
                CouncilPhase.COMPLETED -> EmeraldAccent.copy(alpha = 0.5f)
                CouncilPhase.ERROR -> ErrorCrimson.copy(alpha = 0.5f)
                CouncilPhase.STOPPED -> AmberGold.copy(alpha = 0.5f)
                else -> CyanPrimary.copy(alpha = 0.55f)
            }
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = when (phase) {
                        CouncilPhase.COMPLETED -> Icons.Filled.CheckCircle
                        CouncilPhase.ERROR -> Icons.Filled.ErrorOutline
                        CouncilPhase.STOPPED -> Icons.Filled.WarningAmber
                        CouncilPhase.PHASE_3_CONSENSUS -> Icons.Filled.Gavel
                        CouncilPhase.PHASE_2_DEBATING -> Icons.Filled.Forum
                        else -> Icons.Filled.Psychology
                    },
                    contentDescription = null,
                    tint = when (phase) {
                        CouncilPhase.COMPLETED -> EmeraldAccent
                        CouncilPhase.ERROR -> ErrorCrimson
                        CouncilPhase.STOPPED -> AmberGold
                        else -> CyanPrimary
                    },
                    modifier = Modifier
                        .size(20.dp)
                        .alpha(if (isRunning) pulseAlpha else 1f)
                )
                Text(
                    text = phase.labelTh,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary
                )
            }

            if (isRunning) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = CyanPrimary,
                    trackColor = SurfaceContainerHigh
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                stages.forEach { (stepNum, label) ->
                    val active = phase.stepIndex == stepNum
                    val done = phase.stepIndex > stepNum || phase == CouncilPhase.COMPLETED
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(8.dp),
                        color = when {
                            done -> EmeraldContainer
                            active -> CyanContainer
                            else -> SurfaceDark
                        },
                        border = BorderStroke(
                            1.dp,
                            when {
                                done -> EmeraldAccent.copy(alpha = 0.5f)
                                active -> CyanPrimary
                                else -> BorderSubtle
                            }
                        )
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = when {
                                done -> EmeraldAccent
                                active -> CyanPrimary
                                else -> TextMuted
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConsensusSpotlightCard(
    consensus: ConsensusOutput,
    onCopied: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboardManager = LocalClipboardManager.current

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("consensus_spotlight_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceContainer),
        border = BorderStroke(
            1.5.dp,
            Brush.linearGradient(listOf(AmberGold, EmeraldAccent, CyanPrimary))
        )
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
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(AmberContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = AmberGold,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "FINAL CONSENSUS • มติสภา AI",
                            style = MaterialTheme.typography.titleMedium,
                            color = AmberGold
                        )
                        Text(
                            text = "หัวหน้าทีม: ${consensus.chairProvider.shortName} (${consensus.chairModelId})",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                IconButton(
                    onClick = {
                        clipboardManager.setText(AnnotatedString(consensus.content))
                        onCopied()
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("copy_consensus_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = stringResource(R.string.cd_copy_response),
                        tint = CyanPrimary
                    )
                }
            }

            if (!consensus.fallbackNotice.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = AmberContainer,
                    border = BorderStroke(1.dp, AmberGold.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.WarningAmber,
                            contentDescription = null,
                            tint = AmberGold,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = consensus.fallbackNotice,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                consensus.participatingProviders.forEach { provider ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = EmeraldContainer
                    ) {
                        Text(
                            text = "✓ ${provider.shortName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldAccent,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                consensus.unavailableProviders.forEach { (provider, _) ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = ErrorContainer
                    ) {
                        Text(
                            text = "✕ ${provider.shortName} ไม่พร้อม",
                            style = MaterialTheme.typography.labelSmall,
                            color = ErrorCrimson,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(BorderSubtle)
            )

            SelectionContainer {
                Text(
                    text = consensus.content,
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextPrimary
                )
            }
        }
    }
}

@Composable
fun MemberResultCard(
    output: MemberRoundOutput,
    onCopied: () -> Unit,
    defaultExpanded: Boolean = false,
    modifier: Modifier = Modifier
) {
    var expanded by remember(output) { mutableStateOf(defaultExpanded || output.isError) }
    val clipboardManager = LocalClipboardManager.current

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("member_result_${output.provider.id}_p${output.phaseNumber}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (output.isError) ErrorContainer.copy(alpha = 0.35f) else SurfaceContainer
        ),
        border = BorderStroke(
            1.dp,
            if (output.isError) ErrorCrimson.copy(alpha = 0.5f) else output.provider.accentColor.copy(alpha = 0.45f)
        )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(if (output.isError) ErrorCrimson else output.provider.accentColor)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "${output.provider.displayName} • ${output.roundLabel}",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )
                        Text(
                            text = if (output.isError) {
                                "ไม่สามารถตอบได้"
                            } else {
                                "${output.modelId} • ${output.latencyMs} ms"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (output.isError) ErrorCrimson else TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!output.isError && output.content.isNotBlank()) {
                        IconButton(
                            onClick = {
                                clipboardManager.setText(AnnotatedString(output.content))
                                onCopied()
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("copy_member_${output.provider.id}_p${output.phaseNumber}")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ContentCopy,
                                contentDescription = stringResource(R.string.cd_copy_response),
                                tint = CyanPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Icon(
                        imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = if (expanded) "ซ่อนรายละเอียด" else "แสดงรายละเอียด",
                        tint = TextSecondary,
                        modifier = Modifier.padding(4.dp)
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(top = 10.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(BorderSubtle)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    if (output.isError) {
                        Text(
                            text = output.errorReason ?: "เกิดข้อผิดพลาดระหว่างเรียก API",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ErrorCrimson
                        )
                    } else {
                        SelectionContainer {
                            Text(
                                text = output.content,
                                style = MaterialTheme.typography.bodyMedium,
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
fun ChatInputDock(
    prompt: String,
    roundCount: Int,
    isRunning: Boolean,
    onPromptChange: (String) -> Unit,
    onRoundCountChange: (Int) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    applyNavBarInsets: Boolean = true,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = SurfaceDark.copy(alpha = 0.98f),
        tonalElevation = 6.dp
    ) {
        Column(
            modifier = Modifier
                .then(if (applyNavBarInsets) Modifier.navigationBarsPadding() else Modifier)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "รอบประชุม:",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
                listOf(
                    1 to "1 รอบ (เร็ว)",
                    2 to "2 รอบ (แนะนำ)",
                    3 to "3 รอบ (ละเอียด)"
                ).forEach { (count, label) ->
                    FilterChip(
                        selected = roundCount == count,
                        onClick = { if (!isRunning) onRoundCountChange(count) },
                        enabled = !isRunning,
                        label = {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CyanContainer,
                            selectedLabelColor = CyanPrimary
                        ),
                        modifier = Modifier.testTag("round_chip_$count")
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = prompt,
                    onValueChange = onPromptChange,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("council_prompt_input"),
                    placeholder = {
                        Text(
                            text = "พิมพ์คำถาม วางข้อความยาว หรือโจทย์ที่ต้องการให้สภา AI ถกเถียง...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted
                        )
                    },
                    minLines = 1,
                    maxLines = 5,
                    enabled = !isRunning,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CyanPrimary,
                        unfocusedBorderColor = BorderBright,
                        focusedContainerColor = SurfaceContainer,
                        unfocusedContainerColor = SurfaceContainer,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    )
                )

                if (isRunning) {
                    Button(
                        onClick = onStop,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ErrorCrimson,
                            contentColor = TextPrimary
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .height(52.dp)
                            .testTag("stop_council_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.StopCircle,
                            contentDescription = stringResource(R.string.cd_stop_council)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("หยุด", fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    Button(
                        onClick = onSend,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanPrimary,
                            contentColor = VoidBackground
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .height(52.dp)
                            .testTag("send_council_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = stringResource(R.string.cd_send_prompt)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("ส่ง", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

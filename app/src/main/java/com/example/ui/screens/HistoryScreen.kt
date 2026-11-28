package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.CouncilSessionEntity
import com.example.ui.HistoryDetailUi
import com.example.ui.components.ConsensusSpotlightCard
import com.example.ui.components.MemberResultCard
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.ErrorCrimson
import com.example.ui.theme.SurfaceContainer
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VoidBackground
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(
    sessions: List<CouncilSessionEntity>,
    selectedDetail: HistoryDetailUi?,
    onOpenSession: (CouncilSessionEntity) -> Unit,
    onCloseDetail: () -> Unit,
    onDeleteSession: (Long) -> Unit,
    onRestartSession: (CouncilSessionEntity) -> Unit,
    onCopied: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(VoidBackground)
    ) {
        val isTwoPane = maxWidth >= 840.dp

        if (!isTwoPane && selectedDetail != null) {
            BackHandler(onBack = onCloseDetail)
            HistoryDetailPane(
                detail = selectedDetail,
                showBackButton = true,
                onBack = onCloseDetail,
                onRestart = { onRestartSession(selectedDetail.entity) },
                onDelete = { onDeleteSession(selectedDetail.entity.id) },
                onCopied = onCopied,
                modifier = Modifier.fillMaxSize()
            )
        } else if (isTwoPane) {
            Row(modifier = Modifier.fillMaxSize()) {
                HistoryListPane(
                    sessions = sessions,
                    selectedId = selectedDetail?.entity?.id,
                    onOpenSession = onOpenSession,
                    onDeleteSession = onDeleteSession,
                    onRestartSession = onRestartSession,
                    modifier = Modifier
                        .weight(0.42f)
                        .fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxSize()
                        .background(BorderSubtle)
                )
                if (selectedDetail != null) {
                    HistoryDetailPane(
                        detail = selectedDetail,
                        showBackButton = false,
                        onBack = onCloseDetail,
                        onRestart = { onRestartSession(selectedDetail.entity) },
                        onDelete = { onDeleteSession(selectedDetail.entity.id) },
                        onCopied = onCopied,
                        modifier = Modifier
                            .weight(0.58f)
                            .fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .weight(0.58f)
                            .fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "เลือกรายการประชุมทางซ้ายเพื่อดูรายละเอียดทั้งหมด",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted
                        )
                    }
                }
            }
        } else {
            HistoryListPane(
                sessions = sessions,
                selectedId = null,
                onOpenSession = onOpenSession,
                onDeleteSession = onDeleteSession,
                onRestartSession = onRestartSession,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun HistoryListPane(
    sessions: List<CouncilSessionEntity>,
    selectedId: Long?,
    onOpenSession: (CouncilSessionEntity) -> Unit,
    onDeleteSession: (Long) -> Unit,
    onRestartSession: (CouncilSessionEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val dateFormatter = remember {
        SimpleDateFormat("dd MMM yyyy • HH:mm", Locale.getDefault())
    }

    Column(modifier = modifier) {
        Surface(
            color = SurfaceDark,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "ประวัติการประชุม (ในเครื่อง)",
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Security,
                        contentDescription = null,
                        tint = CyanPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "จัดเก็บในเครื่องเท่านั้น ไม่ส่งต่อไปยังเซิร์ฟเวอร์ภายนอก",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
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

        if (sessions.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.History,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = "ยังไม่มีประวัติการประชุม",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "เมื่อสภา AI สรุปมติเสร็จสิ้น ระบบจะบันทึกไว้ให้เปิดดูหรือประชุมซ้ำได้ที่นี่",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(sessions, key = { it.id }) { session ->
                    val isSelected = selectedId == session.id
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onOpenSession(session) }
                            .testTag("history_item_${session.id}"),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) CyanContainer.copy(alpha = 0.45f) else SurfaceContainer
                        ),
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) CyanPrimary else BorderSubtle
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = session.prompt,
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )

                            Text(
                                text = session.consensusContent,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${dateFormatter.format(Date(session.createdAtMillis))} • ${session.roundCount} รอบ",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextMuted
                                )
                                Row {
                                    IconButton(
                                        onClick = { onRestartSession(session) },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("history_restart_${session.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Replay,
                                            contentDescription = stringResource(R.string.cd_restart_session),
                                            tint = CyanPrimary
                                        )
                                    }
                                    IconButton(
                                        onClick = { onDeleteSession(session.id) },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("history_delete_${session.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.DeleteOutline,
                                            contentDescription = stringResource(R.string.cd_delete_session),
                                            tint = ErrorCrimson
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryDetailPane(
    detail: HistoryDetailUi,
    showBackButton: Boolean,
    onBack: () -> Unit,
    onRestart: () -> Unit,
    onDelete: () -> Unit,
    onCopied: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.background(VoidBackground)) {
        Surface(color = SurfaceDark, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    if (showBackButton) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "กลับ",
                                tint = CyanPrimary
                            )
                        }
                    }
                    Text(
                        text = "รายละเอียดการประชุม",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onDelete,
                        border = BorderStroke(1.dp, ErrorCrimson.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ErrorCrimson)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("ลบ")
                    }
                    Button(
                        onClick = onRestart,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanPrimary,
                            contentColor = VoidBackground
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Replay,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("ประชุมใหม่")
                    }
                }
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
                    .fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = SurfaceContainer),
                        border = BorderStroke(1.dp, BorderSubtle)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = "คำถามตั้งต้น (${detail.decodedResult.roundCount} รอบ)",
                                style = MaterialTheme.typography.labelLarge,
                                color = CyanPrimary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = detail.decodedResult.prompt,
                                style = MaterialTheme.typography.bodyLarge,
                                color = TextPrimary
                            )
                        }
                    }
                }

                detail.decodedResult.consensus?.let { consensus ->
                    item {
                        ConsensusSpotlightCard(
                            consensus = consensus,
                            onCopied = { onCopied("Final Consensus") }
                        )
                    }
                }

                if (detail.decodedResult.phase1Outputs.isNotEmpty()) {
                    item {
                        Text(
                            text = "Phase 1 — วิเคราะห์อิสระ",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                    }
                    items(detail.decodedResult.phase1Outputs) { output ->
                        MemberResultCard(
                            output = output,
                            onCopied = { onCopied(output.provider.shortName) }
                        )
                    }
                }

                if (detail.decodedResult.phase2Outputs.isNotEmpty()) {
                    item {
                        Text(
                            text = "Phase 2 — ตรวจสอบและโต้แย้ง",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                    }
                    items(detail.decodedResult.phase2Outputs) { output ->
                        MemberResultCard(
                            output = output,
                            onCopied = { onCopied("${output.provider.shortName} (Phase 2)") }
                        )
                    }
                }
            }
        }
    }
}

package com.lw.ai.glasses.ui.imuparse

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.lw.ai.glasses.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImuParseScreen(
    onNavigateBack: () -> Unit,
    viewModel: ImuParseViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
        onResult = { uri -> viewModel.onVideoSelected(uri) },
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.imu_parse_title)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                },
            )
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp),
        ) {
            Text(
                text = stringResource(R.string.imu_parse_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text(
                        text = stringResource(R.string.imu_parse_selected_file),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Text(
                        text = uiState.videoFileName ?: stringResource(R.string.imu_parse_no_file),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { videoPickerLauncher.launch("video/mp4") },
                    modifier = Modifier.weight(1f),
                    enabled = !uiState.isParsing,
                ) {
                    Text(stringResource(R.string.imu_parse_pick_video))
                }
                Button(
                    onClick = { viewModel.parseSelectedVideo() },
                    modifier = Modifier.weight(1f),
                    enabled = uiState.videoFilePath != null && !uiState.isParsing,
                ) {
                    Text(stringResource(R.string.imu_parse_start))
                }
            }

            if (uiState.isParsing) {
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.padding(end = 12.dp))
                    Text(text = stringResource(R.string.imu_parse_in_progress))
                }
            }

            uiState.parseError?.let { error ->
                Spacer(Modifier.height(8.dp))
                Text(text = error, color = Color(0xFFE57373))
            }

            uiState.statusMessage?.let { message ->
                Spacer(Modifier.height(8.dp))
                Text(text = message, style = MaterialTheme.typography.bodySmall)
            }

            if (uiState.sampleCount > 0) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = stringResource(
                        R.string.imu_parse_preview_hint,
                        uiState.previewRows.size,
                        uiState.sampleCount,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                )
                Spacer(Modifier.height(8.dp))
                ImuDataTabRow(
                    selected = uiState.selectedTab,
                    onSelected = viewModel::onTabSelected,
                )
                Spacer(Modifier.height(8.dp))
                ImuPreviewTable(tab = uiState.selectedTab, rows = uiState.previewRows)
            }
        }
    }
}

@Composable
private fun ImuDataTabRow(
    selected: ImuDataTab,
    onSelected: (ImuDataTab) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = selected == ImuDataTab.TIMESTAMP,
            onClick = { onSelected(ImuDataTab.TIMESTAMP) },
            label = { Text(stringResource(R.string.imu_parse_tab_timestamp)) },
        )
        FilterChip(
            selected = selected == ImuDataTab.GYRO,
            onClick = { onSelected(ImuDataTab.GYRO) },
            label = { Text(stringResource(R.string.imu_parse_tab_gyro)) },
        )
        FilterChip(
            selected = selected == ImuDataTab.ACCEL,
            onClick = { onSelected(ImuDataTab.ACCEL) },
            label = { Text(stringResource(R.string.imu_parse_tab_accel)) },
        )
    }
}

@Composable
private fun ImuPreviewTable(tab: ImuDataTab, rows: List<ImuSamplePreview>) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item {
            ImuTableHeader(tab = tab)
        }
        items(rows, key = { it.index }) { row ->
            ImuTableRow(tab = tab, row = row)
        }
    }
}

@Composable
private fun ImuTableHeader(tab: ImuDataTab) {
    val text = when (tab) {
        ImuDataTab.TIMESTAMP -> stringResource(R.string.imu_parse_header_timestamp)
        ImuDataTab.GYRO -> stringResource(R.string.imu_parse_header_gyro)
        ImuDataTab.ACCEL -> stringResource(R.string.imu_parse_header_accel)
    }
    Text(
        text = text,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        fontFamily = FontFamily.Monospace,
        modifier = Modifier.padding(vertical = 4.dp),
    )
}

@Composable
private fun ImuTableRow(tab: ImuDataTab, row: ImuSamplePreview) {
    val line = when (tab) {
        ImuDataTab.TIMESTAMP ->
            "${row.index}\t${row.timestampNs}\t${row.relativeTimestampNs}\t${row.exposureTimeNs}\t${row.frameTimestampNs}"
        ImuDataTab.GYRO ->
            "${row.index}\t${row.gx}\t${row.gy}\t${row.gz}"
        ImuDataTab.ACCEL ->
            "${row.index}\t${row.ax}\t${row.ay}\t${row.az}"
    }
    Text(
        text = line,
        fontSize = 11.sp,
        fontFamily = FontFamily.Monospace,
        modifier = Modifier.fillMaxWidth(),
    )
}
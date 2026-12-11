package com.lw.ai.glasses.ui.imuparse

import BaseViewModel
import android.content.Context
import android.net.Uri
import androidx.lifecycle.viewModelScope
import com.blankj.utilcode.util.ToastUtils
import com.fission.wear.glasses.sdk.rtk.imu.RtkImuExportException
import com.fission.wear.glasses.sdk.rtk.imu.RtkImuMp4Parser
import com.fission.wear.glasses.sdk.rtk.imu.RtkImuVideoExporter
import com.lw.ai.glasses.R
import com.lw.ai.glasses.utils.getFileNameFromUri
import com.lw.ai.glasses.utils.getPathFromUri
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

@HiltViewModel
class ImuParseViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
) : BaseViewModel() {

    private val _uiState = MutableStateFlow(ImuParseUiState())
    val uiState = _uiState.asStateFlow()

    fun onVideoSelected(uri: Uri?) {
        if (uri == null) return
        viewModelScope.launch {
            val fileName = getFileNameFromUri(context, uri)
            val path = withContext(Dispatchers.IO) { getPathFromUri(context, uri) }
            if (path.isNullOrBlank()) {
                ToastUtils.showShort(context.getString(R.string.imu_parse_pick_file_failed))
                return@launch
            }
            _uiState.update {
                ImuParseUiState(
                    videoFileName = fileName,
                    videoFilePath = path,
                    statusMessage = context.getString(R.string.imu_parse_ready),
                )
            }
        }
    }

    fun onTabSelected(tab: ImuDataTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    /** 解析 MP4，导出 PixSmart 三文件，并保存 imu.csv 供预览。 */
    fun parseSelectedVideo() {
        val path = _uiState.value.videoFilePath ?: return
        val folderName = _uiState.value.videoFileName
            ?.substringBeforeLast('.')
            ?.ifBlank { "VIDEO_DATA" }
            ?: "VIDEO_DATA"
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isParsing = true,
                    parseError = null,
                    exportedCsvPath = null,
                    exportedPixSmartDir = null,
                    sampleCount = 0,
                    previewRows = emptyList(),
                    statusMessage = context.getString(R.string.imu_parse_in_progress),
                )
            }
            val previewLimit = _uiState.value.previewLimit
            val outcome = withContext(Dispatchers.IO) {
                runParseAndExport(path, folderName, previewLimit)
            }
            when (outcome) {
                is ParseOutcome.Failed -> {
                    _uiState.update {
                        it.copy(
                            isParsing = false,
                            parseError = outcome.message,
                            statusMessage = null,
                            parseDurationMs = outcome.parseDurationMs,
                            sampleCount = outcome.sampleCount,
                            previewRows = outcome.previewRows,
                        )
                    }
                }
                is ParseOutcome.Success -> {
                    val saved = outcome.dataset
                    _uiState.update {
                        it.copy(
                            isParsing = false,
                            parseError = null,
                            sampleCount = saved.size,
                            parseDurationMs = outcome.parseDurationMs,
                            previewRows = saved.buildPreview(it.previewLimit),
                            exportedCsvPath = outcome.csvPath,
                            exportedPixSmartDir = outcome.pixSmartDir,
                            statusMessage = context.getString(
                                R.string.imu_parse_success_full,
                                saved.size,
                                outcome.parseDurationMs,
                                outcome.pixSmartDir,
                                outcome.videoFrameCount,
                                outcome.csvPath,
                            ),
                        )
                    }
                }
            }
        }
    }

    private fun runParseAndExport(
        mp4Path: String,
        folderName: String,
        previewLimit: Int,
    ): ParseOutcome {
        val parseStart = System.currentTimeMillis()
        val samples = RtkImuMp4Parser.parse(mp4Path)
        val parseDurationMs = System.currentTimeMillis() - parseStart
        if (samples.isNullOrEmpty()) {
            return ParseOutcome.Failed(
                message = context.getString(R.string.imu_parse_failed),
                parseDurationMs = parseDurationMs,
            )
        }
        val dataset = samples.toCsvDataset(sourcePath = null)
        val previewRows = dataset.buildPreview(previewLimit)

        val outRoot = context.getExternalFilesDir(null) ?: context.filesDir
        val outDir = File(outRoot, "PixSmartExport/$folderName")
        val export = try {
            RtkImuVideoExporter.exportBlocking(
                mp4Path = mp4Path,
                outputDir = outDir,
                preParsedSamples = samples,
            )
        } catch (e: RtkImuExportException) {
            return ParseOutcome.Failed(
                message = e.toUserMessage(),
                parseDurationMs = parseDurationMs,
                sampleCount = samples.size,
                previewRows = previewRows,
            )
        }

        val csvPath = persistDatasetCsv(dataset, mp4Path)
        if (csvPath == null) {
            return ParseOutcome.Failed(
                message = context.getString(R.string.imu_parse_export_failed),
                parseDurationMs = parseDurationMs,
                sampleCount = samples.size,
                previewRows = previewRows,
            )
        }

        return ParseOutcome.Success(
            dataset = dataset.copy(sourcePath = csvPath),
            csvPath = csvPath,
            pixSmartDir = export.outputDir.absolutePath,
            videoFrameCount = export.videoFrameCount,
            parseDurationMs = parseDurationMs,
        )
    }

    private fun RtkImuExportException.toUserMessage(): String = when (this) {
        is RtkImuExportException.InvalidVideoPath,
        is RtkImuExportException.NoImuData,
        -> context.getString(R.string.imu_parse_failed)
        is RtkImuExportException.NoVideoFrameTimestamps ->
            context.getString(R.string.imu_parse_export_pixsmart_failed_no_frame_ts)
        is RtkImuExportException.VideoFrameCountMismatch ->
            context.getString(
                R.string.imu_parse_export_pixsmart_failed_frame_mismatch,
                imuFrameLines,
                mp4FrameCount,
            )
        is RtkImuExportException.InsufficientImuMargin ->
            context.getString(R.string.imu_parse_export_pixsmart_failed_margin)
        is RtkImuExportException.VideoTrackUnreadable ->
            context.getString(R.string.imu_parse_export_pixsmart_failed_no_video_track)
        is RtkImuExportException.OutputDirNotWritable ->
            context.getString(R.string.imu_parse_export_pixsmart_failed_io, message)
        is RtkImuExportException.IoFailure ->
            context.getString(
                R.string.imu_parse_export_pixsmart_failed_io,
                cause?.message ?: message,
            )
    }

    private fun persistDatasetCsv(dataset: ImuCsvDataset, mp4Path: String): String? {
        val baseName = File(mp4Path).nameWithoutExtension.ifBlank { "imu" }
        val outDir = context.getExternalFilesDir(null) ?: context.filesDir
        val outFile = File(outDir, "${baseName}_imu.csv")
        return if (ImuCsvDataset.writeFile(dataset, outFile)) outFile.absolutePath else null
    }

    private fun List<RtkImuMp4Parser.Sample>.toCsvDataset(sourcePath: String?): ImuCsvDataset {
        val rows = map {
            ImuCsvRow(
                timestampNs = it.timestampNs,
                gx = it.gx,
                gy = it.gy,
                gz = it.gz,
                ax = it.ax,
                ay = it.ay,
                az = it.az,
                exposureTimeNs = it.exposureTimeNs,
                frameTimestampNs = it.frameTimestampNs,
            )
        }
        return ImuCsvDataset(rows, sourcePath)
    }

    private sealed class ParseOutcome {
        data class Success(
            val dataset: ImuCsvDataset,
            val csvPath: String,
            val pixSmartDir: String,
            val videoFrameCount: Int,
            val parseDurationMs: Long,
        ) : ParseOutcome()

        data class Failed(
            val message: String,
            val parseDurationMs: Long,
            val sampleCount: Int = 0,
            val previewRows: List<ImuSamplePreview> = emptyList(),
        ) : ParseOutcome()
    }
}
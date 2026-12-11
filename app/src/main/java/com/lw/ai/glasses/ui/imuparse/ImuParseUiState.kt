package com.lw.ai.glasses.ui.imuparse

enum class ImuDataTab {
    TIMESTAMP,
    GYRO,
    ACCEL,
}

data class ImuSamplePreview(
    val index: Int,
    val timestampNs: Long,
    val relativeTimestampNs: Long,
    val gx: Float,
    val gy: Float,
    val gz: Float,
    val ax: Float,
    val ay: Float,
    val az: Float,
    val exposureTimeNs: Long,
    val frameTimestampNs: Long = 0L,
)

data class ImuParseUiState(
    val videoFileName: String? = null,
    val videoFilePath: String? = null,
    val isParsing: Boolean = false,
    val parseError: String? = null,
    val sampleCount: Int = 0,
    val parseDurationMs: Long = 0,
    val selectedTab: ImuDataTab = ImuDataTab.TIMESTAMP,
    val previewRows: List<ImuSamplePreview> = emptyList(),
    val previewLimit: Int = 100,
    val exportedCsvPath: String? = null,
    val exportedPixSmartDir: String? = null,
    val statusMessage: String? = null,
)
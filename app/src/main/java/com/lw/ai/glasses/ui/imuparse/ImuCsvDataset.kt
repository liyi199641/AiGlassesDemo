package com.lw.ai.glasses.ui.imuparse

import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileReader
import java.io.FileWriter
import java.util.Locale

data class ImuCsvRow(
    val timestampNs: Long,
    val gx: Float,
    val gy: Float,
    val gz: Float,
    val ax: Float,
    val ay: Float,
    val az: Float,
    val exposureTimeNs: Long,
    /** 视频帧绝对时间（ns）；0 表示非视频帧样本。 */
    val frameTimestampNs: Long,
)

data class ImuCsvDataset(
    val rows: List<ImuCsvRow>,
    val sourcePath: String? = null,
) {
    val size: Int get() = rows.size

    fun allImuRowsForExport(): List<ImuCsvRow> = rows

    fun sortedByTimestamp(): ImuCsvDataset {
        if (rows.size <= 1) return this
        for (i in 1 until rows.size) {
            if (rows[i].timestampNs < rows[i - 1].timestampNs) {
                return copy(rows = rows.sortedBy { it.timestampNs }, sourcePath = sourcePath)
            }
        }
        return this
    }

    /** `frame_timestamp_ns != 0` 的样本对应视频帧，用于 `data_video.txt`。 */
    fun buildVideoFrameLines(): List<Pair<Long, Long>>? {
        val framed = rows.filter { it.frameTimestampNs != 0L }
        if (framed.isEmpty()) return null
        return framed
            .sortedBy { it.frameTimestampNs }
            .distinctBy { it.frameTimestampNs }
            .map { it.frameTimestampNs to it.exposureTimeNs }
    }

    /**
     * 六轴时间范围应包住视频帧时间轴；首尾保留一定预卷/尾缓冲。
     * PixSmart PDF 建议 ≥50ms；固件常见 43ms，个别片预卷约 30ms（六轴初始化晚于开录）。
     */
    fun imuCoversVideoFrames(
        videoFrames: List<Pair<Long, Long>>,
        minMarginNs: Long = 30_000_000L,
    ): Boolean {
        if (rows.isEmpty() || videoFrames.isEmpty()) return false
        val firstFrameNs = videoFrames.first().first
        val lastFrameNs = videoFrames.last().first
        val imuFirstNs = rows.first().timestampNs
        val imuLastNs = rows.last().timestampNs
        return imuFirstNs + minMarginNs <= firstFrameNs &&
            imuLastNs >= lastFrameNs + minMarginNs
    }

    fun buildPreview(limit: Int): List<ImuSamplePreview> {
        if (rows.isEmpty()) return emptyList()
        val firstTs = rows.first().timestampNs
        return rows.take(limit).mapIndexed { index, row ->
            ImuSamplePreview(
                index = index,
                timestampNs = row.timestampNs,
                relativeTimestampNs = row.timestampNs - firstTs,
                gx = row.gx,
                gy = row.gy,
                gz = row.gz,
                ax = row.ax,
                ay = row.ay,
                az = row.az,
                exposureTimeNs = row.exposureTimeNs,
                frameTimestampNs = row.frameTimestampNs,
            )
        }
    }

    companion object {
        const val HEADER =
            "timestamp_ns,gx,gy,gz,ax,ay,az,exposure_time_ns,frame_timestamp_ns"

        fun parseFile(path: String): ImuCsvDataset? {
            val file = File(path)
            if (!file.isFile) return null
            return try {
                parseReader(BufferedReader(FileReader(file)), path)
            } catch (_: Exception) {
                null
            }
        }

        fun parseReader(reader: BufferedReader, sourcePath: String? = null): ImuCsvDataset? {
            return try {
                reader.use { buffered ->
                    val lines = buffered.readLines().filter { it.isNotBlank() }
                    if (lines.isEmpty()) return null
                    if (!lines.first().trim().equals(HEADER, ignoreCase = true)) return null
                    val rows = lines.drop(1).mapNotNull { line -> parseLine(line) }
                    if (rows.isEmpty()) null else ImuCsvDataset(rows, sourcePath)
                }
            } catch (_: Exception) {
                null
            }
        }

        fun writeFile(dataset: ImuCsvDataset, file: File): Boolean {
            return try {
                BufferedWriter(FileWriter(file)).use { writer ->
                    writer.write("$HEADER\n")
                    dataset.rows.forEach { row ->
                        writer.write(
                            String.format(
                                Locale.US,
                                "%d,%f,%f,%f,%f,%f,%f,%d,%d\n",
                                row.timestampNs,
                                row.gx,
                                row.gy,
                                row.gz,
                                row.ax,
                                row.ay,
                                row.az,
                                row.exposureTimeNs,
                                row.frameTimestampNs,
                            ),
                        )
                    }
                }
                true
            } catch (_: Exception) {
                false
            }
        }

        private fun parseLine(line: String): ImuCsvRow? {
            val parts = line.split(',')
            if (parts.size != 9) return null
            return try {
                ImuCsvRow(
                    timestampNs = parts[0].trim().toLong(),
                    gx = parts[1].trim().toFloat(),
                    gy = parts[2].trim().toFloat(),
                    gz = parts[3].trim().toFloat(),
                    ax = parts[4].trim().toFloat(),
                    ay = parts[5].trim().toFloat(),
                    az = parts[6].trim().toFloat(),
                    exposureTimeNs = parts[7].trim().toLong(),
                    frameTimestampNs = parts[8].trim().toLong(),
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}
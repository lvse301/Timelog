package com.example.timelog.ui.screen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.timelog.util.BinData
import com.example.timelog.util.ProbabilityFilter
import com.example.timelog.util.StatMode
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow

/**
 * 纵向柱状图：Y轴为一天时间（00:00 顶部 → 24:00 底部），X轴为频次。
 *
 * 设计要点：
 * - 数据聚合粒度(bin) 与 Y 轴标签步长 完全独立。
 * - 标签步长根据当前可视时间跨度自动选择（≥6h→60min，1~6h→15min，20~60min→5min，<20min→1min）。
 * - 最大缩放 144 倍：可视跨度最小约 10 分钟，能触发 1 分钟标签步长。
 * - 标签防重叠：屏幕上相邻标签 Y 距离 < 36dp 时跳过该标签。
 * - 手势过程中只实时重绘柱子，标签在手势结束后才刷新（避免抖动）。
 * - 点击柱子弹出气泡，展示该 bin 的准确时间区间与频次。
 * - 无文字处绘制短刻度线。
 */

/** 最大缩放倍数：24 小时 / 144 ≈ 10 分钟可视跨度 */
private const val MAX_SCALE = 144f

@Composable
fun VerticalBarChart(
    binDataList: List<BinData>,
    statMode: StatMode,
    probabilityFilter: ProbabilityFilter = ProbabilityFilter.ALL,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current

    // 实时值（手势过程中用于柱子/滚动条）
    var liveScale by remember { mutableFloatStateOf(1f) }
    var liveOffset by remember { mutableFloatStateOf(0f) }

    // 稳定值（仅手势结束后更新，用于标签）
    var stableScale by remember { mutableFloatStateOf(1f) }
    var stableOffset by remember { mutableFloatStateOf(0f) }

    // 点击选中的 bin 用于气泡展示
    var tooltipBinIndex by remember { mutableIntStateOf(-1) }

    val minLabelDistancePx = with(density) { 36.dp.toPx() }

    // 概率固定配色：红色 = 是，绿色 = 否
    val yesColor = Color(0xFFE53935)
    val yesSelectedColor = Color(0xFFB71C1C)
    val noColor = Color(0xFF43A047)
    val noSelectedColor = Color(0xFF1B5E20)
    val gridColor = Color(0xFFEEEEEE)
    val tickColor = Color(0xFFBDBDBD)
    val axisColor = Color(0xFF9E9E9E)
    val labelColor = Color(0xFF616161)
    val bubbleBg = Color(0xE6000000)

    Canvas(
        modifier = modifier
            .background(Color.White)
            .pointerInput(binDataList.size) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downY = down.position.y
                    val initialScale = liveScale
                    val initialOffset = liveOffset

                    val topPad = with(density) { 12.dp.toPx() }
                    val bottomPad = with(density) { 12.dp.toPx() }
                    val chartHeightPx = size.height - topPad - bottomPad

                    var startedPinch = false
                    var startDist = 0f
                    var hasMoved = false

                    while (true) {
                        val event = awaitPointerEvent()
                        val changes = event.changes

                        if (changes.size >= 2 && !startedPinch) {
                            startedPinch = true
                            val dx = changes[0].position.x - changes[1].position.x
                            val dy = changes[0].position.y - changes[1].position.y
                            startDist = hypot(dx, dy)
                        }

                        if (startedPinch && changes.size >= 2) {
                            val dx = changes[0].position.x - changes[1].position.x
                            val dy = changes[0].position.y - changes[1].position.y
                            val dist = hypot(dx, dy)
                            // 放大系数做 1.5 次幂，让单次捏合更容易放大到分钟级
                            val ratio = (dist / startDist).coerceAtLeast(0.05f)
                            val zoom = (initialScale * ratio.pow(1.5f)).coerceIn(1f, MAX_SCALE)
                            val oldPxPerHour = chartHeightPx / 24f * initialScale
                            val newPxPerHour = chartHeightPx / 24f * zoom
                            val centroidY = (changes[0].position.y + changes[1].position.y) / 2f
                            val contentOffsetAtCentroid = initialOffset + (centroidY - topPad)
                            val newOffset = contentOffsetAtCentroid * (newPxPerHour / oldPxPerHour) - (centroidY - topPad)
                            liveScale = zoom
                            liveOffset = newOffset.coerceIn(0f, (24f * newPxPerHour - chartHeightPx).coerceAtLeast(0f))
                        } else if (!startedPinch && changes.size == 1) {
                            val dy = changes[0].position.y - downY
                            if (abs(dy) > with(density) { 6.dp.toPx() }) hasMoved = true
                            val pxPerHour = chartHeightPx / 24f * initialScale
                            val maxOff = (24f * pxPerHour - chartHeightPx).coerceAtLeast(0f)
                            liveOffset = (initialOffset - dy).coerceIn(0f, maxOff)
                        }

                        if (changes.all { !it.pressed }) break
                    }

                    // 手势结束：提交稳定值，用于标签渲染
                    stableScale = liveScale
                    stableOffset = liveOffset

                    // 单击：定位点击的 bin
                    if (!hasMoved && !startedPinch) {
                        val pxPerHour = chartHeightPx / 24f * liveScale
                        val binCount = binDataList.size
                        if (binCount > 0) {
                            val binPx = 24f * pxPerHour / binCount
                            val contentY = downY - topPad + liveOffset
                            val idx = (contentY / binPx).toInt()
                            tooltipBinIndex = if (idx in 0 until binCount) idx else -1
                        } else {
                            tooltipBinIndex = -1
                        }
                    }
                }
            }
    ) {
        val labelWidth = 46.dp.toPx()
        val topPad = 12.dp.toPx()
        val bottomPad = 12.dp.toPx()
        val chartTop = topPad
        val chartBottom = size.height - bottomPad
        val chartHeight = (chartBottom - chartTop).coerceAtLeast(1f)

        // ---------- 柱子用实时值 ----------
        val livePxPerHour = chartHeight / 24f * liveScale
        val liveMaxOffset = (24f * livePxPerHour - chartHeight).coerceAtLeast(0f)
        val liveOff = liveOffset.coerceIn(0f, liveMaxOffset)

        // ---------- 标签用稳定值 ----------
        val stablePxPerHour = chartHeight / 24f * stableScale
        val stableMaxOffset = (24f * stablePxPerHour - chartHeight).coerceAtLeast(0f)
        val stableOff = stableOffset.coerceIn(0f, stableMaxOffset)
        val visibleHours = chartHeight / stablePxPerHour
        val labelStepMinutes = when {
            visibleHours >= 6f -> 60
            visibleHours >= 1f -> 15
            visibleHours >= 20f / 60f -> 5
            else -> 1
        }

        val hourLabelStyle = TextStyle(fontSize = 11.sp, color = labelColor)
        val tickHalfWidth = 6.dp.toPx()

        // ---------- 小时刻度线（始终按整点画网格）----------
        for (hour in 0..24) {
            val y = chartTop + hour * stablePxPerHour - stableOff
            if (y < chartTop - 4f || y > chartBottom + 4f) continue
            drawLine(
                color = if (hour % 6 == 0) axisColor else gridColor,
                start = Offset(labelWidth, y),
                end = Offset(size.width, y),
                strokeWidth = if (hour % 6 == 0) 1.5f else 1f
            )
        }

        // ---------- 短刻度线（在每个标签步长位置都画短标记）----------
        val startMinLabel = (stableOff / stablePxPerHour * 60f).toInt()
        val endMinLabel = ((stableOff + chartHeight) / stablePxPerHour * 60f).toInt()
        val alignedStart = (startMinLabel / labelStepMinutes) * labelStepMinutes
        var m = alignedStart
        while (m <= endMinLabel + labelStepMinutes) {
            val y = chartTop + (m / 60f) * stablePxPerHour - stableOff
            if (y in chartTop..chartBottom) {
                drawLine(
                    color = tickColor,
                    start = Offset(labelWidth - tickHalfWidth, y),
                    end = Offset(labelWidth, y),
                    strokeWidth = 1f
                )
            }
            m += labelStepMinutes
        }

        // ---------- Y 轴标签（防重叠，仅手势结束后刷新）----------
        var lastLabelY = Float.NEGATIVE_INFINITY
        m = alignedStart
        while (m <= endMinLabel + labelStepMinutes) {
            val y = chartTop + (m / 60f) * stablePxPerHour - stableOff
            if (y < chartTop - 4f || y > chartBottom + 4f) {
                m += labelStepMinutes
                continue
            }
            if (y - lastLabelY < minLabelDistancePx) {
                // 与上一个标签过近，跳过文字（短刻度已画）
                m += labelStepMinutes
                continue
            }
            val label = formatMinutesOfDay(m)
            val layout = textMeasurer.measure(label, hourLabelStyle)
            drawText(
                textLayoutResult = layout,
                topLeft = Offset(
                    x = labelWidth - layout.size.width - 8.dp.toPx(),
                    y = y - layout.size.height / 2f
                )
            )
            lastLabelY = y
            m += labelStepMinutes
        }

        // 左侧 Y 轴竖线
        drawLine(
            color = axisColor,
            start = Offset(labelWidth, chartTop),
            end = Offset(labelWidth, chartBottom),
            strokeWidth = 1.5f
        )

        if (binDataList.isEmpty()) {
            val empty = textMeasurer.measure("暂无数据", TextStyle(fontSize = 14.sp, color = labelColor))
            drawText(
                textLayoutResult = empty,
                topLeft = Offset(
                    x = (labelWidth + size.width) / 2f - empty.size.width / 2f,
                    y = chartTop + chartHeight / 2f - empty.size.height / 2f
                )
            )
            return@Canvas
        }

        // ---------- 柱子 ----------
        // 全部模式：同一分箱内红（是）、绿（否）并排分组；单系列时仅一根
        val maxValue = when (probabilityFilter) {
            ProbabilityFilter.ALL -> binDataList.maxOfOrNull {
                max(seriesValue(it, statMode, true), seriesValue(it, statMode, false))
            } ?: 0f

            ProbabilityFilter.YES -> binDataList.maxOfOrNull {
                seriesValue(it, statMode, true)
            } ?: 0f

            ProbabilityFilter.NO -> binDataList.maxOfOrNull {
                seriesValue(it, statMode, false)
            } ?: 0f
        }
        val binPx = 24f * livePxPerHour / binDataList.size
        val barStartX = labelWidth + 4.dp.toPx()
        val barMaxWidth = size.width - barStartX - 36.dp.toPx()
        val radius = CornerRadius(2.dp.toPx())
        val minBarWidth = 2.dp.toPx()
        // 并排两柱之间的固定间隙，避免柱子互相覆盖
        val groupGap = 3.dp.toPx()
        val eachBarMaxWidth = ((barMaxWidth - groupGap) / 2f).coerceAtLeast(0f)
        fun barWidth(value: Float, maxWidth: Float): Float =
            if (maxValue > 0f) {
                (value / maxValue * maxWidth).coerceAtLeast(minBarWidth)
            } else {
                0f
            }

        binDataList.forEachIndexed { index, bin ->
            val top = chartTop + index * binPx - liveOff
            val bottom = top + binPx
            if (bottom < chartTop || top > chartBottom) return@forEachIndexed
            val drawTop = top.coerceAtLeast(chartTop) + 0.5f
            val drawBottom = bottom.coerceAtMost(chartBottom) - 0.5f
            if (drawBottom <= drawTop) return@forEachIndexed
            val barHeight = drawBottom - drawTop
            val selected = index == tooltipBinIndex

            if (probabilityFilter == ProbabilityFilter.ALL) {
                // 并排分组：左绿（否），右红（是）
                val positiveValue = seriesValue(bin, statMode, true)
                val negativeValue = seriesValue(bin, statMode, false)

                if (negativeValue > 0f) {
                    drawRoundRect(
                        color = if (selected) noSelectedColor else noColor,
                        topLeft = Offset(barStartX, drawTop),
                        size = Size(barWidth(negativeValue, eachBarMaxWidth), barHeight),
                        cornerRadius = radius
                    )
                }
                if (positiveValue > 0f) {
                    drawRoundRect(
                        color = if (selected) yesSelectedColor else yesColor,
                        topLeft = Offset(barStartX + eachBarMaxWidth + groupGap, drawTop),
                        size = Size(barWidth(positiveValue, eachBarMaxWidth), barHeight),
                        cornerRadius = radius
                    )
                }
            } else {
                val value = valueOf(bin, statMode, probabilityFilter)
                if (value <= 0f) return@forEachIndexed
                val color = if (probabilityFilter == ProbabilityFilter.YES) {
                    if (selected) yesSelectedColor else yesColor
                } else {
                    if (selected) noSelectedColor else noColor
                }
                drawRoundRect(
                    color = color,
                    topLeft = Offset(barStartX, drawTop),
                    size = Size(barWidth(value, barMaxWidth), barHeight),
                    cornerRadius = radius
                )
            }
        }

        // ---------- 点击气泡 ----------
        if (tooltipBinIndex in binDataList.indices) {
            val bin = binDataList[tooltipBinIndex]
            val startLbl = formatMinutesOfDay((bin.startTimeMs / 60000L).toInt())
            val endLbl = formatMinutesOfDay((bin.endTimeMs / 60000L).toInt())
            val lines = mutableListOf(
                "时间: $startLbl ~ $endLbl",
                "频次: ${valueText(valueOf(bin, statMode, probabilityFilter), statMode)}"
            )
            // 全部模式下补充两个系列的明细
            if (probabilityFilter == ProbabilityFilter.ALL) {
                lines.add("是: ${countText(bin.positiveCount, bin.positiveRatio, statMode)}")
                lines.add("否: ${countText(bin.negativeCount, bin.negativeRatio, statMode)}")
            }

            val textStyle = TextStyle(fontSize = 12.sp, color = Color.White)
            val lineLayouts = lines.map { textMeasurer.measure(it, textStyle) }
            val lineHeight = lineLayouts.first().size.height
            val textW = lineLayouts.maxOf { it.size.width }
            val padX = 10.dp.toPx()
            val padY = 6.dp.toPx()
            val bubbleW = textW + padX * 2
            val bubbleH = lineHeight * lines.size + padY * 2

            val binCenterY = chartTop + (tooltipBinIndex + 0.5f) * binPx - liveOff
            var by = (binCenterY - bubbleH / 2f)
            by = by.coerceIn(chartTop, (chartBottom - bubbleH).coerceAtLeast(chartTop))
            val bx = (labelWidth + 6.dp.toPx()).coerceAtMost(size.width - bubbleW - 6.dp.toPx())

            drawRoundRect(
                color = bubbleBg,
                topLeft = Offset(bx, by),
                size = Size(bubbleW, bubbleH),
                cornerRadius = CornerRadius(6.dp.toPx())
            )
            lineLayouts.forEachIndexed { i, layout ->
                drawText(
                    textLayoutResult = layout,
                    topLeft = Offset(bx + padX, by + padY + i * lineHeight)
                )
            }
        }

        // ---------- 右侧滚动条 ----------
        if (liveMaxOffset > 0f) {
            val trackHeight = chartHeight
            val thumbHeight = (trackHeight * chartHeight / (24f * livePxPerHour)).coerceAtLeast(24.dp.toPx())
            val thumbTop = chartTop + (trackHeight - thumbHeight) * (liveOff / liveMaxOffset)
            drawRoundRect(
                color = Color(0x33000000),
                topLeft = Offset(size.width - 4.dp.toPx(), thumbTop),
                size = Size(3.dp.toPx(), thumbHeight),
                cornerRadius = CornerRadius(2.dp.toPx())
            )
        }

        // ---------- X 轴最大值提示 ----------
        if (maxValue > 0f) {
            val maxLabel = when (statMode) {
                StatMode.COUNT -> "最大 ${maxValue.toInt()}"
                StatMode.RATIO -> String.format("最大 %.1f%%", maxValue * 100)
            }
            val maxLayout = textMeasurer.measure(maxLabel, TextStyle(fontSize = 10.sp, color = labelColor))
            drawText(
                textLayoutResult = maxLayout,
                topLeft = Offset(size.width - maxLayout.size.width - 8.dp.toPx(), chartTop)
            )
        }

        // ---------- 图例（固定右下角）----------
        val legendItems = when (probabilityFilter) {
            ProbabilityFilter.ALL -> listOf("是" to yesColor, "否" to noColor)
            ProbabilityFilter.YES -> listOf("是" to yesColor)
            ProbabilityFilter.NO -> listOf("否" to noColor)
        }
        val legendStyle = TextStyle(fontSize = 11.sp, color = labelColor)
        val swatchSize = 8.dp.toPx()
        val swatchGap = 4.dp.toPx()
        val itemGap = 10.dp.toPx()
        val legendLayouts = legendItems.map { (name, _) -> textMeasurer.measure(name, legendStyle) }
        val legendTextsWidth = legendLayouts.fold(0f) { acc, layout -> acc + layout.size.width }
        val legendWidth = legendLayouts.size * (swatchSize + swatchGap) + legendTextsWidth +
            itemGap * (legendItems.size - 1).coerceAtLeast(0)
        val legendHeight = max(
            swatchSize,
            legendLayouts.maxOfOrNull { it.size.height.toFloat() } ?: swatchSize
        )
        var legendX = size.width - legendWidth - 12.dp.toPx()
        val legendY = chartBottom - legendHeight - 8.dp.toPx()
        legendItems.forEachIndexed { i, (_, color) ->
            drawRect(
                color = color,
                topLeft = Offset(legendX, legendY + (legendHeight - swatchSize) / 2f),
                size = Size(swatchSize, swatchSize)
            )
            legendX += swatchSize + swatchGap
            drawText(
                textLayoutResult = legendLayouts[i],
                topLeft = Offset(legendX, legendY + (legendHeight - legendLayouts[i].size.height) / 2f)
            )
            legendX += legendLayouts[i].size.width + itemGap
        }
    }
}

private fun valueOf(
    bin: BinData,
    statMode: StatMode,
    probabilityFilter: ProbabilityFilter
): Float = when (probabilityFilter) {
    ProbabilityFilter.ALL -> seriesValue(bin, statMode, true) + seriesValue(bin, statMode, false)
    ProbabilityFilter.YES -> seriesValue(bin, statMode, true)
    ProbabilityFilter.NO -> seriesValue(bin, statMode, false)
}

private fun seriesValue(bin: BinData, statMode: StatMode, positive: Boolean): Float =
    when (statMode) {
        StatMode.COUNT ->
            (if (positive) bin.positiveCount else bin.negativeCount).toFloat()

        StatMode.RATIO -> if (positive) bin.positiveRatio else bin.negativeRatio
    }

private fun valueText(value: Float, statMode: StatMode): String = when (statMode) {
    StatMode.COUNT -> "${value.toInt()} 次"
    StatMode.RATIO -> String.format("%.2f%%", value * 100)
}

private fun countText(count: Int, ratio: Float, statMode: StatMode): String = when (statMode) {
    StatMode.COUNT -> "$count 次"
    StatMode.RATIO -> String.format("%.2f%%", ratio * 100)
}

/** 把一天内的分钟数格式化为 HH:mm */
private fun formatMinutesOfDay(totalMinutes: Int): String {
    val m = ((totalMinutes % (24 * 60)) + 24 * 60) % (24 * 60)
    val h = m / 60
    val mm = m % 60
    return String.format("%02d:%02d", h, mm)
}

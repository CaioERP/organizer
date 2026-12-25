package com.personalorganizer.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import com.personalorganizer.R
import com.personalorganizer.ui.theme.OrganizerTextStyles
import com.personalorganizer.ui.theme.Space
import com.personalorganizer.ui.theme.organizerColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

private val PlotMinHeight = 180.dp
private val GridStroke = 1.dp
private val LineStroke = 2.5.dp
private val DotSize = 4.dp
private val RecordSize = 7.dp
private val RecordOutline = 1.5.dp
private val SelectedSize = 12.dp

/** A partir desta escala de fonte, o eixo mostra só a primeira e a última data. */
private const val LARGE_FONT_SCALE = 1.3f
private const val MAX_DATE_LABELS = 4

private val PtBr = Locale.forLanguageTag("pt-BR")
private val DayMonth = DateTimeFormatter.ofPattern("dd/MM", PtBr)
private val MonthYear = DateTimeFormatter.ofPattern("MM/yy", PtBr)
private val FullDate = DateTimeFormatter.ofPattern("dd/MM/yyyy", PtBr)

/** Rótulo do eixo X e o espaço que ocupa, em pixels do desenho. */
internal data class ChartLabel(val text: String, val left: Float, val right: Float)

/** Só para testes: o texto do Canvas não aparece na árvore de acessibilidade. */
internal val LineChartDateLabels = SemanticsPropertyKey<List<ChartLabel>>("LineChartDateLabels")
internal val LineChartPoints = SemanticsPropertyKey<List<LinePoint>>("LineChartPoints")
internal val LineChartRecordIndex = SemanticsPropertyKey<Int?>("LineChartRecordIndex")
internal val LineChartTickLabels = SemanticsPropertyKey<List<ChartLabel>>("LineChartTickLabels")
internal val LineChartRecordLabel = SemanticsPropertyKey<ChartLabel?>("LineChartRecordLabel")

/**
 * Gráfico de um valor ao longo do tempo. [points] vem em ordem de data e [recordIndex] aponta o
 * ponto destacado. Sem nenhum valor, não desenha nada: o vazio é de quem chama.
 *
 * Para o TalkBack é um nó só, lido por [description]; nada depende do toque, então quem chama deve
 * mostrar os mesmos dados em lista.
 */
@Composable
fun LineChart(
    title: String,
    points: List<LinePoint>,
    recordIndex: Int?,
    formatValue: (Float) -> String,
    description: String,
    modifier: Modifier = Modifier,
    singlePointHint: String? = null,
    axisScale: AxisScale = AxisScale.NUMERIC,
) {
    val present = remember(points) { points.indices.filter { points[it].hasFiniteValue() } }
    if (present.isEmpty()) return

    val colors = MaterialTheme.organizerColors
    val single = present.size == 1
    var tapped by remember(points) { mutableStateOf<Int?>(null) }
    val shown = if (single) present.single() else tapped
    val readout = shown?.let { index ->
        val point = points[index]
        stringResource(
            R.string.line_chart_value_date,
            formatValue(checkNotNull(point.value)),
            FullDate.format(point.day),
        )
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clearAndSetSemantics { contentDescription = description },
        shape = MaterialTheme.shapes.medium,
        color = colors.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(Space.l)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = colors.ink)
            // A linha existe mesmo vazia para o gráfico não pular no toque.
            Text(
                text = readout.orEmpty(),
                style = MaterialTheme.typography.bodyMedium.merge(OrganizerTextStyles.numeric),
                color = colors.ink,
            )
            Plot(
                points = points,
                recordIndex = recordIndex,
                formatValue = formatValue,
                axisScale = axisScale,
                selected = tapped,
                onSelect = { tapped = if (single || it == tapped) null else it },
            )
            if (single && singlePointHint != null) {
                Text(
                    text = singlePointHint,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.soft,
                    modifier = Modifier.padding(top = Space.s),
                )
            }
        }
    }
}

@Composable
private fun Plot(
    points: List<LinePoint>,
    recordIndex: Int?,
    formatValue: (Float) -> String,
    axisScale: AxisScale,
    selected: Int?,
    onSelect: (Int) -> Unit,
) {
    val colors = MaterialTheme.organizerColors
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.merge(OrganizerTextStyles.numeric)
    // Os rótulos crescem com a fonte, então a altura mínima cresce junto.
    val height = max(PlotMinHeight, with(density) { labelStyle.lineHeight.toDp() } * 8)

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = constraints.maxWidth.toFloat()
        val geometry = remember(points, recordIndex, formatValue, axisScale, width, height, density, labelStyle) {
            geometry(points, recordIndex, formatValue, axisScale, width, height, density, measurer, labelStyle)
        }
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(height)
                .semantics {
                    this[LineChartDateLabels] = geometry.dateLabels.map { it.bounds }
                    this[LineChartPoints] = points
                    this[LineChartRecordIndex] = recordIndex
                    this[LineChartTickLabels] = geometry.ticks.mapNotNull { it.label?.bounds }
                    this[LineChartRecordLabel] = geometry.record?.label?.bounds
                }
                .pointerInput(geometry, onSelect) {
                    detectTapGestures { tap ->
                        geometry.dots.keys.minByOrNull { abs(geometry.dots.getValue(it).x - tap.x) }
                            ?.let(onSelect)
                    }
                },
        ) {
            val grid = GridStroke.toPx()
            geometry.ticks.forEach { tick ->
                drawLine(colors.line, Offset(geometry.gridLeft, tick.y), Offset(size.width, tick.y), grid)
                tick.label?.let { drawText(it.layout, colors.soft, it.topLeft) }
            }
            geometry.dateLabels.forEach { drawText(it.layout, colors.soft, it.topLeft) }

            val point = selected?.let { geometry.dots[it] }
            if (point != null) {
                drawLine(colors.outline, Offset(point.x, geometry.plotTop), Offset(point.x, geometry.plotBottom), grid)
            }

            drawPath(
                geometry.line,
                colors.action,
                style = Stroke(LineStroke.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            geometry.visible.forEach { drawCircle(colors.action, DotSize.toPx() / 2, geometry.dots.getValue(it)) }
            geometry.record?.let { record ->
                drawRecord(record.center, colors.highlight, colors.action)
                drawText(record.label.layout, colors.ink, record.label.topLeft)
            }
            if (point != null) {
                drawCircle(colors.action, SelectedSize.toPx() / 2, point, style = Stroke(RecordOutline.toPx()))
            }
        }
    }
}

private fun DrawScope.drawRecord(
    center: Offset,
    fill: Color,
    outline: Color,
) {
    val radius = RecordSize.toPx() / 2
    val stroke = RecordOutline.toPx()
    drawCircle(fill, radius, center)
    drawCircle(outline, radius, center, style = Stroke(stroke))
}

private class PlacedText(val text: String, val layout: TextLayoutResult, val topLeft: Offset) {
    val bounds get() = ChartLabel(text, topLeft.x, topLeft.x + layout.size.width)
}

private class Tick(val y: Float, val label: PlacedText?)

private class Record(val center: Offset, val label: PlacedText)

/** Tudo o que o desenho precisa, calculado uma vez por combinação de dados, tamanho e fonte. */
private class Geometry(
    val ticks: List<Tick>,
    val dateLabels: List<PlacedText>,
    val dots: Map<Int, Offset>,
    val visible: Set<Int>,
    val record: Record?,
    val line: Path,
    val gridLeft: Float,
    val plotTop: Float,
    val plotBottom: Float,
)

private fun geometry(
    points: List<LinePoint>,
    recordIndex: Int?,
    formatValue: (Float) -> String,
    axisScale: AxisScale,
    width: Float,
    height: Dp,
    density: Density,
    measurer: TextMeasurer,
    style: TextStyle,
): Geometry = with(density) {
    fun measure(text: String) = measurer.measure(text, style, softWrap = false, maxLines = 1)

    val present = points.indices.filter { points[it].hasFiniteValue() }
    val single = present.size == 1
    val values = present.map { checkNotNull(points[it].value) }
    val ticks = axisTicks(values, axisScale)
    val low = ticks.first()
    val range = ticks.last() - low

    // Um rótulo que o formatador repetiria não é escrito duas vezes; a grade continua.
    val written = mutableSetOf<String>()
    val tickLayouts = ticks.map { tick ->
        val text = formatValue(tick)
        if (written.add(text)) text to measure(text) else null
    }
    val gutter = tickLayouts.maxOf { it?.second?.size?.width ?: 0 } + Space.s.toPx()
    val labelHeight = measure("0").size.height.toFloat()

    val record = recordIndex?.takeIf { points.getOrNull(it)?.hasFiniteValue() == true }
    val recordText = record?.let { formatValue(checkNotNull(points[it].value)) }
    val recordLayout = recordText?.let(::measure)

    val margin = RecordSize.toPx() / 2 + RecordOutline.toPx()
    // Folga no topo para o valor do recorde, mesmo quando ele está na marca mais alta.
    val plotTop = if (recordLayout != null) labelHeight + margin + Space.xs.toPx() else labelHeight / 2
    // Meio rótulo do eixo Y desce abaixo da última linha e não pode tocar nas datas.
    val plotBottom = height.toPx() - labelHeight * 1.5f - Space.xs.toPx()
    val left = gutter + margin
    val right = width - margin

    fun y(value: Float) = plotBottom - (value.coerceAtLeast(0f) - low) / range * (plotBottom - plotTop)

    // Um valor só fica no meio, mesmo com dias sem dado em volta.
    val first = points[if (single) present.single() else 0].day
    val last = points[if (single) present.single() else points.lastIndex].day
    fun x(day: LocalDate) = left + xFraction(day, first, last) * (right - left)

    val dots = present.associateWith { Offset(x(points[it].day), y(checkNotNull(points[it].value))) }

    val line = Path()
    segments(points).filter { it.size > 1 }.forEach { segment ->
        segment.forEachIndexed { i, index ->
            val at = dots.getValue(index)
            if (i == 0) line.moveTo(at.x, at.y) else line.lineTo(at.x, at.y)
        }
    }

    fun centered(text: String, layout: TextLayoutResult, centerX: Float, top: Float, from: Float): PlacedText {
        val start = (centerX - layout.size.width / 2f)
            .coerceAtMost(width - layout.size.width)
            .coerceAtLeast(from)
        return PlacedText(text, layout, Offset(start, top))
    }

    Geometry(
        ticks = ticks.indices.map { index ->
            val at = y(ticks[index])
            val label = tickLayouts[index]?.let { (text, layout) ->
                PlacedText(text, layout, Offset(0f, at - layout.size.height / 2f))
            }
            Tick(at, label)
        },
        dateLabels = fitLabels(
            dateLabelDays(first, last, density.fontScale >= LARGE_FONT_SCALE).let { days ->
                val format = if (ChronoUnit.YEARS.between(first, last) >= 1) MonthYear else DayMonth
                days.map { day ->
                    val text = format.format(day)
                    centered(text, measure(text), x(day), height.toPx() - labelHeight, from = 0f)
                }
            },
            gap = Space.s.toPx(),
        ),
        dots = dots,
        visible = visibleDots(points, record),
        record = record?.let {
            val center = dots.getValue(it)
            val top = center.y - margin - labelHeight
            Record(center, centered(checkNotNull(recordText), checkNotNull(recordLayout), center.x, top, from = gutter))
        },
        line = line,
        gridLeft = gutter,
        plotTop = plotTop,
        plotBottom = plotBottom,
    )
}

/** Datas do eixo X, espalhadas no tempo (e não pela ordem dos pontos). */
private fun dateLabelDays(first: LocalDate, last: LocalDate, largeFont: Boolean): List<LocalDate> {
    val span = ChronoUnit.DAYS.between(first, last)
    val count = if (largeFont) 2 else MAX_DATE_LABELS
    return List(count) { first.plusDays((span * it.toDouble() / (count - 1)).roundToLong()) }.distinct()
}

/** A primeira e a última sempre ficam; as do meio só entram se não encostarem em ninguém. */
private fun fitLabels(labels: List<PlacedText>, gap: Float): List<PlacedText> {
    if (labels.size < 2) return labels
    val end = labels.last()
    val kept = mutableListOf(labels.first())
    labels.subList(1, labels.lastIndex).forEach { label ->
        val fits = label.bounds.left >= kept.last().bounds.right + gap &&
            label.bounds.right + gap <= end.bounds.left
        if (fits && label.text != kept.last().text && label.text != end.text) kept.add(label)
    }
    kept.add(end)
    return kept
}

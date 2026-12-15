package com.kzhechev.locauto.ui.car

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.kzhechev.locauto.core.calc.ConsumptionSegment
import com.kzhechev.locauto.core.format.DateFormatter
import com.kzhechev.locauto.core.format.MoneyFormatter
import com.kzhechev.locauto.core.format.NumberFormatter
import com.kzhechev.locauto.core.model.EntryType
import com.kzhechev.locauto.ui.theme.LocalChartColors
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.Scroll
import com.patrykandpatrick.vico.compose.cartesian.Zoom
import com.patrykandpatrick.vico.compose.cartesian.axis.HorizontalAxis
import com.patrykandpatrick.vico.compose.cartesian.axis.VerticalAxis
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberAxisLabelComponent
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianValueFormatter
import com.patrykandpatrick.vico.compose.cartesian.data.columnModel
import com.patrykandpatrick.vico.compose.cartesian.data.lineModel
import com.patrykandpatrick.vico.compose.cartesian.layer.ColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.LineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLine
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.marker.CartesianMarker
import com.patrykandpatrick.vico.compose.cartesian.marker.DefaultCartesianMarker
import com.patrykandpatrick.vico.compose.cartesian.marker.rememberDefaultCartesianMarker
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.cartesian.rememberVicoScrollState
import com.patrykandpatrick.vico.compose.cartesian.rememberVicoZoomState
import com.patrykandpatrick.vico.compose.common.Fill
import com.patrykandpatrick.vico.compose.common.Insets
import com.patrykandpatrick.vico.compose.common.ProvideVicoTheme
import com.patrykandpatrick.vico.compose.common.component.rememberLineComponent
import com.patrykandpatrick.vico.compose.common.component.rememberShapeComponent
import com.patrykandpatrick.vico.compose.common.component.rememberTextComponent
import com.patrykandpatrick.vico.compose.m3.common.rememberM3VicoTheme
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Vico does not allow empty labels. */
private const val NO_LABEL = "–"

private fun shortMonth(month: YearMonth): String =
    DateTimeFormatter.ofPattern("MM.yy", Locale.getDefault()).format(month)

@Composable
private fun marker(text: (x: Double) -> String): CartesianMarker = rememberDefaultCartesianMarker(
    label = rememberTextComponent(
        style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.inverseOnSurface),
        lineCount = 1, // The chart reserves this much height above the plot.
        padding = Insets(8.dp, 4.dp),
        background = rememberShapeComponent(
            Fill(MaterialTheme.colorScheme.inverseSurface), RoundedCornerShape(6.dp),
        ),
    ),
    valueFormatter = remember(text) {
        DefaultCartesianMarker.ValueFormatter { _, targets -> targets.firstOrNull()?.let { text(it.x) } ?: NO_LABEL }
    },
    guideline = rememberLineComponent(Fill(MaterialTheme.colorScheme.outline), 1.dp),
)

@Composable
fun ConsumptionChart(segments: List<ConsumptionSegment>, color: Color) {
    // One point per day; two full fills on the same day are averaged by distance.
    val points = remember(segments) {
        segments.groupBy { it.endDate }.toSortedMap().mapValues { (_, list) ->
            list.sumOf { it.quantityMilli } / 10.0 / list.sumOf { it.distanceKm }
        }
    }
    val first = remember(points) { points.keys.first() }
    fun dateAt(x: Double): LocalDate = first.plusDays(x.toLong())
    val producer = remember { CartesianChartModelProducer() }
    LaunchedEffect(points) {
        producer.runTransaction {
            lineModel { series(points.keys.map { it.toEpochDay() - first.toEpochDay() }, points.values) }
        }
    }
    val span = points.keys.last().toEpochDay() - first.toEpochDay()
    val text = remember(points) {
        { x: Double ->
            val date = dateAt(x)
            "${DateFormatter.format(date)}: ${points[date]?.let { NumberFormatter.fixed(it, 1) } ?: NO_LABEL}"
        }
    }
    val description = remember(points) {
        points.entries.joinToString { "${DateFormatter.format(it.key)}: ${NumberFormatter.fixed(it.value, 1)}" }
    }
    val point = rememberShapeComponent(
        Fill(color), CircleShape, strokeFill = Fill(MaterialTheme.colorScheme.surfaceContainerHighest), strokeThickness = 2.dp,
    )
    ProvideVicoTheme(rememberM3VicoTheme()) {
        CartesianChartHost(
            chart = rememberCartesianChart(
                rememberLineCartesianLayer(
                    LineCartesianLayer.LineProvider.series(
                        LineCartesianLayer.rememberLine(
                            fill = remember(color) { LineCartesianLayer.LineFill.single(Fill(color)) },
                            // Close together, the points would cover the line.
                            pointProvider = remember(point, points.size) {
                                LineCartesianLayer.PointProvider.single(LineCartesianLayer.Point(point, 10.dp))
                                    .takeIf { points.size <= 20 }
                            },
                        ),
                    ),
                ),
                startAxis = VerticalAxis.rememberStart(
                    valueFormatter = remember { CartesianValueFormatter { _, v, _ -> NumberFormatter.fixed(v, 1) } },
                ),
                bottomAxis = HorizontalAxis.rememberBottom(
                    valueFormatter = remember(first) {
                        CartesianValueFormatter { _, x, _ -> shortMonth(YearMonth.from(dateAt(x))) }
                    },
                    itemPlacer = remember(span) {
                        HorizontalAxis.ItemPlacer.aligned(spacing = { (span / 4).toInt().coerceAtLeast(1) })
                    },
                    guideline = null,
                ),
                marker = marker(text),
                getXStep = { _, _, _ -> 1.0 },
            ),
            modelProducer = producer,
            modifier = Modifier.fillMaxWidth().height(220.dp).clearAndSetSemantics { contentDescription = description },
            scrollState = rememberVicoScrollState(scrollEnabled = false),
            zoomState = rememberVicoZoomState(zoomEnabled = false, initialZoom = Zoom.Content),
            animationSpec = null,
        )
    }
}

@Composable
fun MonthlyCostChart(months: List<Pair<YearMonth, Map<EntryType, Long>>>, types: List<EntryType>) {
    val producer = remember { CartesianChartModelProducer() }
    LaunchedEffect(months, types) {
        producer.runTransaction {
            columnModel {
                types.forEach { type -> series(months.map { (it.second[type] ?: 0L) / 100.0 }) }
            }
        }
    }
    val colors = LocalChartColors.current
    val text = remember(months) {
        { x: Double ->
            months.getOrNull(x.toInt())?.let { (month, costs) ->
                "${shortMonth(month)}: ${MoneyFormatter.format(costs.values.sum())}"
            } ?: NO_LABEL
        }
    }
    val description = remember(months) {
        months.joinToString { (month, costs) -> "${shortMonth(month)}: ${MoneyFormatter.format(costs.values.sum())}" }
    }
    ProvideVicoTheme(rememberM3VicoTheme()) {
        CartesianChartHost(
            chart = rememberCartesianChart(
                rememberColumnCartesianLayer(
                    columnProvider = ColumnCartesianLayer.ColumnProvider.series(
                        types.map {
                            rememberLineComponent(
                                Fill(colors.of(it)), 18.dp, RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp),
                            )
                        },
                    ),
                    stackKeyProvider = ColumnCartesianLayer.StackKeyProvider.Stacked,
                    stackSpacing = 2.dp,
                    groupSpacing = 24.dp,
                ),
                startAxis = VerticalAxis.rememberStart(
                    valueFormatter = remember {
                        CartesianValueFormatter { _, v, _ -> "${NumberFormatter.integer(v.toLong())} ${MoneyFormatter.SYMBOL}" }
                    },
                ),
                bottomAxis = HorizontalAxis.rememberBottom(
                    label = rememberAxisLabelComponent(),
                    valueFormatter = remember(months) {
                        CartesianValueFormatter { _, x, _ ->
                            months.getOrNull(x.toInt())?.let { shortMonth(it.first) } ?: NO_LABEL
                        }
                    },
                    guideline = null,
                ),
                marker = marker(text),
            ),
            modelProducer = producer,
            modifier = Modifier.fillMaxWidth().height(220.dp).clearAndSetSemantics { contentDescription = description },
            scrollState = rememberVicoScrollState(initialScroll = Scroll.Absolute.End),
            // Without a fixed zoom a single month would stretch over the whole width.
            zoomState = rememberVicoZoomState(zoomEnabled = false, initialZoom = Zoom.fixed(), minZoom = Zoom.fixed()),
            animationSpec = null,
        )
    }
}

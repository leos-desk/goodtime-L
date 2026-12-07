/**
 *     Goodtime Productivity
 *     Copyright (C) Adrian Cotfas
 *
 *     This program is free software: you can redistribute it and/or modify
 *     it under the terms of the GNU General Public License as published by
 *     the Free Software Foundation, either version 3 of the License, or
 *     (at your option) any later version.
 *
 *     This program is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *     GNU General Public License for more details.
 *
 *     You should have received a copy of the GNU General Public License
 *     along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.apps.adrcotfas.goodtime.records

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.Zoom
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModel
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianLayerRangeProvider
import com.patrykandpatrick.vico.compose.cartesian.data.ColumnCartesianLayerModel
import com.patrykandpatrick.vico.compose.cartesian.layer.CartesianLayerPadding
import com.patrykandpatrick.vico.compose.cartesian.layer.ColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.cartesian.rememberVicoScrollState
import com.patrykandpatrick.vico.compose.cartesian.rememberVicoZoomState
import com.patrykandpatrick.vico.compose.common.Fill
import com.patrykandpatrick.vico.compose.common.component.rememberLineComponent
import com.patrykandpatrick.vico.compose.common.data.ExtraStore

@Composable
fun RecordsColumns(
    values: List<Double>,
    highlights: Set<Int>,
    ceiling: Double,
    color: Color,
    highlight: Color,
    modifier: Modifier,
    gap: Dp,
    maxBar: Dp,
    widthFraction: Float,
    radius: Dp,
) {
    if (values.isEmpty() || ceiling <= 0.0) return
    BoxWithConstraints(modifier) {
        val slot = maxWidth / values.size
        val width = minOf(maxBar, (slot - gap).coerceAtLeast(0.5.dp) * widthFraction)
        val space = (slot - width).coerceAtLeast(0.dp)
        val shape = RoundedCornerShape(topStart = radius, topEnd = radius)
        val regular = rememberLineComponent(fill = Fill(color), thickness = width, shape = shape)
        val emphasized = rememberLineComponent(fill = Fill(highlight), thickness = width, shape = shape)
        val provider = remember(regular, emphasized, highlights) {
            object : ColumnCartesianLayer.ColumnProvider {
                override fun getColumn(
                    entry: ColumnCartesianLayerModel.Entry,
                    extraStore: ExtraStore,
                ) = if (entry.x.toInt() in highlights) emphasized else regular

                override fun getWidestSeriesColumn(seriesKey: Any, seriesIndex: Int, extraStore: ExtraStore) = regular
            }
        }
        val model = remember(values) {
            CartesianChartModel(ColumnCartesianLayerModel.build { series(values) })
        }
        val range = remember(ceiling) { CartesianLayerRangeProvider.fixed(minY = 0.0, maxY = ceiling) }
        CartesianChartHost(
            chart = rememberCartesianChart(
                rememberColumnCartesianLayer(columnProvider = provider, groupSpacing = space, rangeProvider = range),
                layerPadding = { CartesianLayerPadding(scalableStart = space / 2, scalableEnd = space / 2) },
            ),
            model = model,
            modifier = Modifier.fillMaxSize(),
            scrollState = rememberVicoScrollState(scrollEnabled = false),
            zoomState = rememberVicoZoomState(zoomEnabled = false, initialZoom = Zoom.Content),
        )
    }
}

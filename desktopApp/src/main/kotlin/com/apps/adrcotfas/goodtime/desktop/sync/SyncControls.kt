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
package com.apps.adrcotfas.goodtime.desktop.sync

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apps.adrcotfas.goodtime.desktop.DesktopTooltip
import com.apps.adrcotfas.goodtime.desktop.LocalDesktopPalette
import com.apps.adrcotfas.goodtime.desktop.desktopSwitchThumbPosition
import com.apps.adrcotfas.goodtime.ui.bodyFontFamily

internal val syncRadius = RoundedCornerShape(6.dp)

internal val syncSoft: Color
    @Composable get() = if (LocalDesktopPalette.current.background == Color.Black) Color(0xFF89938D) else Color(0xFF626D66)

@Composable
internal fun SyncTypography(content: @Composable () -> Unit) {
    ProvideTextStyle(
        TextStyle(fontFamily = bodyFontFamily(), fontSize = 13.sp, lineHeight = 18.sp, color = LocalDesktopPalette.current.ink),
        content = content,
    )
}

@Composable
internal fun SyncText(
    text: String,
    size: Int = 13,
    color: Color = LocalDesktopPalette.current.ink,
    weight: FontWeight = FontWeight.Normal,
    lines: Int = Int.MAX_VALUE,
    modifier: Modifier = Modifier,
) {
    Text(
        text, modifier,
        color = color, fontSize = size.sp, lineHeight = (size * 1.4f).sp,
        fontWeight = weight, maxLines = lines, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
internal fun SyncButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    solid: Boolean = false,
    outlined: Boolean = true,
    danger: Boolean = false,
    caption: String? = null,
    height: Dp = 34.dp,
    horizontal: Dp = 13.dp,
    textSize: Int = 13,
    accent: Boolean = false,
    alignment: Alignment = Alignment.Center,
    containerColor: Color? = null,
    labelColor: Color? = null,
) {
    val palette = LocalDesktopPalette.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    val background = when {
        solid && !danger -> palette.primary
        hovered && enabled -> palette.control
        containerColor != null -> containerColor
        outlined && !danger -> palette.panel
        else -> Color.Transparent
    }
    val textColor = labelColor ?: when {
        danger -> palette.error
        solid -> palette.onPrimary
        accent -> palette.primary
        else -> palette.ink
    }
    val border = when {
        focused -> palette.primary
        danger && outlined -> palette.error
        outlined && !solid -> palette.border
        else -> Color.Transparent
    }
    DesktopTooltip(caption.orEmpty(), enabled = caption != null) {
        Box(
            modifier.heightIn(min = height).alpha(if (enabled) 1f else .4f)
            .clip(syncRadius).background(background).border(1.dp, border, syncRadius)
            .onFocusChanged { focused = it.isFocused }
            .hoverable(interaction, enabled)
            .then(if (caption != null) Modifier.semantics { contentDescription = caption } else Modifier)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = horizontal, vertical = 3.dp),
        contentAlignment = alignment,
        ) { SyncText(text, textSize, textColor, if (solid) FontWeight.SemiBold else FontWeight.Normal) }
    }
}

@Composable
internal fun SyncDivider(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(LocalDesktopPalette.current.divider))
}

@Composable
internal fun SyncHeading(text: String, trailing: String? = null, trailingSize: Int = 11) {
    Row(Modifier.fillMaxWidth().heightIn(min = 26.dp), verticalAlignment = Alignment.CenterVertically) {
        SyncText(text, 14, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        if (trailing != null) SyncText(trailing, trailingSize, syncSoft)
    }
}

@Composable
internal fun SyncSetting(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val palette = LocalDesktopPalette.current
    val interaction = remember { MutableInteractionSource() }
    var focused by remember { mutableStateOf(false) }
    val offset by desktopSwitchThumbPosition(checked, 3.dp, 18.dp)
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp)
                .onFocusChanged { focused = it.isFocused }
                .toggleable(checked, interactionSource = interaction, indication = null, role = Role.Switch, onValueChange = onChange)
                .padding(vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 18.dp)) {
                SyncText(title)
                SyncText(description, 11, syncSoft, modifier = Modifier.padding(top = 4.dp))
            }
            Box(
                Modifier.size(36.dp, 21.dp)
                    .background(if (checked) palette.primary else palette.raisedPanel, CircleShape)
                    .border(if (focused) 2.dp else 1.dp, if (focused || checked) palette.primary else palette.border, CircleShape),
            ) {
                Box(
                    Modifier.offset(x = offset, y = 4.dp).size(13.dp)
                        .background(if (checked) palette.onPrimary else syncSoft, CircleShape),
                )
            }
        }
        SyncDivider()
    }
}

internal enum class SyncGlyph(val svg: String) {
    Computer("M5 4h14a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2M12 17v4m-4 0h8"),
    Phone("M8 2h8a2 2 0 0 1 2 2v16a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2M11 18h2"),
    Check("M5 12l4 4L19 6"),
    Lock("M7 10h10a2 2 0 0 1 2 2v7a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2v-7a2 2 0 0 1 2-2M8 10V7a4 4 0 0 1 8 0v3"),
}

@Composable
internal fun SyncIcon(glyph: SyncGlyph, extent: Dp, modifier: Modifier = Modifier) {
    val palette = LocalDesktopPalette.current
    val path = remember(glyph) { PathParser().parsePathString(glyph.svg).toPath() }
    Canvas(modifier.size(extent)) {
        scale(size.width / 24f, size.height / 24f, Offset.Zero) {
            drawPath(path, palette.primary, style = Stroke(1.65f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
internal fun SyncStatus(text: String, active: Boolean) {
    val palette = LocalDesktopPalette.current
    val color = if (active) palette.primary else syncSoft
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(7.dp).then(
                if (active) Modifier.background(color, CircleShape) else Modifier.border(1.dp, color, CircleShape),
            ),
        )
        SyncText(text, 12, color, modifier = Modifier.padding(start = 7.dp))
    }
}

// SPDX-License-Identifier: GPL-3.0-or-later
package com.apps.adrcotfas.goodtime.main

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Label
import compose.icons.EvaIcons
import compose.icons.evaicons.Outline
import compose.icons.evaicons.outline.ColorPalette
import compose.icons.evaicons.outline.Info
import compose.icons.evaicons.outline.PieChart
import compose.icons.evaicons.outline.Settings
import compose.icons.evaicons.outline.Sync

object NavigationIcons {
    val labels get() = Icons.AutoMirrored.Outlined.Label
    val statistics get() = EvaIcons.Outline.PieChart
    val settings get() = EvaIcons.Outline.Settings
    val appearance get() = EvaIcons.Outline.ColorPalette
    val backup get() = EvaIcons.Outline.Sync
    val about get() = EvaIcons.Outline.Info
}

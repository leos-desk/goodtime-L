// SPDX-License-Identifier: GPL-3.0-or-later
package com.apps.adrcotfas.goodtime.desktop.focus

import com.apps.adrcotfas.goodtime.desktop.desktopText

import androidx.compose.ui.graphics.toArgb
import com.apps.adrcotfas.goodtime.desktop.DesktopPalette
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.GraphicsDevice
import java.awt.GraphicsEnvironment
import java.awt.MouseInfo
import java.awt.RenderingHints
import java.awt.Toolkit
import java.awt.Window
import java.awt.event.ActionEvent
import java.awt.event.KeyEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import javax.swing.AbstractAction
import javax.swing.BorderFactory
import javax.swing.DefaultListCellRenderer
import javax.swing.Icon
import javax.swing.JComponent
import javax.swing.JDialog
import javax.swing.JList
import javax.swing.JPanel
import javax.swing.KeyStroke
import javax.swing.ListSelectionModel
import javax.swing.SwingUtilities

/** Draws the notification-area menu with the app palette and a font that covers all labels. */
internal class DesktopTrayMenu(
    private val items: List<Pair<String, () -> Unit>>,
    private val palette: () -> DesktopPalette,
) {
    private var popup: JDialog? = null

    fun open() = SwingUtilities.invokeLater {
        val pointer = MouseInfo.getPointerInfo() ?: return@invokeLater
        popup?.dispose()
        val screen = pointer.device.defaultConfiguration
        val location = pointer.location
        val colors = palette()
        val panel = Color(colors.panel.toArgb())
        val border = Color(colors.border.toArgb())
        val divider = Color(colors.divider.toArgb())
        val ink = Color(colors.ink.toArgb())
        val accent = Color(colors.primary.toArgb())
        val hover = Color(colors.control.toArgb())
        val round = screen.isTranslucencyCapable &&
            pointer.device.isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT)
        val dialog = JDialog(null as java.awt.Frame?, "", false, screen).apply {
            isUndecorated = true
            isAlwaysOnTop = true
            type = Window.Type.POPUP
            if (round) background = Color(0, 0, 0, 0)
        }

        val labels = items.map { desktopText(it.first) }
        val installed = GraphicsEnvironment.getLocalGraphicsEnvironment().availableFontFamilyNames.toSet()
        val font = listOf("Microsoft YaHei UI", "Microsoft YaHei", "SimSun", Font.DIALOG)
            .filter { it in installed || it == Font.DIALOG }
            .map { Font(it, Font.PLAIN, 13) }
            .firstOrNull { candidate -> labels.all { candidate.canDisplayUpTo(it) == -1 } }
            ?: Font(Font.DIALOG, Font.PLAIN, 13)

        fun activate(index: Int) {
            val action = items.getOrNull(index)?.second ?: return
            dialog.dispose()
            action()
        }

        val list = JList(labels.toTypedArray()).apply {
            this.font = font
            isOpaque = false
            fixedCellHeight = 37
            fixedCellWidth = (labels.maxOf { getFontMetrics(font).stringWidth(it) } + 64).coerceAtLeast(170)
            visibleRowCount = labels.size
            selectionMode = ListSelectionModel.SINGLE_SELECTION
            cellRenderer = object : DefaultListCellRenderer() {
                private var row = 0
                private var highlight = false

                override fun getListCellRendererComponent(
                    list: JList<*>, value: Any?, index: Int, isSelected: Boolean, cellHasFocus: Boolean,
                ): java.awt.Component {
                    super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus)
                    row = index
                    highlight = isSelected
                    isOpaque = false
                    foreground = ink
                    this.border = BorderFactory.createEmptyBorder(if (row == 2) 6 else 0, 11, 0, 10)
                    icon = TrayGlyph(row, if (highlight) accent else Color(colors.sub.toArgb()))
                    iconTextGap = 10
                    return this
                }

                override fun paintComponent(graphics: Graphics) {
                    val canvas = graphics.create() as Graphics2D
                    try {
                        canvas.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                        if (row == 2) {
                            canvas.color = divider
                            canvas.drawLine(5, 2, width - 6, 2)
                        }
                        if (highlight) {
                            val top = if (row == 2) 6 else 1
                            canvas.color = hover
                            canvas.fillRoundRect(0, top, width, height - top - 1, 10, 10)
                        }
                    } finally {
                        canvas.dispose()
                    }
                    super.paintComponent(graphics)
                }
            }
            addMouseMotionListener(object : MouseAdapter() {
                override fun mouseMoved(event: MouseEvent) {
                    selectedIndex = locationToIndex(event.point).takeIf {
                        it >= 0 && getCellBounds(it, it).contains(event.point)
                    } ?: -1
                }
            })
            addMouseListener(object : MouseAdapter() {
                override fun mouseReleased(event: MouseEvent) {
                    val index = locationToIndex(event.point)
                    if (SwingUtilities.isLeftMouseButton(event) && index >= 0 &&
                        getCellBounds(index, index).contains(event.point)
                    ) activate(index)
                }
            })
            inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "activate")
            actionMap.put("activate", object : AbstractAction() {
                override fun actionPerformed(event: ActionEvent) = activate(selectedIndex)
            })
        }
        dialog.rootPane.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
            .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "dismiss")
        dialog.rootPane.actionMap.put("dismiss", object : AbstractAction() {
            override fun actionPerformed(event: ActionEvent) = dialog.dispose()
        })
        dialog.addWindowFocusListener(object : WindowAdapter() {
            override fun windowLostFocus(event: WindowEvent) = dialog.dispose()
        })
        val surface = object : JPanel(java.awt.BorderLayout()) {
            override fun paintComponent(graphics: Graphics) {
                val canvas = graphics.create() as Graphics2D
                try {
                    val radius = if (round) 14 else 0
                    canvas.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                    canvas.color = panel
                    canvas.fillRoundRect(0, 0, width, height, radius, radius)
                    canvas.color = border
                    canvas.drawRoundRect(0, 0, width - 1, height - 1, radius, radius)
                } finally {
                    canvas.dispose()
                }
            }
        }.apply {
            isOpaque = false
            this.border = BorderFactory.createEmptyBorder(6, 6, 6, 6)
            add(list)
        }
        dialog.contentPane = surface
        dialog.pack()
        val bounds = screen.bounds
        val insets = Toolkit.getDefaultToolkit().getScreenInsets(screen)
        val left = bounds.x + insets.left
        val top = bounds.y + insets.top
        val right = (bounds.x + bounds.width - insets.right - dialog.width).coerceAtLeast(left)
        val bottom = bounds.y + bounds.height - insets.bottom
        dialog.setLocation(
            location.x.coerceIn(left, right),
            (if (location.y + dialog.height <= bottom) location.y else location.y - dialog.height)
                .coerceIn(top, (bottom - dialog.height).coerceAtLeast(top)),
        )
        popup = dialog
        dialog.isVisible = true
        list.requestFocusInWindow()
    }

    fun close() = SwingUtilities.invokeLater {
        popup?.dispose()
        popup = null
    }
}

private class TrayGlyph(private val action: Int, private val color: Color) : Icon {
    override fun getIconWidth() = 16
    override fun getIconHeight() = 16

    override fun paintIcon(component: java.awt.Component?, graphics: Graphics, x: Int, y: Int) {
        val canvas = graphics.create() as Graphics2D
        try {
            canvas.translate(x, y)
            canvas.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            canvas.stroke = BasicStroke(1.45f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            canvas.color = color
            when (action) {
                0 -> {
                    canvas.drawRoundRect(1, 2, 14, 11, 3, 3)
                    canvas.drawLine(2, 5, 14, 5)
                }
                1 -> {
                    canvas.drawRoundRect(3, 3, 10, 10, 2, 2)
                }
                else -> {
                    canvas.drawPolyline(intArrayOf(7, 2, 2, 7), intArrayOf(2, 2, 14, 14), 4)
                    canvas.drawLine(6, 8, 14, 8)
                    canvas.drawPolyline(intArrayOf(11, 14, 11), intArrayOf(5, 8, 11), 3)
                }
            }
        } finally {
            canvas.dispose()
        }
    }
}

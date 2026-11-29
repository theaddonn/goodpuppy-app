package dev.theaddonn.goodpuppy.desktop.ui

import dev.theaddonn.goodpuppy.desktop.Os
import dev.theaddonn.goodpuppy.desktop.TrayMessenger
import java.awt.AWTException
import java.awt.EventQueue
import java.awt.Image
import java.awt.MenuItem
import java.awt.PopupMenu
import java.awt.RenderingHints
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.image.BaseMultiResolutionImage
import java.awt.image.BufferedImage
import kotlin.time.Duration
import kotlin.time.TimeSource

/**
 * The icon in the notification area. AWT's own, because Compose's can't tell a clicked message from a
 * clicked icon. On Linux it needs the old X11 tray: KDE has a bridge for it, GNOME only with an extension.
 */
class Tray(private val os: Os, private val onOpen: () -> Unit, onQuit: () -> Unit, private val onLost: () -> Unit) :
    TrayMessenger {
    private val open = MenuItem().apply { addActionListener { onOpen() } }
    private val quit = MenuItem().apply { addActionListener { onQuit() } }
    private var icon: TrayIcon? = null

    /** What clicking the latest message does. */
    private var clicked: (() -> Unit)? = null

    /** True while there is somewhere to come back from. A tray can go away while the app runs. */
    val available: Boolean get() = icon != null && SystemTray.isSupported()

    /** Shows the icon, waiting up to [patience] for a tray that is still starting. False without one. */
    fun install(image: BufferedImage, patience: Duration = Duration.ZERO): Boolean {
        val until = TimeSource.Monotonic.markNow() + patience
        while (!SystemTray.isSupported()) {
            if (until.hasPassedNow()) return false
            Thread.sleep(200)
        }
        val tray = SystemTray.getSystemTray()
        val menu = PopupMenu().apply {
            add(open)
            add(quit)
        }
        val added = TrayIcon(trayImage(image, tray.trayIconSize.width, opaque = os == Os.LINUX), "GoodPuppy", menu)
        // A clicked message arrives here; so does a double click on the icon, which forgets the message first.
        added.addActionListener {
            (clicked ?: onOpen)()
            clicked = null
        }
        added.addMouseListener(
            object : MouseAdapter() {
                override fun mousePressed(e: MouseEvent) {
                    clicked = null
                }

                override fun mouseClicked(e: MouseEvent) {
                    // A click on a macOS menu bar icon opens its menu, and should do only that.
                    if (e.button == MouseEvent.BUTTON1 && os != Os.MACOS) onOpen()
                }
            },
        )
        try {
            tray.add(added)
        } catch (e: AWTException) {
            System.err.println("No tray icon: $e")
            return false
        }
        // AWT puts the icon back by itself if the tray returns.
        tray.addPropertyChangeListener("systemTray") { if (!SystemTray.isSupported()) onLost() }
        icon = added
        return true
    }

    fun label(openLabel: String, quitLabel: String) {
        open.label = openLabel
        quit.label = quitLabel
    }

    override fun show(title: String, text: String, onClick: () -> Unit): Boolean {
        val shown = icon.takeIf { available } ?: return false
        EventQueue.invokeLater {
            clicked = onClick
            shown.displayMessage(title, text, TrayIcon.MessageType.NONE)
        }
        return true
    }

    fun remove() {
        icon?.let { SystemTray.getSystemTray().remove(it) }
        icon = null
    }
}

/**
 * [source] at the tray's [size], with sharper versions for scaled screens. [opaque] fills the rounded
 * corners: the X11 tray has no transparency and would show them grey.
 */
fun trayImage(source: BufferedImage, size: Int, opaque: Boolean): Image {
    val variants = (1..3).map { factor ->
        val side = size * factor
        BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB).also { target ->
            val g = target.createGraphics()
            if (opaque) {
                // The icon's own background, from above the paw.
                g.color = java.awt.Color(source.getRGB(source.width / 2, source.height / 16))
                g.fillRect(0, 0, side, side)
            }
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            g.drawImage(source.getScaledInstance(side, side, Image.SCALE_SMOOTH), 0, 0, null)
            g.dispose()
        }
    }
    return BaseMultiResolutionImage(*variants.toTypedArray())
}

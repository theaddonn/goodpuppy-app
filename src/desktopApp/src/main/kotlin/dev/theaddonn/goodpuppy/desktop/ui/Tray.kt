package dev.theaddonn.goodpuppy.desktop.ui

import dev.theaddonn.goodpuppy.desktop.Os
import dev.theaddonn.goodpuppy.desktop.TrayMessenger
import java.awt.AWTException
import java.awt.EventQueue
import java.awt.MenuItem
import java.awt.PopupMenu
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.image.BufferedImage
import kotlin.time.Duration
import kotlin.time.TimeSource

/** The icon in the notification area, which shows the points. */
interface Tray : TrayMessenger {
    /** True while there is somewhere to come back from. A tray can go away while the app runs. */
    val available: Boolean

    /** Shows the icon, waiting up to [patience] for a tray that is still starting. False without one. */
    fun install(patience: Duration = Duration.ZERO): Boolean

    fun label(openLabel: String, quitLabel: String)

    fun update(face: TrayFace)

    fun remove()
}

/**
 * The tray of this system. [image] is the app's icon. Each callback may come on any thread: [onOpen]
 * for a click, [onQuit] from the menu and [onLost] when the tray goes away.
 */
fun systemTray(os: Os, image: BufferedImage, onOpen: () -> Unit, onQuit: () -> Unit, onLost: () -> Unit): Tray {
    val awt = AwtTray(os, image, onOpen, onQuit, onLost)
    return if (os == Os.LINUX) PreferredTray(StatusNotifierTray(onOpen, onQuit, onLost), awt) else awt
}

/** Waits for [first], and makes do with [second] if it doesn't come. */
class PreferredTray(private val first: Tray, private val second: Tray) : Tray {
    private var used = second

    /** Kept for whichever is installed. */
    private var labels: kotlin.Pair<String, String>? = null
    private var face = TrayFace()

    override val available: Boolean get() = used.available

    override fun install(patience: Duration): Boolean {
        val until = TimeSource.Monotonic.markNow() + patience
        var installed = first.install()
        while (!installed && !until.hasPassedNow()) {
            Thread.sleep(200)
            installed = first.install()
        }
        if (!installed) first.remove()
        used = if (installed) first else second
        if (!installed && !second.install()) return false
        labels?.let { used.label(it.first, it.second) }
        used.update(face)
        return true
    }

    override fun label(openLabel: String, quitLabel: String) {
        labels = openLabel to quitLabel
        used.label(openLabel, quitLabel)
    }

    override fun update(face: TrayFace) {
        this.face = face
        used.update(face)
    }

    override fun show(title: String, text: String, onClick: () -> Unit) = used.show(title, text, onClick)

    override fun remove() {
        first.remove()
        second.remove()
    }
}

/**
 * AWT's tray icon, because Compose's can't tell a clicked message from a clicked icon. On Linux it is
 * the old X11 tray, 24 pixels and opaque, so it is only for desktops without [StatusNotifierTray]'s.
 */
class AwtTray(
    private val os: Os,
    private val image: BufferedImage,
    private val onOpen: () -> Unit,
    onQuit: () -> Unit,
    private val onLost: () -> Unit,
) : Tray {
    private val open = MenuItem().apply { addActionListener { onOpen() } }
    private val quit = MenuItem().apply { addActionListener { onQuit() } }
    private val menu = PopupMenu()
    private var icon: TrayIcon? = null
    private var face = TrayFace()

    /** What clicking the latest message does. */
    private var clicked: (() -> Unit)? = null

    override val available: Boolean get() = icon != null && SystemTray.isSupported()

    override fun install(patience: Duration): Boolean {
        val until = TimeSource.Monotonic.markNow() + patience
        while (!SystemTray.isSupported()) {
            if (until.hasPassedNow()) return false
            Thread.sleep(200)
        }
        val tray = SystemTray.getSystemTray()
        fillMenu()
        val added = TrayIcon(picture(tray), tooltip(), menu)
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

    override fun label(openLabel: String, quitLabel: String) {
        open.label = openLabel
        quit.label = quitLabel
    }

    override fun update(face: TrayFace) {
        if (face == this.face) return
        this.face = face
        val shown = icon ?: return
        fillMenu()
        shown.image = picture(SystemTray.getSystemTray())
        shown.toolTip = tooltip()
    }

    private fun picture(tray: SystemTray) = trayImage(image, tray.trayIconSize.width, os, face.points)

    private fun tooltip() = (listOf("GoodPuppy") + face.lines).joinToString(" · ")

    /** The points first, as lines that can't be clicked. */
    private fun fillMenu() {
        menu.removeAll()
        face.lines.forEach { menu.add(MenuItem(it).apply { isEnabled = false }) }
        if (face.lines.isNotEmpty()) menu.addSeparator()
        menu.add(open)
        menu.add(quit)
    }

    override fun show(title: String, text: String, onClick: () -> Unit): Boolean {
        val shown = icon.takeIf { available } ?: return false
        EventQueue.invokeLater {
            clicked = onClick
            shown.displayMessage(title, text, TrayIcon.MessageType.NONE)
        }
        return true
    }

    override fun remove() {
        icon?.let { SystemTray.getSystemTray().remove(it) }
        icon = null
    }
}

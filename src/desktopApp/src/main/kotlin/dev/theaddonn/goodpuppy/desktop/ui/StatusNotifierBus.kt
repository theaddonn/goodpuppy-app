package dev.theaddonn.goodpuppy.desktop.ui

import org.freedesktop.dbus.Struct
import org.freedesktop.dbus.Tuple
import org.freedesktop.dbus.annotations.DBusInterfaceName
import org.freedesktop.dbus.annotations.DBusMemberName
import org.freedesktop.dbus.annotations.Position
import org.freedesktop.dbus.interfaces.DBusInterface
import org.freedesktop.dbus.messages.DBusSignal
import org.freedesktop.dbus.types.UInt32
import org.freedesktop.dbus.types.Variant

/*
 * What a tray on a Linux desktop speaks: the StatusNotifierItem specification for the icon, and
 * com.canonical.dbusmenu for its menu. The names and the shapes of the arguments are theirs.
 */

@DBusInterfaceName("org.kde.StatusNotifierWatcher")
interface StatusNotifierWatcher : DBusInterface {
    @DBusMemberName("RegisterStatusNotifierItem")
    fun register(service: String)
}

@DBusInterfaceName("org.kde.StatusNotifierItem")
interface StatusNotifierItem : DBusInterface {
    @DBusMemberName("Activate")
    fun activate(x: Int, y: Int)

    @DBusMemberName("SecondaryActivate")
    fun secondaryActivate(x: Int, y: Int)

    @DBusMemberName("ContextMenu")
    fun contextMenu(x: Int, y: Int)

    @DBusMemberName("Scroll")
    fun scroll(delta: Int, orientation: String)

    /** KDE's: what lets a window come to the front on Wayland, which AWT has no use for. */
    @DBusMemberName("ProvideXdgActivationToken")
    fun activationToken(token: String)

    class NewIcon(path: String) : DBusSignal(path)

    class NewToolTip(path: String) : DBusSignal(path)
}

@DBusInterfaceName("com.canonical.dbusmenu")
interface DBusMenu : DBusInterface {
    @DBusMemberName("GetLayout")
    fun layout(parent: Int, depth: Int, names: List<String>): LayoutReply<UInt32, MenuNode>

    @DBusMemberName("GetGroupProperties")
    fun groupProperties(ids: List<Int>, names: List<String>): List<@JvmSuppressWildcards MenuProperties>

    @DBusMemberName("GetProperty")
    fun property(id: Int, name: String): Variant<*>

    @DBusMemberName("Event")
    fun event(id: Int, kind: String, data: Variant<*>, time: UInt32)

    @DBusMemberName("EventGroup")
    fun eventGroup(events: List<@JvmSuppressWildcards MenuEvent>): List<@JvmSuppressWildcards Int>

    @DBusMemberName("AboutToShow")
    fun aboutToShow(id: Int): Boolean

    @DBusMemberName("AboutToShowGroup")
    fun aboutToShowGroup(ids: List<Int>): ShowReply<List<Int>, List<Int>>

    class LayoutUpdated(path: String, val revision: UInt32, val parent: Int) : DBusSignal(path, revision, parent)
}

/** One entry of a menu with the entries under it, each again a MenuNode. */
class MenuNode(
    @field:Position(0) val id: Int,
    @field:Position(1) val properties: Map<String, @JvmSuppressWildcards Variant<*>>,
    @field:Position(2) val children: List<@JvmSuppressWildcards Variant<*>>,
) : Struct()

class MenuProperties(
    @field:Position(0) val id: Int,
    @field:Position(1) val properties: Map<String, @JvmSuppressWildcards Variant<*>>,
) : Struct()

class MenuEvent(
    @field:Position(0) val id: Int,
    @field:Position(1) val kind: String,
    @field:Position(2) val data: Variant<*>,
    @field:Position(3) val time: UInt32,
) : Struct()

class LayoutReply<A, B>(@field:Position(0) val revision: A, @field:Position(1) val layout: B) : Tuple()

class ShowReply<A, B>(@field:Position(0) val changed: A, @field:Position(1) val unknown: B) : Tuple()

class Pixmap(
    @field:Position(0) val width: Int,
    @field:Position(1) val height: Int,
    @field:Position(2) val argb: List<@JvmSuppressWildcards Byte>,
) : Struct()

class ToolTip(
    @field:Position(0) val icon: String,
    @field:Position(1) val pixmaps: List<@JvmSuppressWildcards Pixmap>,
    @field:Position(2) val title: String,
    @field:Position(3) val text: String,
) : Struct()

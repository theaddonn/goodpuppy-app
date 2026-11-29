package dev.theaddonn.goodpuppy.desktop.notify

import org.freedesktop.dbus.annotations.DBusInterfaceName
import org.freedesktop.dbus.annotations.DBusMemberName
import org.freedesktop.dbus.interfaces.DBusInterface
import org.freedesktop.dbus.messages.DBusSignal
import org.freedesktop.dbus.types.UInt32
import org.freedesktop.dbus.types.Variant

/** The part of the desktop notification specification that the app uses. */
@DBusInterfaceName("org.freedesktop.Notifications")
internal interface FreedesktopNotifications : DBusInterface {
    @DBusMemberName("Notify")
    fun post(
        appName: String,
        replacesId: UInt32,
        appIcon: String,
        summary: String,
        body: String,
        actions: List<String>,
        hints: Map<String, @JvmSuppressWildcards Variant<*>>,
        expireTimeout: Int,
    ): UInt32

    @DBusMemberName("CloseNotification")
    fun withdraw(id: UInt32)

    @DBusMemberName("GetCapabilities")
    fun capabilities(): List<String>

    class ActionInvoked(path: String, val id: UInt32, val key: String) : DBusSignal(path, id, key)

    class NotificationClosed(path: String, val id: UInt32, val reason: UInt32) : DBusSignal(path, id, reason)
}

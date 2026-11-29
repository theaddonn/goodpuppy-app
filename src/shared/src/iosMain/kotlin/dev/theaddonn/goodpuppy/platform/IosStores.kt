@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package dev.theaddonn.goodpuppy.platform

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSUserDefaults
import platform.Foundation.create
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.SecItemUpdate
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData
import platform.UIKit.UIApplication

internal class UserDefaultsStore : KeyValueStore {
    private val defaults = NSUserDefaults.standardUserDefaults

    override fun get(key: String): String? = defaults.stringForKey(key)

    override fun set(key: String, value: String?) {
        if (value == null) defaults.removeObjectForKey(key) else defaults.setObject(value, forKey = key)
    }
}

private const val SERVICE = "dev.theaddonn.goodpuppy"
private const val INSTALLED = "installed"

/**
 * The Keychain, readable from the first unlock after a reboot (so the background check works on a
 * locked phone) and never copied to another device.
 */
internal class KeychainStore : KeyValueStore {
    init {
        // Keychain items outlive the app; user defaults don't. Without the marker this is a new
        // installation, and whatever is left belongs to the deleted one. While the device is locked
        // a missing marker could also mean unreadable defaults, so nothing is removed then.
        val defaults = NSUserDefaults.standardUserDefaults
        if (!defaults.boolForKey(INSTALLED) && UIApplication.sharedApplication.isProtectedDataAvailable()) {
            delete(item())
            defaults.setBool(true, forKey = INSTALLED)
        }
    }

    override fun get(key: String): String? = memScoped {
        val result = alloc<CFTypeRefVar>()
        val query = item(key) + mapOf(kSecReturnData to kCFBooleanTrue, kSecMatchLimit to kSecMatchLimitOne)
        val status = withDictionary(query) { SecItemCopyMatching(it, result.ptr) }
        if (status != errSecSuccess) {
            if (status != errSecItemNotFound) println("Keychain read failed: $status")
            return@memScoped null
        }
        (CFBridgingRelease(result.value) as? NSData)?.toByteArray()?.decodeToString()
    }

    override fun set(key: String, value: String?) {
        if (value == null) {
            delete(item(key))
            return
        }
        val attributes = mapOf<CFStringRef?, Any?>(
            kSecValueData to value.encodeToByteArray().toNSData(),
            kSecAttrAccessible to kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly,
        )
        var status = withDictionary(item(key)) { query -> withDictionary(attributes) { SecItemUpdate(query, it) } }
        if (status == errSecItemNotFound) status = withDictionary(item(key) + attributes) { SecItemAdd(it, null) }
        if (status != errSecSuccess) println("Keychain write failed: $status")
    }

    /** One item, or with no key all of the app's items. */
    private fun item(key: String? = null): Map<CFStringRef?, Any?> = buildMap {
        put(kSecClass, kSecClassGenericPassword)
        put(kSecAttrService, SERVICE)
        if (key != null) put(kSecAttrAccount, key)
    }

    private fun delete(query: Map<CFStringRef?, Any?>) {
        val status = withDictionary(query) { SecItemDelete(it) }
        if (status != errSecSuccess && status != errSecItemNotFound) println("Keychain delete failed: $status")
    }

    /** A CFDictionary for the duration of [block]. Values are CF constants or Kotlin objects. */
    private fun <T> withDictionary(entries: Map<CFStringRef?, Any?>, block: (CFDictionaryRef?) -> T): T {
        val dictionary = CFDictionaryCreateMutable(
            null,
            0,
            kCFTypeDictionaryKeyCallBacks.ptr,
            kCFTypeDictionaryValueCallBacks.ptr,
        )
        try {
            for ((key, value) in entries) {
                if (value is CPointer<*>) {
                    CFDictionaryAddValue(dictionary, key, value)
                } else {
                    // The dictionary takes its own reference.
                    val retained = CFBridgingRetain(value)
                    CFDictionaryAddValue(dictionary, key, retained)
                    CFRelease(retained)
                }
            }
            return block(dictionary)
        } finally {
            CFRelease(dictionary)
        }
    }
}

private fun ByteArray.toNSData(): NSData =
    if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }

private fun NSData.toByteArray(): ByteArray = bytes?.readBytes(length.toInt()) ?: ByteArray(0)

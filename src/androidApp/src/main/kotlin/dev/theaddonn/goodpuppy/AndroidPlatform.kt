package dev.theaddonn.goodpuppy

import android.app.Activity
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.verify.domain.DomainVerificationManager
import android.content.pm.verify.domain.DomainVerificationUserState
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.edit
import androidx.core.net.toUri
import dev.theaddonn.goodpuppy.notify.AndroidNotifications
import dev.theaddonn.goodpuppy.notify.CHANNEL_CONNECTION
import dev.theaddonn.goodpuppy.notify.RealtimeService
import dev.theaddonn.goodpuppy.notify.SyncWorker
import dev.theaddonn.goodpuppy.platform.KeyValueStore
import dev.theaddonn.goodpuppy.platform.Platform

/**
 * App-private preferences. The manifest disables backup, so the session token never leaves the
 * device. The file name and keys are those of version 1.0.
 */
private class Preferences(context: Context) : KeyValueStore {
    private val prefs = context.getSharedPreferences("goodpuppy", Context.MODE_PRIVATE)

    override fun get(key: String): String? = when {
        // 1.0 stored this one flag as a boolean under another name; don't ask again after the update.
        key == "asked_permission" && !prefs.contains(key) ->
            "true".takeIf { prefs.getBoolean("asked_notification_permission", false) }

        else -> prefs.getString(key, null)
    }

    override fun set(key: String, value: String?) = prefs.edit {
        if (value == null) remove(key) else putString(key, value)
    }
}

class AndroidPlatform(private val context: Application) : Platform {
    /** The visible activity, so that browser, share sheet and settings open on top of the app. */
    private var activity: Activity? = null

    init {
        context.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(resumed: Activity) {
                activity = resumed
            }

            override fun onActivityPaused(paused: Activity) {
                if (activity === paused) activity = null
            }

            override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit

            override fun onActivityStarted(activity: Activity) = Unit

            override fun onActivityStopped(activity: Activity) = Unit

            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit

            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    override val name = "Android"
    override val store: KeyValueStore = Preferences(context)
    override val secrets: KeyValueStore = store
    override val notifications = AndroidNotifications(context)
    override val supportsInstantNotifications = true

    private val wakeLock = context.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "goodpuppy:sync")
        .apply { setReferenceCounted(false) }

    override fun updateBackgroundWork(signedIn: Boolean, instant: Boolean) {
        if (signedIn) SyncWorker.schedule(context) else SyncWorker.cancel(context)
        RealtimeService.apply(context)
    }

    override fun keepAwake() = wakeLock.acquire(10_000)

    override fun openUrl(url: String) {
        start(Intent(Intent.ACTION_VIEW, url.toUri()))
    }

    override fun share(subject: String, text: String): Boolean {
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, subject)
            .putExtra(Intent.EXTRA_TEXT, text)
        return start(Intent.createChooser(send, null))
    }

    override fun copy(text: String) {
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("GoodPuppy", text))
    }

    override fun openNotificationSettings() {
        start(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
        )
    }

    override fun openConnectionNotificationSettings() {
        start(
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL_CONNECTION),
        )
    }

    // Before Android 12 the system asks which app to use, so there is nothing to set up.
    override fun linksNeedSetup(): Boolean {
        if (Build.VERSION.SDK_INT < 31) return false
        val state = context.getSystemService(DomainVerificationManager::class.java)
            .getDomainVerificationUserState(context.packageName) ?: return false
        val host = state.hostToStateMap["goodpuppy.app"] ?: return false
        return !state.isLinkHandlingAllowed || host == DomainVerificationUserState.DOMAIN_STATE_NONE
    }

    override fun openLinkSettings() {
        if (Build.VERSION.SDK_INT < 31) return
        start(Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, "package:${context.packageName}".toUri()))
    }

    private fun start(intent: Intent): Boolean = runCatching {
        activity?.startActivity(intent) ?: context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess
}

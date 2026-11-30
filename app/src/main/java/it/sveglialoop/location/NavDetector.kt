package it.sveglialoop.location

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import it.sveglialoop.alarm.AlarmActions

/**
 * Capisce se un navigatore (Google Maps, Waze, ...) sta guidando: durante la navigazione
 * questi navigatori mostrano una notifica fissa. Richiede l'"Accesso alle notifiche".
 */
class NavDetector : NotificationListenerService() {

    companion object {
        val NAV_PACKAGES = setOf(
            "com.google.android.apps.maps",
            "com.google.android.apps.mapslite",
            "com.waze",
            "com.here.app.maps",
            "com.sygic.aura",
            "com.tomtom.gplay.navapp",
            "com.tomtom.amigo.huawei",
            "net.osmand",
            "net.osmand.plus",
            "app.organicmaps",
            "com.mapswithme.maps.pro",
            "com.google.android.projection.gearhead", // Android Auto
        )
        private const val PREFS = "nav"
        private const val KEY = "navigating"

        fun hasAccess(context: Context): Boolean {
            val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
            val me = ComponentName(context, NavDetector::class.java).flattenToString()
            return flat.split(':').any { it == me }
        }

        fun isNavigating(context: Context): Boolean =
            hasAccess(context) && context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)

        private fun isNavNotification(sbn: StatusBarNotification): Boolean =
            sbn.packageName in NAV_PACKAGES &&
                (sbn.notification.category == Notification.CATEGORY_NAVIGATION || sbn.isOngoing)
    }

    private fun refresh() {
        val now = runCatching { activeNotifications.orEmpty().any { isNavNotification(it) } }.getOrDefault(false)
        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY, false) != now) {
            prefs.edit().putBoolean(KEY, now).apply()
            AlarmActions.onNavigationChanged(this)
        }
    }

    override fun onListenerConnected() = refresh()

    override fun onListenerDisconnected() {
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, false).apply()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName in NAV_PACKAGES) refresh()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.packageName in NAV_PACKAGES) refresh()
    }
}

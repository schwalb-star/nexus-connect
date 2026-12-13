package de.nexusconnect.app.settings

import android.content.Context

object SettingsStore {

    private const val PREFS_NAME = "nexus_app_settings"

    private const val SHOW_DEVICE_INFO = "show_device_info"
    private const val SHOW_CONNECTION_INFO = "show_connection_info"
    private const val SHOW_APP_INFO = "show_app_info"

    private fun preferences(context: Context) =
        context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE
        )

    fun showDeviceInfo(context: Context): Boolean =
        preferences(context).getBoolean(SHOW_DEVICE_INFO, true)

    fun setShowDeviceInfo(context: Context, enabled: Boolean) {
        preferences(context).edit()
            .putBoolean(SHOW_DEVICE_INFO, enabled)
            .apply()
    }

    fun showConnectionInfo(context: Context): Boolean =
        preferences(context).getBoolean(SHOW_CONNECTION_INFO, true)

    fun setShowConnectionInfo(context: Context, enabled: Boolean) {
        preferences(context).edit()
            .putBoolean(SHOW_CONNECTION_INFO, enabled)
            .apply()
    }

    fun showAppInfo(context: Context): Boolean =
        preferences(context).getBoolean(SHOW_APP_INFO, true)

    fun setShowAppInfo(context: Context, enabled: Boolean) {
        preferences(context).edit()
            .putBoolean(SHOW_APP_INFO, enabled)
            .apply()
    }
}

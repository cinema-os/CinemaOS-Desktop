package com.nuvio.app.core.analytics

import com.nuvio.app.core.build.AppVersionConfig
import platform.Foundation.NSLocale
import platform.Foundation.NSUserDefaults
import platform.Foundation.preferredLanguages
import platform.UIKit.UIDevice

internal actual object AnalyticsPlatform {
    private const val PREFIX = "cinemaos_analytics_"

    actual val platform: String = "ios"
    actual val appVersion: String get() = AppVersionConfig.VERSION_NAME
    actual val os: String get() = UIDevice.currentDevice.systemName
    actual val osVersion: String get() = UIDevice.currentDevice.systemVersion
    actual val device: String get() = UIDevice.currentDevice.model
    actual val language: String
        get() = NSLocale.preferredLanguages.firstOrNull()?.toString().orEmpty().substringBefore('-')

    actual fun load(key: String): String? = NSUserDefaults.standardUserDefaults.stringForKey(PREFIX + key)

    actual fun save(key: String, value: String?) {
        if (value == null) {
            NSUserDefaults.standardUserDefaults.removeObjectForKey(PREFIX + key)
        } else {
            NSUserDefaults.standardUserDefaults.setObject(value, forKey = PREFIX + key)
        }
    }
}

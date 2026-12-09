package com.nuvio.app.features.settings

import com.nuvio.app.features.profiles.ProfileRepository
import kotlinx.serialization.json.JsonObject

internal expect object ThemeSettingsStorage {
    fun loadSelectedTheme(profileId: Int = ProfileRepository.activeProfileId): String?
    fun saveSelectedTheme(themeName: String)
    fun loadCustomThemeColors(profileId: Int = ProfileRepository.activeProfileId): String?
    fun saveCustomThemeColors(colors: String)
    fun loadAmoledEnabled(): Boolean?
    fun saveAmoledEnabled(enabled: Boolean)
    fun loadLiquidGlassNativeTabBarEnabled(): Boolean?
    fun saveLiquidGlassNativeTabBarEnabled(enabled: Boolean)
    fun loadDesktopNavigationLayout(): String?
    fun saveDesktopNavigationLayout(layoutName: String)
    fun loadSelectedAppLanguage(): String?
    fun saveSelectedAppLanguage(languageCode: String)
    fun applySelectedAppLanguage(languageCode: String)
    fun loadNavBarStyle(): String?
    fun saveNavBarStyle(styleKey: String)
    fun loadSolidNavigationBar(): Boolean?
    fun saveSolidNavigationBar(enabled: Boolean)
    fun loadCalendarMyShows(): Boolean?
    fun saveCalendarMyShows(enabled: Boolean)
    fun loadShowMyShowsCalendar(): Boolean?
    fun saveShowMyShowsCalendar(enabled: Boolean)
    fun loadNavBarGlowEnabled(): Boolean?
    fun saveNavBarGlowEnabled(enabled: Boolean)
    fun loadHiddenNavigationPages(): String?
    fun saveHiddenNavigationPages(pages: String)
    fun exportToSyncPayload(): JsonObject
    fun replaceFromSyncPayload(payload: JsonObject)
}

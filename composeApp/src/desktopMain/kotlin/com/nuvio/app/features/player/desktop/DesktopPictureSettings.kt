package com.nuvio.app.features.player.desktop

import com.nuvio.app.core.storage.DesktopStorage

/**
 * The player's picture settings. A choice left on automatic is not sent to mpv at all, so each
 * system keeps the defaults its native player sets up.
 */
internal object DesktopPictureSettings {
    private val store = DesktopStorage.store("cinemaos_picture")

    /** In the order the panel lists them; an empty value is automatic. */
    private val toneMappings = listOf("", "bt.2390", "mobius", "reinhard", "hable", "clip")
    private val switches = listOf("deband", "hdrPeak", "smooth")
    private val levels = listOf("brightness", "contrast", "saturation", "gamma")

    /** Every mpv option the panel can change. */
    val options = listOf("tone-mapping", "deband", "hdr-compute-peak", "interpolation", "video-sync") + levels

    /** Takes one change sent by the panel; false when [type] is not one of its messages. */
    fun handle(type: String, value: Double): Boolean {
        val name = type.removePrefix("picture.")
        if (name == type) return false
        val number = value.toInt()
        when {
            name == "reset" -> (switches + levels + "toneMapping").forEach(store::remove)
            name == "toneMapping" -> store.putString(name, toneMappings.getOrNull(number)?.takeIf { it.isNotEmpty() })
            // 0 automatic, 1 on, 2 off.
            name in switches -> store.putString(name, when (number) { 1 -> "yes"; 2 -> "no"; else -> null })
            name in levels -> store.putString(name, number.coerceIn(-50, 50).takeIf { it != 0 }?.toString())
        }
        return true
    }

    /** The mpv options that differ from the player's own defaults. */
    fun overrides(): Map<String, String> = buildMap {
        store.getString("toneMapping")?.let { put("tone-mapping", it) }
        store.getString("deband")?.let { put("deband", it) }
        store.getString("hdrPeak")?.let { put("hdr-compute-peak", it) }
        store.getString("smooth")?.let {
            put("interpolation", it)
            // Interpolation only works when mpv times frames against the display.
            if (it == "yes") put("video-sync", "display-resample")
        }
        levels.forEach { name -> store.getString(name)?.let { put(name, it) } }
    }

    fun toJson(): String = buildString {
        append("{\"toneMapping\":")
        append(toneMappings.indexOf(store.getString("toneMapping").orEmpty()).coerceAtLeast(0))
        switches.forEach { name ->
            val choice = when (store.getString(name)) { "yes" -> 1; "no" -> 2; else -> 0 }
            append(",\"").append(name).append("\":").append(choice)
        }
        levels.forEach { name -> append(",\"").append(name).append("\":").append(store.getInt(name) ?: 0) }
        append('}')
    }
}

package com.nuvio.app.features.player.desktop

import java.io.File

/**
 * Second player for links libmpv cannot open: hands the current link (with its Referer,
 * User-Agent and other headers) to an installed VLC. Nothing is bundled; VLC is used only
 * when the user has it installed.
 */
internal object DesktopVlcFallback {
    private val candidates: List<String> by lazy {
        val os = System.getProperty("os.name").orEmpty().lowercase()
        when {
            os.contains("mac") -> listOf(
                "/Applications/VLC.app/Contents/MacOS/VLC",
                System.getProperty("user.home") + "/Applications/VLC.app/Contents/MacOS/VLC",
            )
            os.contains("win") -> listOfNotNull(
                System.getenv("ProgramFiles")?.let { "$it\\VideoLAN\\VLC\\vlc.exe" },
                System.getenv("ProgramFiles(x86)")?.let { "$it\\VideoLAN\\VLC\\vlc.exe" },
                "C:\\Program Files\\VideoLAN\\VLC\\vlc.exe",
            )
            else -> listOf("/usr/bin/vlc", "/snap/bin/vlc", "/usr/local/bin/vlc")
        }
    }

    fun executable(): String? = candidates.firstOrNull { File(it).canExecute() }

    val isAvailable: Boolean by lazy { executable() != null }

    /** Opens [url] in VLC; returns false when VLC is missing or could not start. */
    fun play(url: String, headers: Map<String, String>, title: String?): Boolean {
        val vlc = executable() ?: return false
        if (url.isBlank()) return false
        fun header(name: String) = headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
        val command = buildList {
            add(vlc)
            header("Referer")?.let { add("--http-referrer=$it") }
            header("User-Agent")?.let { add("--http-user-agent=$it") }
            title?.takeIf { it.isNotBlank() }?.let { add("--meta-title=$it") }
            add("--play-and-exit")
            add(url)
        }
        return runCatching { ProcessBuilder(command).redirectErrorStream(true).start() }.isSuccess
    }
}

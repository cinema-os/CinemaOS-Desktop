package com.nuvio.app.features.player

import androidx.compose.runtime.Composable
import com.nuvio.app.features.addons.httpGetTextWithHeaders
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal const val MaxSubtitleFileBytes = 5 * 1024 * 1024
private const val MaxImportedSubtitles = 200
private const val ImportedIndexName = "imported.json"
private const val ImportedIdPrefix = "imported:"

/** A subtitle file the user picked, before it is checked and stored. */
internal class PickedSubtitleFile(val name: String, val bytes: ByteArray)

@Serializable
internal data class ImportedSubtitle(
    /** Title or episode the file was imported for. */
    val itemId: String,
    /** Name of the copy this app keeps. */
    val fileName: String,
    val displayName: String,
    val language: String,
)

/** Subtitle files the user imported, kept on this device with the title or episode they belong to. */
internal object ImportedSubtitles {
    private val json = Json { ignoreUnknownKeys = true }

    fun forItem(itemId: String): List<AddonSubtitle> =
        load().filter { it.itemId == itemId }.map { it.toAddonSubtitle() }

    /** Stores [file] for [itemId]; fails when it isn't a subtitle this app can show. */
    fun import(itemId: String, file: PickedSubtitleFile): AddonSubtitle {
        require(file.bytes.size in 1..MaxSubtitleFileBytes)
        val text = decodeSubtitleText(file.bytes)
        val extension = requireNotNull(subtitleFileExtension(text))
        val hash = "$itemId|${file.name}|$text".fold(1125899906842597L) { hash, char -> 31 * hash + char.code }
        val entry = ImportedSubtitle(
            itemId = itemId,
            fileName = "sub-${hash.toULong().toString(16)}.$extension",
            displayName = file.name.substringBeforeLast('.').take(120).ifBlank { file.name },
            language = subtitleLanguageFromFileName(file.name),
        )
        ImportedSubtitleStorage.write(entry.fileName, text)
        val all = listOf(entry) + load().filterNot { it.fileName == entry.fileName }
        all.drop(MaxImportedSubtitles).forEach { ImportedSubtitleStorage.remove(it.fileName) }
        ImportedSubtitleStorage.write(ImportedIndexName, json.encodeToString(all.take(MaxImportedSubtitles)))
        return entry.toAddonSubtitle()
    }

    /** Text of an imported subtitle; null when [url] is any other subtitle. */
    fun textFor(url: String): String? {
        if (!url.isLocalSubtitleUri()) return null
        val fileName = url.substringAfterLast('/')
        if (!isImportedSubtitleFileName(fileName)) return null
        return ImportedSubtitleStorage.read(fileName)
    }

    fun isImportedId(id: String?): Boolean = id?.startsWith(ImportedIdPrefix) == true

    private fun load(): List<ImportedSubtitle> = runCatching {
        json.decodeFromString<List<ImportedSubtitle>>(ImportedSubtitleStorage.read(ImportedIndexName) ?: return emptyList())
            .filter { isImportedSubtitleFileName(it.fileName) }
    }.getOrDefault(emptyList())

    private fun ImportedSubtitle.toAddonSubtitle() = AddonSubtitle(
        id = ImportedIdPrefix + fileName,
        url = ImportedSubtitleStorage.url(fileName),
        language = language,
        display = displayName,
    )
}

private val ImportedFileNameRegex = Regex("sub-[a-f0-9]{1,16}\\.(srt|vtt|ass)")

internal fun isImportedSubtitleFileName(name: String): Boolean = ImportedFileNameRegex.matches(name)

/** Reads a subtitle's text from this device when it was imported, else from its address. */
internal suspend fun loadSubtitleText(url: String, headers: Map<String, String>): String =
    ImportedSubtitles.textFor(url) ?: httpGetTextWithHeaders(url = url, headers = headers)

/** The format the text really is in, whatever the file was called; null when it holds no subtitles. */
internal fun subtitleFileExtension(text: String): String? {
    val start = text.trimStart()
    return when {
        start.startsWith("WEBVTT") -> "vtt"
        text.contains("[Events]", ignoreCase = true) && text.contains("Dialogue:", ignoreCase = true) -> "ass"
        SubtitleTimeLineRegex.containsMatchIn(text) -> "srt"
        else -> null
    }
}

private val SubtitleTimeLineRegex = Regex("""\d{1,2}:\d{2}:\d{2}[,.]\d{1,3}\s*-->\s*\d{1,2}:\d{2}:\d{2}""")

/** Language written at the end of the name, as in "Movie.2024.en.srt" or "Movie [Hindi].srt"; "und" without one. */
internal fun subtitleLanguageFromFileName(name: String): String {
    val words = name.substringBeforeLast('.')
        .split('.', '_', '-', ' ', '(', ')', '[', ']')
        .filter { it.isNotBlank() }
        .map { it.lowercase() }
        .dropLastWhile { it in SubtitleNameTags }
    fun languageAt(fromEnd: Int): String? = words.drop(1).asReversed().getOrNull(fromEnd)
        ?.let(::normalizeLanguageCode)
        ?.takeIf { languageLabelResForCode(it) != null }
    // "hi" is Hindi, except after a language, where it means hearing impaired: "Movie.en.hi.srt".
    return (if (words.lastOrNull() == "hi") languageAt(1) else null) ?: languageAt(0) ?: "und"
}

private val SubtitleNameTags = setOf("sdh", "cc", "forced", "full", "sub", "subs", "subtitle", "subtitles", "utf8", "utf")

/** UTF-8 and UTF-16 as marked, UTF-8 where it is valid, and the usual Windows encoding for the rest. */
internal fun decodeSubtitleText(bytes: ByteArray): String {
    fun at(index: Int) = bytes.getOrNull(index)?.toInt()?.and(0xff) ?: -1
    val text = when {
        at(0) == 0xff && at(1) == 0xfe -> decodeUtf16(bytes, littleEndian = true)
        at(0) == 0xfe && at(1) == 0xff -> decodeUtf16(bytes, littleEndian = false)
        else -> try {
            bytes.decodeToString(throwOnInvalidSequence = true)
        } catch (_: Exception) {
            decodeWindows1252(bytes)
        }
    }
    return text.removePrefix("\uFEFF")
}

private fun decodeUtf16(bytes: ByteArray, littleEndian: Boolean): String = buildString(bytes.size / 2) {
    for (index in 2 until bytes.size - 1 step 2) {
        val first = bytes[index].toInt() and 0xff
        val second = bytes[index + 1].toInt() and 0xff
        append((if (littleEndian) (second shl 8) or first else (first shl 8) or second).toChar())
    }
}

/** Characters of the bytes 0x80 to 0x9F, the only ones where Windows-1252 differs from Latin-1. */
private const val Windows1252High =
    "\u20AC\uFFFD\u201A\u0192\u201E\u2026\u2020\u2021\u02C6\u2030\u0160\u2039\u0152\uFFFD\u017D\uFFFD" +
        "\uFFFD\u2018\u2019\u201C\u201D\u2022\u2013\u2014\u02DC\u2122\u0161\u203A\u0153\uFFFD\u017E\u0178"

private fun decodeWindows1252(bytes: ByteArray): String = buildString(bytes.size) {
    bytes.forEach { byte ->
        val code = byte.toInt() and 0xff
        append(if (code in 0x80..0x9f) Windows1252High[code - 0x80] else code.toChar())
    }
}

/** This app's own folder for imported subtitle files. */
internal expect object ImportedSubtitleStorage {
    fun read(name: String): String?
    fun write(name: String, text: String)
    fun remove(name: String)
    fun url(name: String): String
}

/** Opens the system's file picker. The result is null when the user closes it without a choice. */
@Composable
internal expect fun rememberSubtitleFilePicker(
    title: String,
    onResult: (Result<PickedSubtitleFile>?) -> Unit,
): () -> Unit

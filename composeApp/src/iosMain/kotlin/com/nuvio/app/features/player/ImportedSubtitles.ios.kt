package com.nuvio.app.features.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.uikit.LocalUIViewController
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.Foundation.NSFileManager
import platform.Foundation.NSHomeDirectory
import platform.Foundation.NSURL
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerMode
import platform.UIKit.UIDocumentPickerViewController
import platform.darwin.NSObject
import platform.posix.SEEK_END
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fread
import platform.posix.fseek
import platform.posix.ftell
import platform.posix.fwrite
import platform.posix.rename
import platform.posix.rewind

@OptIn(ExperimentalForeignApi::class)
internal actual object ImportedSubtitleStorage {
    // Built on every call: iOS moves the app's folder when the app is updated.
    private val directory get() = "${NSHomeDirectory()}/Library/Application Support/imported-subtitles"

    private fun path(name: String): String {
        require(name == "imported.json" || isImportedSubtitleFileName(name))
        return "$directory/$name"
    }

    actual fun read(name: String): String? = readSubtitleFile(path(name))?.decodeToString()

    actual fun write(name: String, text: String) {
        check(NSFileManager.defaultManager.createDirectoryAtPath(directory, true, null, null))
        val target = path(name)
        val temporary = "$target.tmp"
        val bytes = text.encodeToByteArray()
        val file = requireNotNull(fopen(temporary, "wb"))
        try {
            bytes.usePinned { check(fwrite(it.addressOf(0), 1.convert(), bytes.size.convert(), file).toInt() == bytes.size) }
        } finally {
            fclose(file)
        }
        check(rename(temporary, target) == 0)
    }

    actual fun remove(name: String) { NSFileManager.defaultManager.removeItemAtPath(path(name), null) }

    actual fun url(name: String): String = requireNotNull(NSURL.fileURLWithPath(path(name)).absoluteString)
}

@OptIn(ExperimentalForeignApi::class)
private fun readSubtitleFile(path: String): ByteArray? {
    val file = fopen(path, "rb") ?: return null
    return try {
        if (fseek(file, 0, SEEK_END) != 0) return null
        val size = ftell(file)
        // Twice the import limit: a file grows when it is stored as UTF-8.
        if (size !in 1..2L * MaxSubtitleFileBytes) return null
        rewind(file)
        ByteArray(size.toInt()).also { bytes ->
            bytes.usePinned { check(fread(it.addressOf(0), 1.convert(), bytes.size.convert(), file).toInt() == bytes.size) }
        }
    } finally {
        fclose(file)
    }
}

@Composable
internal actual fun rememberSubtitleFilePicker(
    title: String,
    onResult: (Result<PickedSubtitleFile>?) -> Unit,
): () -> Unit {
    val presenter = LocalUIViewController.current
    val scope = rememberCoroutineScope()
    val latestResult = rememberUpdatedState(onResult)
    val delegate = remember {
        object : NSObject(), UIDocumentPickerDelegateProtocol {
            override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
                val url = didPickDocumentsAtURLs.firstOrNull() as? NSURL ?: return latestResult.value(null)
                scope.launch {
                    val result = withContext(Dispatchers.Default) {
                        val accessed = url.startAccessingSecurityScopedResource()
                        try {
                            runCatching {
                                PickedSubtitleFile(
                                    url.lastPathComponent.orEmpty(),
                                    requireNotNull(readSubtitleFile(requireNotNull(url.path))),
                                )
                            }
                        } finally {
                            if (accessed) url.stopAccessingSecurityScopedResource()
                        }
                    }
                    latestResult.value(result)
                }
            }

            override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
                latestResult.value(null)
            }
        }
    }
    return {
        val picker = UIDocumentPickerViewController(
            documentTypes = listOf("public.text", "public.data"),
            inMode = UIDocumentPickerMode.UIDocumentPickerModeImport,
        )
        picker.delegate = delegate
        picker.allowsMultipleSelection = false
        presenter.presentViewController(picker, true, null)
    }
}

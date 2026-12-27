package com.nuvio.app.features.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import com.nuvio.app.core.storage.DesktopStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import javax.swing.SwingUtilities

internal actual object ImportedSubtitleStorage {
    private fun file(name: String): Path {
        require(name == "imported.json" || isImportedSubtitleFileName(name))
        return DesktopStorage.rootDir.resolve("imported-subtitles").resolve(name)
    }

    actual fun read(name: String): String? = file(name).takeIf { Files.isRegularFile(it) }?.let(Files::readString)

    actual fun write(name: String, text: String) {
        val target = file(name)
        Files.createDirectories(target.parent)
        val temporary = target.resolveSibling(target.fileName.toString() + ".tmp")
        Files.writeString(temporary, text)
        Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING)
    }

    actual fun remove(name: String) {
        Files.deleteIfExists(file(name))
    }

    actual fun url(name: String): String = file(name).toUri().toString()
}

private val SubtitleFileExtensions = setOf("srt", "vtt", "ass", "ssa", "txt")

@Composable
internal actual fun rememberSubtitleFilePicker(
    title: String,
    onResult: (Result<PickedSubtitleFile>?) -> Unit,
): () -> Unit {
    val scope = rememberCoroutineScope()
    val latestResult = rememberUpdatedState(onResult)
    return {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    var picked: Path? = null
                    SwingUtilities.invokeAndWait {
                        val dialog = FileDialog(null as Frame?, title, FileDialog.LOAD).apply {
                            setFilenameFilter { _, name -> name.substringAfterLast('.', "").lowercase() in SubtitleFileExtensions }
                            isVisible = true
                        }
                        picked = dialog.file?.let { Path.of(dialog.directory, it) }
                    }
                    picked?.let { path ->
                        require(Files.size(path) <= MaxSubtitleFileBytes)
                        PickedSubtitleFile(path.fileName.toString(), Files.readAllBytes(path))
                    }
                }
            }
            latestResult.value(
                result.fold(onSuccess = { file -> file?.let { Result.success(it) } }, onFailure = { Result.failure(it) }),
            )
        }
    }
}

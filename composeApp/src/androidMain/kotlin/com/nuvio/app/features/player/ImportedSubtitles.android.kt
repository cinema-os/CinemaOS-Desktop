package com.nuvio.app.features.player

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

internal actual object ImportedSubtitleStorage {
    private fun file(name: String): File {
        require(name == "imported.json" || isImportedSubtitleFileName(name))
        val context = requireNotNull(PlayerSettingsStorage.applicationContext())
        return File(context.filesDir, "imported-subtitles").resolve(name)
    }

    actual fun read(name: String): String? = file(name).takeIf { it.isFile }?.readText()

    actual fun write(name: String, text: String) {
        val target = file(name)
        target.parentFile?.mkdirs()
        val temporary = File(target.path + ".tmp")
        temporary.writeText(text)
        check(temporary.renameTo(target))
    }

    actual fun remove(name: String) { file(name).delete() }

    actual fun url(name: String): String = Uri.fromFile(file(name)).toString()
}

@Composable
internal actual fun rememberSubtitleFilePicker(
    title: String,
    onResult: (Result<PickedSubtitleFile>?) -> Unit,
): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val latestResult = rememberUpdatedState(onResult)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) {
            latestResult.value(null)
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val resolver = context.contentResolver
                    val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                        if (it.moveToFirst()) it.getString(0) else null
                    } ?: uri.lastPathSegment.orEmpty()
                    val bytes = requireNotNull(resolver.openInputStream(uri)).use { input ->
                        val output = ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            require(output.size() + count <= MaxSubtitleFileBytes)
                            output.write(buffer, 0, count)
                        }
                        output.toByteArray()
                    }
                    PickedSubtitleFile(name, bytes)
                }
            }
            latestResult.value(result)
        }
    }
    // Android has no type for .srt files that every file app knows, so the content is checked instead.
    return { launcher.launch(arrayOf("*/*")) }
}

package com.nuvio.app.core.storage

import java.nio.file.Files
import java.nio.file.attribute.FileTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class DesktopStorageTest {
    @Test
    fun unchanged_operations_do_not_rewrite_the_store() {
        val directory = Files.createTempDirectory("desktop-storage-test")
        val file = directory.resolve("preferences.properties")
        try {
            val store = DesktopStorage.Store(file)
            store.putString("key", "value")
            val sentinel = FileTime.fromMillis(1_000L)
            Files.setLastModifiedTime(file, sentinel)

            store.putString("key", "value")
            store.remove("missing")
            store.removeAll(listOf("also-missing"))

            assertEquals(sentinel, Files.getLastModifiedTime(file))

            store.putString("key", "updated")

            assertNotEquals(sentinel, Files.getLastModifiedTime(file))
        } finally {
            Files.deleteIfExists(file)
            Files.deleteIfExists(directory)
        }
    }

    @Test
    fun a_failed_save_keeps_the_last_good_file() {
        val directory = Files.createTempDirectory("desktop-storage-test")
        val file = directory.resolve("preferences.properties")
        val pending = directory.resolve("preferences.properties.tmp")
        try {
            DesktopStorage.Store(file).putString("key", "value")
            // A directory in the way makes the next save fail before it is swapped in.
            Files.createDirectory(pending)
            runCatching { DesktopStorage.Store(file).putString("key", "lost") }

            assertEquals("value", DesktopStorage.Store(file).getString("key"))

            Files.delete(pending)
            DesktopStorage.Store(file).putString("key", "updated")
            assertEquals("updated", DesktopStorage.Store(file).getString("key"))
        } finally {
            directory.toFile().deleteRecursively()
        }
    }
}

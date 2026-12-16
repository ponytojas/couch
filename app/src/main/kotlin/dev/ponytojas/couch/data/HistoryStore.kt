package dev.ponytojas.couch.data

import dev.ponytojas.couch.rec.History
import dev.ponytojas.couch.rec.Titles
import java.io.File
import java.io.IOException

/**
 * The viewing history on disk: one small text file, replaced whole. Blocking, off the main thread.
 */
class HistoryStore(private val file: File) {
    fun read(): Titles = History.decode(text())

    fun write(all: Titles) = write(History.encode(all))

    fun text(): String =
        try {
            if (file.isFile) file.readText() else ""
        } catch (_: IOException) {
            ""
        }

    /** Keeps the old file when the new one cannot be written. */
    @Synchronized
    fun write(text: String) {
        try {
            val tmp = File(file.path + ".tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(file)) tmp.delete()
        } catch (_: IOException) {}
    }
}

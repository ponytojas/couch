package dev.ponytojas.couch.data

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException

/**
 * The user's settings as a text file (see [Prefs.export]), for `scripts/backup.sh` and
 * `scripts/restore.sh`. Guarded like [SecretsProvider]: only the adb shell holds DUMP. The TMDB key
 * and the avatar are not part of it.
 */
class BackupProvider : ContentProvider() {
    override fun onCreate() = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (uri.pathSegments != listOf("settings")) throw FileNotFoundException("unknown")
        val context = context!!
        val file = File.createTempFile("backup", null, context.noBackupFilesDir)
        if (mode == "r") {
            file.writeText(BackupText.encode(Prefs(context).export()))
            val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            // The open descriptor keeps the content; nothing stays on disk.
            file.delete()
            return fd
        }
        return ParcelFileDescriptor.open(
            file,
            ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_TRUNCATE,
            Handler(Looper.getMainLooper()),
        ) { error ->
            if (error == null && file.length() in 1..MAX_BYTES)
                Prefs(context).restore(BackupText.decode(file.readText()))
            file.delete()
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<String>?,
        selection: String?,
        selectionArgs: Array<String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?) = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<String>?,
    ) = 0

    private companion object {
        const val MAX_BYTES = 2_000_000L
    }
}

/** One `key=value` per line, keys sorted, line breaks and backslashes escaped. */
object BackupText {
    fun encode(values: Map<String, String>): String =
        values.toSortedMap().entries.joinToString("") { (k, v) ->
            "$k=" + v.replace("\\", "\\\\").replace("\n", "\\n") + "\n"
        }

    fun decode(text: String): Map<String, String> =
        text
            .split('\n')
            .filter { '=' in it }
            .associate { it.substringBefore('=') to unescape(it.substringAfter('=')) }

    private fun unescape(s: String) = buildString {
        var i = 0
        while (i < s.length) {
            if (s[i] == '\\' && i + 1 < s.length) {
                append(if (s[i + 1] == 'n') '\n' else s[i + 1])
                i += 2
            } else append(s[i++])
        }
    }
}

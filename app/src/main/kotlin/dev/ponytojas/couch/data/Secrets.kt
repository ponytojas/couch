package dev.ponytojas.couch.data

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.FileNotFoundException

/**
 * The two things that are personal and never ship with the app: the user's avatar and the TMDB key.
 * Both live in private, non-backed-up files (`noBackupFilesDir`) and are written only through
 * [SecretsProvider]. Nothing here is ever logged.
 */
object Secrets {
    const val AUTHORITY = "dev.ponytojas.couch.secrets"
    const val AVATAR = "avatar"
    const val TMDB_KEY = "tmdb_key"
    const val MAX_AVATAR_BYTES = 512 * 1024
    const val MAX_KEY_BYTES = 512

    private lateinit var dir: File

    /** Bumped (main thread) whenever one of the files changed: observers re-read. */
    var version by mutableIntStateOf(0)
        private set

    fun init(context: Context) {
        dir = File(context.noBackupFilesDir, "secrets").also { it.mkdirs() }
    }

    fun file(name: String) = File(dir, name)

    /** The trimmed TMDB key, or null. */
    fun tmdbKey(): String? =
        try {
            file(TMDB_KEY).takeIf { it.isFile }?.readText()?.trim()?.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }

    /** Writes the key (on-TV entry); an empty key removes it. */
    fun setTmdbKey(key: String) {
        val k = key.trim()
        if (k.isEmpty()) file(TMDB_KEY).delete() else file(TMDB_KEY).writeText(k)
        version++
    }

    fun hasAvatar() = file(AVATAR).isFile

    internal fun limit(name: String) = if (name == AVATAR) MAX_AVATAR_BYTES else MAX_KEY_BYTES

    internal fun changed() {
        version++
    }
}

/**
 * Write-only provider for [Secrets], used by `scripts/set-avatar.sh` and `scripts/set-tmdb-key.sh`
 * through `adb shell content write`. It is exported but protected by `android.permission.DUMP`
 * (signature|privileged|development): the adb shell holds it, ordinary apps cannot. Reads are
 * refused outright, so even a holder cannot read the key back.
 */
class SecretsProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        Secrets.init(context!!)
        return true
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val name = uri.lastPathSegment
        if (uri.pathSegments.size != 1 || (name != Secrets.AVATAR && name != Secrets.TMDB_KEY))
            throw FileNotFoundException("unknown")
        if (!mode.startsWith("w") || mode.contains("r")) throw SecurityException("write only")
        val target = Secrets.file(name)
        val tmp = File(target.path + ".tmp")
        return ParcelFileDescriptor.open(
            tmp,
            ParcelFileDescriptor.MODE_WRITE_ONLY or
                ParcelFileDescriptor.MODE_CREATE or
                ParcelFileDescriptor.MODE_TRUNCATE,
            Handler(Looper.getMainLooper()),
        ) { error ->
            if (error == null && tmp.length() in 1..Secrets.limit(name).toLong()) {
                if (tmp.renameTo(target)) Secrets.changed() else tmp.delete()
            } else tmp.delete()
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
}

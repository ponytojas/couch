package dev.ponytojas.couch.core

class CacheFile(val name: String, val size: Long, val lastModified: Long)

object DiskTrim {
    /** Names to delete, oldest first, until the total is within [capBytes]. */
    fun plan(files: List<CacheFile>, capBytes: Long): List<String> {
        var total = files.sumOf { it.size }
        val out = ArrayList<String>()
        for (f in files.sortedBy { it.lastModified }) {
            if (total <= capBytes) break
            out += f.name
            total -= f.size
        }
        return out
    }
}

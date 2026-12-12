package dev.ponytojas.couch.core

import android.content.Intent

/** What kind of input an entry of the pill panel is (decides its icon and how it launches). */
enum class InputKind {
    LIVE_TV,
    HDMI,
    OTHER,
}

/** Whether something is plugged in, as the system reports it; [UNKNOWN] when it does not. */
enum class InputSignal {
    CONNECTED,
    STANDBY,
    DISCONNECTED,
    UNKNOWN,
}

/** One input as the system lists it. [hasChannels] only matters for tuners. */
data class SystemInput(
    val id: String,
    val label: String,
    val kind: InputKind,
    val signal: InputSignal,
    val parentId: String? = null,
    val hasChannels: Boolean = false,
    /** HDMI port number the input sits on (itself or behind a CEC device), when known. */
    val port: Int? = null,
    /**
     * Whether the device behind the input is powered on, as far as the system says: a CEC device
     * input stays CONNECTED even in standby, so its port's state is the one that follows the
     * device's power. Defaults to [signal].
     */
    val power: InputSignal = signal,
)

/** The user's changes to one input: a name of their own and/or hidden from the panel. */
data class InputOverride(val name: String? = null, val hidden: Boolean = false) {
    val isDefault: Boolean
        get() = name == null && !hidden
}

/** An input as couch shows it: the system's data with the user's changes applied. */
data class TvInput(
    val id: String,
    val name: String,
    val systemLabel: String,
    val kind: InputKind,
    val signal: InputSignal,
    val hidden: Boolean,
    /** [name] as listed: two unnamed inputs with the same label get their port appended. */
    val display: String = name,
    /** See [SystemInput.power]. */
    val power: InputSignal = signal,
)

/** Overrides in one preference string: `id TAB hidden(0|1) TAB name` per line. */
object InputOverrides {
    private const val SEP = '\t'

    fun encode(map: Map<String, InputOverride>): String =
        map.entries
            .filter { !it.value.isDefault }
            .joinToString("\n") {
                "${it.key}$SEP${if (it.value.hidden) 1 else 0}$SEP${it.value.name.orEmpty()}"
            }

    fun decode(s: String): Map<String, InputOverride> {
        val out = LinkedHashMap<String, InputOverride>()
        for (line in s.split('\n')) {
            val parts = line.split(SEP, limit = 3)
            if (parts.size < 3 || parts[0].isEmpty()) continue
            val o = InputOverride(clean(parts[2]), parts[1] == "1")
            if (!o.isDefault) out[parts[0]] = o
        }
        return out
    }

    /** A name without control characters or edge spaces; blank means "use the system's". */
    fun clean(name: String?): String? =
        name?.filter { !it.isISOControl() }?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_NAME)

    const val MAX_NAME = 32
}

object InputList {
    /**
     * What the panel can offer: one tuner entry (the first with channels, else the first), the
     * passthrough inputs, and a port input is replaced by the device behind it when HDMI-CEC lists
     * one (same screen, better name). Order: Live TV, then the rest by the system's own order.
     */
    fun collapse(system: List<SystemInput>): List<SystemInput> {
        val tuners = system.filter { it.kind == InputKind.LIVE_TV }
        val tuner = tuners.firstOrNull { it.hasChannels } ?: tuners.firstOrNull()
        val others = system.filter { it.kind != InputKind.LIVE_TV }
        val parents = others.mapNotNull { it.parentId }.toSet()
        return listOfNotNull(tuner) + others.filter { it.id !in parents }
    }

    /** System list plus the user's changes (in system order); names fall back to the system's. */
    fun merge(system: List<SystemInput>, overrides: Map<String, InputOverride>): List<TvInput> {
        val entries =
            collapse(system).map {
                val o = overrides[it.id] ?: InputOverride()
                it to
                    TvInput(
                        it.id,
                        o.name ?: it.label,
                        it.label,
                        it.kind,
                        it.signal,
                        o.hidden,
                        power = it.power,
                    )
            }
        val groups = entries.groupBy { it.second.name.lowercase() }
        return entries.map { (src, input) ->
            val same = groups.getValue(input.name.lowercase())
            val unnamed = same.all { overrides[it.first.id]?.name == null }
            if (unnamed && same.size > 1 && src.port != null)
                input.copy(display = disambiguate(input.name, src.port))
            else input
        }
    }

    /** "Juego" on port 2 becomes "Juego · HDMI 2". */
    fun disambiguate(name: String, port: Int) = "$name · HDMI $port"

    fun visible(list: List<TvInput>) = list.filterNot { it.hidden }
}

/** How an input is launched: pure so the intents can be unit-tested. */
object InputLaunch {
    const val FLAGS = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    const val CHANNEL_TYPE = "vnd.android.cursor.item/channel"
    const val LIVE_TV_PACKAGE = "com.sony.dtv.tvx"

    private const val BASE = "content://android.media.tv"
    private const val UNRESERVED = "-_.!~*'()"

    /** Same as `TvContract.buildChannelUriForPassthroughInput` (path segment, Uri.encode). */
    fun passthroughUri(inputId: String) = "$BASE/passthrough/${encode(inputId)}"

    fun channelUri(channelId: Long) = "$BASE/channel/$channelId"

    /** Percent-encodes like `android.net.Uri.encode`: only letters, digits and `-_.!~*'()` stay. */
    fun encode(s: String): String {
        val sb = StringBuilder()
        for (b in s.toByteArray(Charsets.UTF_8)) {
            val c = (b.toInt() and 0xff).toChar()
            if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in UNRESERVED) sb.append(c)
            else sb.append('%').append("%02X".format(b.toInt() and 0xff))
        }
        return sb.toString()
    }

    /** The URI an input opens: a tuner its channel (when one is known), anything else its port. */
    fun uriFor(kind: InputKind, inputId: String, channelId: Long?): String? =
        when (kind) {
            InputKind.LIVE_TV -> channelId?.let { channelUri(it) }
            else -> passthroughUri(inputId)
        }
}

package dev.ponytojas.couch.data

import android.content.Context
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import android.os.Handler
import android.os.Looper
import dev.ponytojas.couch.core.InputKind
import dev.ponytojas.couch.core.InputSignal
import dev.ponytojas.couch.core.SystemInput

/**
 * The TV's inputs from [TvInputManager] (no permission needed to list them; READ_TV_LISTINGS only
 * for the channel query). Everything here blocks: call it off the main thread.
 */
class TvInputSource(private val context: Context) {
    private val manager: TvInputManager?
        get() = context.getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager

    /** Tuners and passthrough inputs, hidden ones left out, in the system's own order. */
    fun load(): List<SystemInput> {
        val m = manager ?: return emptyList()
        return try {
            m.tvInputList.mapNotNull { info -> map(m, info) }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun map(m: TvInputManager, info: TvInputInfo): SystemInput? {
        val kind =
            when {
                info.type == TvInputInfo.TYPE_TUNER -> InputKind.LIVE_TV
                info.isPassthroughInput -> if (isHdmi(info)) InputKind.HDMI else InputKind.OTHER
                else -> return null
            }
        if (info.isHidden(context)) return null
        val label = (info.loadCustomLabel(context) ?: info.loadLabel(context))?.toString().orEmpty()
        val signal =
            when (runCatching { m.getInputState(info.id) }.getOrNull()) {
                TvInputManager.INPUT_STATE_CONNECTED -> InputSignal.CONNECTED
                TvInputManager.INPUT_STATE_CONNECTED_STANDBY -> InputSignal.STANDBY
                TvInputManager.INPUT_STATE_DISCONNECTED -> InputSignal.DISCONNECTED
                else -> InputSignal.UNKNOWN
            }
        return SystemInput(
            id = info.id,
            label = label.ifBlank { info.id.substringAfterLast('/') },
            kind = kind,
            // A tuner is always "there"; the state the system gives it says nothing about a signal.
            signal = if (kind == InputKind.LIVE_TV) InputSignal.UNKNOWN else signal,
            parentId = info.parentId,
            hasChannels = kind == InputKind.LIVE_TV && firstChannel(info.id) != null,
            port = if (kind == InputKind.LIVE_TV) null else port(info),
            power = if (kind == InputKind.LIVE_TV) InputSignal.UNKNOWN else power(m, info, signal),
        )
    }

    /**
     * Power of the device behind an input: a CEC device input is always CONNECTED (probed: the
     * PlayStation 4 in standby still reads 0), the port it sits on reads STANDBY then, so a child
     * takes its parent's state.
     */
    private fun power(m: TvInputManager, info: TvInputInfo, own: InputSignal): InputSignal {
        val parent = info.parentId ?: return own
        return when (runCatching { m.getInputState(parent) }.getOrNull()) {
            TvInputManager.INPUT_STATE_CONNECTED -> InputSignal.CONNECTED
            TvInputManager.INPUT_STATE_CONNECTED_STANDBY -> InputSignal.STANDBY
            TvInputManager.INPUT_STATE_DISCONNECTED -> InputSignal.DISCONNECTED
            else -> own
        }
    }

    /** The HDMI port, from the port input's id (`.../HW2`) or, for a CEC device, its parent's. */
    private fun port(info: TvInputInfo): Int? =
        listOfNotNull(info.id, info.parentId).firstNotNullOfOrNull {
            Regex("""/HW(\d+)$""").find(it)?.groupValues?.get(1)?.toIntOrNull()
        }

    private fun isHdmi(info: TvInputInfo) =
        info.type == TvInputInfo.TYPE_HDMI || info.parentId != null

    /** The first browsable channel of a tuner input, or null (none, or no access). */
    fun firstChannel(inputId: String): Long? =
        try {
            context.contentResolver
                .query(
                    TvContract.buildChannelsUriForInput(inputId),
                    arrayOf(TvContract.Channels._ID),
                    null,
                    null,
                    TvContract.Channels.COLUMN_DISPLAY_NUMBER + " ASC",
                )
                ?.use { if (it.moveToFirst()) it.getLong(0) else null }
        } catch (_: Throwable) {
            null
        }

    /** Registers [onChange] for inputs added, removed, updated or changing state; returns undo. */
    fun watch(onChange: () -> Unit): () -> Unit {
        val m = manager ?: return {}
        val cb =
            object : TvInputManager.TvInputCallback() {
                override fun onInputStateChanged(inputId: String, state: Int) = onChange()

                override fun onInputAdded(inputId: String) = onChange()

                override fun onInputRemoved(inputId: String) = onChange()

                override fun onInputUpdated(inputId: String) = onChange()
            }
        val registered = runCatching { m.registerCallback(cb, Handler(Looper.getMainLooper())) }
        return if (registered.isSuccess) {
            { runCatching { m.unregisterCallback(cb) } }
        } else {
            {}
        }
    }
}

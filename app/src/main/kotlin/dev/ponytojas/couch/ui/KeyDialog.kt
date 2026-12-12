package dev.ponytojas.couch.ui

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.toDrawable
import dev.ponytojas.couch.R
import dev.ponytojas.couch.gen.Tokens

/**
 * The TMDB key is typed in a small platform dialog (EditText, masked, no suggestions): the system
 * keyboard takes over, and the text never passes through Compose or a log. [onDone] gets the text
 * (empty removes the stored key).
 */
object KeyDialog {
    fun show(context: Context, onDone: (String) -> Unit) {
        val scale =
            Scale(
                context.resources.configuration.screenWidthDp / Tokens.Layout.maxWidth,
                context.resources.displayMetrics.density,
            )
        val dialog = Dialog(context, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
        val pad = scale.pxInt(Tokens.Space.s8)
        val box =
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(pad, pad, pad, pad)
                background =
                    GradientDrawable().apply {
                        setColor(Tokens.Palette.surface.toArgb())
                        cornerRadius = scale.px(Tokens.Radius.lg)
                    }
            }
        fun label(text: String, size: Float, color: Int) =
            TextView(context).apply {
                this.text = text
                setTextColor(color)
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, scale.px(size))
            }
        box.addView(
            label(
                context.getString(R.string.panel_tmdb),
                Tokens.Type.md,
                Tokens.Palette.text.toArgb(),
            )
        )
        val field =
            EditText(context).apply {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
                isSingleLine = true
                setTextColor(Tokens.Palette.text.toArgb())
                setHintTextColor(Tokens.Palette.textMuted.toArgb())
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, scale.px(Tokens.Type.md))
                hint = context.getString(R.string.panel_tmdb_field_hint)
                setOnEditorActionListener { v, _, _ ->
                    onDone(v.text.toString())
                    dialog.dismiss()
                    true
                }
            }
        box.addView(
            field,
            LinearLayout.LayoutParams(
                scale.pxInt(Tokens.Layout.tileCard.w * 3f),
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
        dialog.setContentView(box)
        dialog.window?.apply {
            setBackgroundDrawable(Color.TRANSPARENT.toDrawable())
            setGravity(Gravity.CENTER)
            setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        }
        dialog.show()
        field.requestFocus()
    }
}

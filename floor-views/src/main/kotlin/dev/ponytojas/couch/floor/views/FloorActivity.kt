package dev.ponytojas.couch.floor.views

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextClock

/** Measurement-only floor app: 12 focusable tiles in a HorizontalScrollView plus a text clock. */
class FloorActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

        val root =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.rgb(0x0B, 0x0B, 0x0F))
                setPadding(dp(48), dp(48), dp(48), dp(48))
            }
        root.addView(
            TextClock(this).apply {
                format24Hour = "HH:mm:ss"
                format12Hour = "HH:mm:ss"
                textSize = 32f
                setTextColor(Color.WHITE)
            },
            LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
                .apply { bottomMargin = dp(48) },
        )

        val row =
            LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                clipChildren = false
                clipToPadding = false
                setPadding(dp(24), dp(24), dp(24), dp(24))
            }
        repeat(12) { index ->
            val tile =
                View(this).apply {
                    background =
                        GradientDrawable().apply {
                            setColor(Color.HSVToColor(floatArrayOf(index * 30f, 0.55f, 0.75f)))
                            cornerRadius = dp(16).toFloat()
                        }
                    isFocusable = true
                    setOnFocusChangeListener { v, hasFocus ->
                        val s = if (hasFocus) 1.1f else 1f
                        v.animate()
                            .scaleX(s)
                            .scaleY(s)
                            .setDuration(150)
                            .setInterpolator(DecelerateInterpolator())
                            .start()
                    }
                }
            row.addView(
                tile,
                LinearLayout.LayoutParams(dp(320), dp(180)).apply { rightMargin = dp(24) },
            )
            if (index == 0) tile.requestFocus()
        }
        val scroller =
            HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                clipChildren = false
                clipToPadding = false
                addView(row)
            }
        root.addView(
            scroller,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
        setContentView(root)
    }
}

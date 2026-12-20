package com.edusync.core.designsystem

import android.content.Context
import android.view.Gravity
import android.view.LayoutInflater
import android.widget.TextView
import android.widget.Toast

/**
 * MeeTube-style dark frosted pill toast with 0.75dp lit rim.
 */
object GlassToast {
    fun show(context: Context, message: String, duration: Int = Toast.LENGTH_SHORT) {
        val tv = TextView(context).apply {
            text = message
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 13.5f
            setPadding(44, 24, 44, 24)
            setBackgroundResource(R.drawable.bg_toast_glass)
            elevation = 8f
        }
        Toast(context).apply {
            setGravity(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL, 0, 220)
            this.duration = duration
            @Suppress("DEPRECATION")
            view = tv
            show()
        }
    }
}

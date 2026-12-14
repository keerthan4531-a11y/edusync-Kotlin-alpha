package com.edusync.feature.student.common

import android.app.Dialog
import android.view.View
import android.view.WindowManager
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.edusync.core.designsystem.ThemeManager
import com.edusync.core.designsystem.UIengine.LowRamRenderGuard
import com.edusync.core.designsystem.UIengine.SectionStyleUnifier
import com.edusync.core.designsystem.glass.GlassRimHelper
import com.google.android.material.bottomsheet.BottomSheetBehavior

/**
 * Shared styling & IME insets helper for student Modal Bottom Sheets.
 * Eliminates duplicate boilerplate across JoinClassroom, ComposeMail, and MailDetail sheets.
 */
internal object StudentSheetHelper {

    @Suppress("DEPRECATION")
    fun applyWindowThemeAndIme(dialog: Dialog?, expand: Boolean = true) {
        dialog?.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        val sheet = dialog?.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
        sheet?.setBackgroundResource(android.R.color.transparent)
        if (expand && sheet != null) {
            val behavior = BottomSheetBehavior.from(sheet)
            behavior.skipCollapsed = true
            behavior.state = BottomSheetBehavior.STATE_EXPANDED
        }
    }

    fun styleSheetRoot(root: View, isBindingAlive: () -> Boolean) {
        val baseBottomPad = root.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val sysBottom = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
            val imeBottom = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            val extraBottom = maxOf(sysBottom, imeBottom)
            val targetPad = maxOf(baseBottomPad, extraBottom + baseBottomPad / 2)
            if (v.paddingBottom != targetPad) {
                v.updatePadding(bottom = targetPad)
            }
            insets
        }
        LowRamRenderGuard.optimizeScrollTree(root)
        root.post {
            if (!isBindingAlive()) return@post
            ThemeManager.applyAppearanceToTree(root)
            GlassRimHelper.applyToTree(root)
            SectionStyleUnifier.unifyScrollSurfaces(root)
        }
    }
}

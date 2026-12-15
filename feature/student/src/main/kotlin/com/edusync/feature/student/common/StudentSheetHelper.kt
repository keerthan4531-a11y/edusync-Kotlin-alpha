package com.edusync.feature.student.common

import android.app.Dialog
import android.view.View
import com.edusync.core.designsystem.UIengine.GlassBottomSheetStyler

/**
 * Student wrapper delegating to [GlassBottomSheetStyler] in `:core:designsystem`.
 */
internal object StudentSheetHelper {

    fun applyWindowThemeAndIme(dialog: Dialog?, expand: Boolean = true) =
        GlassBottomSheetStyler.applyWindowThemeAndIme(dialog, expand)

    fun styleSheetRoot(root: View, isBindingAlive: () -> Boolean) =
        GlassBottomSheetStyler.styleSheetRoot(root, isBindingAlive)
}

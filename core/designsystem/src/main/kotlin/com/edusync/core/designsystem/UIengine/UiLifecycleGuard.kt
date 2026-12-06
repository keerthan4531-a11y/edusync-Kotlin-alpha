package com.edusync.core.designsystem.UIengine

import android.animation.Animator
import android.view.View
import com.edusync.core.designsystem.R

/**
 * Prevents background animator leaks when users rapidly switch tabs or pop Fragments.
 *
 * Attaches a single reusable [View.OnAttachStateChangeListener] per View so any active
 * [Animator] stored on the view (such as [UiMotionKit.animateNumberCountUp]) is automatically
 * cancelled and released in [onViewDetachedFromWindow].
 */
object UiLifecycleGuard {

    fun bindAnimatorToView(view: View, animator: Animator) {
        if (view.getTag(R.id.tag_animator_detach_guard) == true) return
        view.setTag(R.id.tag_animator_detach_guard, true)

        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit

            override fun onViewDetachedFromWindow(v: View) {
                (v.getTag(R.id.tag_countup_animator) as? Animator)?.cancel()
                v.setTag(R.id.tag_countup_animator, null)
                v.animate().cancel()
            }
        })
    }
}

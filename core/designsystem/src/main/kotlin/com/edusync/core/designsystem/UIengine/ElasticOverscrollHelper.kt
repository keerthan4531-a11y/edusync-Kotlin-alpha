package com.edusync.core.designsystem.UIengine

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.EdgeEffect
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import androidx.core.widget.NestedScrollView
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.edusync.core.designsystem.R
import kotlin.math.abs
import kotlin.math.exp

/**
 * App-wide Google/GPay-style elastic rubber-band overscroll for pre-Android 12 (Android 10+)
 * and Android 12+ XML View scroll containers (`RecyclerView`, `ScrollView`, `NestedScrollView`,
 * and `HorizontalScrollView`).
 *
 * Uses strictly GPU-composited `translationY`/`translationX` with exponential resistance and
 * `SpringAnimation` snap-back while suppressing the legacy platform edge glow.
 */
object ElasticOverscrollHelper {

    private const val MAX_STRETCH_DP = 68f
    private const val SPRING_STIFFNESS = 260f
    private const val SPRING_DAMPING = 0.86f

    fun attach(view: View) {
        if (view.getTag(R.id.tag_elastic_overscroll_attached) == true) return
        when (view) {
            is RecyclerView -> attachRecyclerView(view)
            is HorizontalScrollView -> attachScrollContainer(view, horizontal = true)
            is ScrollView, is NestedScrollView -> attachScrollContainer(view, horizontal = false)
            else -> return
        }
        view.setTag(R.id.tag_elastic_overscroll_attached, true)
    }

    private fun attachRecyclerView(rv: RecyclerView) {
        val density = rv.resources.displayMetrics.density
        val maxStretchPx = MAX_STRETCH_DP * density
        val insidePtr = rv.parent is PullToRefreshLayout

        rv.overScrollMode = View.OVER_SCROLL_ALWAYS
        rv.edgeEffectFactory = object : RecyclerView.EdgeEffectFactory() {
            override fun createEdgeEffect(view: RecyclerView, direction: Int): EdgeEffect {
                val isHorizontal = direction == DIRECTION_LEFT || direction == DIRECTION_RIGHT
                val prop = if (isHorizontal) DynamicAnimation.TRANSLATION_X else DynamicAnimation.TRANSLATION_Y
                val sign = if (direction == DIRECTION_TOP || direction == DIRECTION_LEFT) 1f else -1f

                return object : EdgeEffect(view.context) {
                    private var spring: SpringAnimation? = null

                    private fun cancelSpring() {
                        spring?.cancel()
                    }

                    private fun startSnapBack(velocityPxPerSec: Float = 0f) {
                        val current = if (isHorizontal) view.translationX else view.translationY
                        if (abs(current) < 0.25f && abs(velocityPxPerSec) < 20f) return
                        cancelSpring()
                        spring = SpringAnimation(view, prop, 0f).apply {
                            spring = SpringForce(0f).apply {
                                stiffness = SPRING_STIFFNESS
                                dampingRatio = SPRING_DAMPING
                            }
                            if (velocityPxPerSec != 0f) {
                                setStartVelocity(velocityPxPerSec)
                            }
                            start()
                        }
                    }

                    private fun applyPull(deltaDistance: Float) {
                        if (insidePtr && direction == DIRECTION_TOP) return
                        val lm = view.layoutManager as? LinearLayoutManager
                        if (lm != null) {
                            val verticalLm = lm.orientation == LinearLayoutManager.VERTICAL
                            if (verticalLm && isHorizontal) return
                            if (!verticalLm && !isHorizontal) return
                        }
                        cancelSpring()
                        val axisSize = (if (isHorizontal) view.width else view.height).coerceAtLeast(1)
                        val deltaPx = deltaDistance * axisSize * 0.42f
                        val current = if (isHorizontal) view.translationX else view.translationY
                        val next = (current + sign * deltaPx).coerceIn(-maxStretchPx, maxStretchPx)
                        if (isHorizontal) {
                            view.translationX = next
                        } else {
                            view.translationY = next
                        }
                    }

                    override fun onPull(deltaDistance: Float) {
                        applyPull(deltaDistance)
                    }

                    override fun onPull(deltaDistance: Float, displacement: Float) {
                        applyPull(deltaDistance)
                    }

                    override fun onRelease() {
                        startSnapBack()
                    }

                    override fun onAbsorb(velocity: Int) {
                        if (insidePtr && direction == DIRECTION_TOP) return
                        val kick = (sign * abs(velocity).coerceAtMost(2600) * 0.30f)
                        startSnapBack(velocityPxPerSec = kick)
                    }

                    override fun draw(canvas: Canvas): Boolean = false

                    override fun isFinished(): Boolean = true
                }
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachScrollContainer(container: ViewGroup, horizontal: Boolean) {
        val density = container.resources.displayMetrics.density
        val maxStretchPx = MAX_STRETCH_DP * density
        val touchSlop = ViewConfiguration.get(container.context).scaledTouchSlop
        val insidePtr = !horizontal && container.parent is PullToRefreshLayout
        val prop = if (horizontal) DynamicAnimation.TRANSLATION_X else DynamicAnimation.TRANSLATION_Y

        container.overScrollMode = View.OVER_SCROLL_NEVER

        var downAxis = 0f
        var pullStartAxis = 0f
        var pulling = false
        var activeSpring: SpringAnimation? = null

        fun targetView(): View = container.getChildAt(0) ?: container

        fun rubberBand(rawDelta: Float): Float {
            val mag = abs(rawDelta)
            val damped = maxStretchPx * (1f - exp((-mag / (maxStretchPx * 2.15f)).toDouble())).toFloat()
            return if (rawDelta >= 0f) damped else -damped
        }

        fun snapBack(target: View) {
            val current = if (horizontal) target.translationX else target.translationY
            if (abs(current) < 0.25f) return
            activeSpring?.cancel()
            activeSpring = SpringAnimation(target, prop, 0f).apply {
                spring = SpringForce(0f).apply {
                    stiffness = SPRING_STIFFNESS
                    dampingRatio = SPRING_DAMPING
                }
                start()
            }
        }

        container.setOnTouchListener { _, ev ->
            val target = targetView()
            val axisPos = if (horizontal) ev.rawX else ev.rawY
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    activeSpring?.cancel()
                    downAxis = axisPos
                    pullStartAxis = axisPos
                    pulling = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val delta = axisPos - downAxis
                    val atStart = if (horizontal) {
                        !container.canScrollHorizontally(-1)
                    } else {
                        !container.canScrollVertically(-1)
                    }
                    val atEnd = if (horizontal) {
                        !container.canScrollHorizontally(1)
                    } else {
                        !container.canScrollVertically(1)
                    }

                    val allowStartPull = atStart && delta > touchSlop && !insidePtr
                    val allowEndPull = atEnd && delta < -touchSlop

                    if (!pulling && (allowStartPull || allowEndPull)) {
                        pulling = true
                        pullStartAxis = axisPos
                    }

                    if (pulling) {
                        val rawPull = axisPos - pullStartAxis
                        val invalidDirection = (atStart && rawPull < 0f && !atEnd) ||
                            (atEnd && rawPull > 0f && !atStart) ||
                            (insidePtr && rawPull > 0f)
                        if (invalidDirection) {
                            pulling = false
                            if (horizontal) target.translationX = 0f else target.translationY = 0f
                        } else {
                            val offset = rubberBand(rawPull)
                            if (horizontal) {
                                target.translationX = offset
                            } else {
                                target.translationY = offset
                            }
                        }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (pulling) {
                        pulling = false
                        snapBack(target)
                    }
                }
            }
            false
        }
    }
}

package com.edusync.core.designsystem.UIengine.neumorphism2

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.edusync.core.designsystem.R
import com.edusync.core.designsystem.UIengine.PageMotionBlueprint
import com.edusync.core.designsystem.glass.Haptics

/**
 * Interactive Pure Kotlin + XML **Dark Neumorphism 2.0 Live Studio Showcase Card**.
 *
 * Renders ALL signature elements from the 3 reference screenshots with silky pre-baked
 * Gaussian dual shadows and carved soft inner shadows:
 * 1. Sculpted matte `#22252A` extruded stage with wide soft 3D shadows + 1dp border.
 * 2. Deep soft-blurred Inset Search bar + Extruded `+` Square button + Neon Record Orb.
 * 3. Interactive `Violet / Cyan` Segmented Toggle (`Closed / Open` style) + Cyan CTA Pill.
 * 4. Soft-carved Vertical-Slot Equalizer + Dual 3D Toggle Switches Panel.
 * 5. Dual large Sculpted Circular Radial Gauges (`14 Km` & `78%`) with raised inner hubs.
 */
class Neumorph2ShowcaseCardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private fun dp(value: Float): Int = (value * density).toInt()

    private val segmentedToggle: Neumorph2SegmentedToggleView
    private val equalizerView: Neumorph2EqualizerView
    private val gaugePrimary: Neumorph2RadialGaugeView
    private val gaugeSecondary: Neumorph2RadialGaugeView
    private val toggleTop: Neumorph2ToggleView
    private val toggleBottom: Neumorph2ToggleView

    private var eqPresetIndex = 0
    private val eqPresets = arrayOf(
        floatArrayOf(0.42f, 0.72f, 0.56f, 0.38f, 0.94f, 0.80f, 0.45f),
        floatArrayOf(0.68f, 0.48f, 0.88f, 0.74f, 0.52f, 0.92f, 0.64f),
        floatArrayOf(0.36f, 0.84f, 0.62f, 0.90f, 0.68f, 0.46f, 0.78f)
    )

    init {
        orientation = VERTICAL
        clipChildren = false
        clipToPadding = false
        setPadding(dp(18f), dp(18f), dp(18f), dp(18f))
        background = Neumorph2SurfaceDrawable(
            Neumorph2SurfaceDrawable.Style.HERO,
            Neumorph2Tokens.RADIUS_HERO_DP * density,
            density
        )
        protectFromRetheme(this)

        // Header eyebrow + carved live pill
        val headerRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
        }
        headerRow.addView(TextView(context).apply {
            text = "DARK NEUMORPHISM 2.0  •  LIVE KIT"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            letterSpacing = 0.09f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(Neumorph2Tokens.CYAN_BRIGHT)
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        })
        val pillLive = TextView(context).apply {
            text = "Tap controls"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(Neumorph2Tokens.TEXT_SECONDARY)
            gravity = Gravity.CENTER
            background = Neumorph2SurfaceDrawable(
                Neumorph2SurfaceDrawable.Style.RECESSED,
                999f * density,
                density
            )
            setPadding(dp(11f), dp(5f), dp(11f), dp(5f))
            protectFromRetheme(this)
        }
        headerRow.addView(pillLive)
        addView(headerRow)

        // Row 1: Soft-Blurred Carved Inset Search Bar + Extruded '+' Button + Neon Record Orb
        val topControlsRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(14f)
            }
        }

        val searchWell = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Neumorph2SurfaceDrawable(
                Neumorph2SurfaceDrawable.Style.RECESSED,
                16f * density,
                density
            )
            setPadding(dp(15f), dp(10f), dp(14f), dp(10f))
            protectFromRetheme(this)
            layoutParams = LayoutParams(0, dp(44f), 1f).apply {
                marginEnd = dp(12f)
            }
        }
        searchWell.addView(TextView(context).apply {
            text = "Search"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(Neumorph2Tokens.TEXT_SECONDARY)
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        })
        searchWell.addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_search_vec)
            setColorFilter(Neumorph2Tokens.TEXT_PRIMARY)
            layoutParams = LayoutParams(dp(16f), dp(16f))
        })

        val plusBtn = createRaisedSquareButton("+") {
            Haptics.nav(it, dragging = false)
            eqPresetIndex = (eqPresetIndex + 1) % eqPresets.size
            equalizerView.setBars(eqPresets[eqPresetIndex], animate = true)
        }

        val neonActionOrb = FrameLayout(context).apply {
            isClickable = true
            isFocusable = true
            background = Neumorph2SurfaceDrawable(
                Neumorph2SurfaceDrawable.Style.NEON_ORB,
                999f * density,
                density
            )
            protectFromRetheme(this)
            layoutParams = LayoutParams(dp(44f), dp(44f)).apply {
                marginStart = dp(12f)
            }
            val innerDot = View(context).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.WHITE)
                }
                layoutParams = FrameLayout.LayoutParams(dp(15f), dp(15f), Gravity.CENTER)
            }
            addView(innerDot)
            setOnClickListener {
                Haptics.confirm(it)
                gaugePrimary.setProgress(if (toggleBottom.isChecked()) 0.84f else 0.56f, animate = true)
                gaugeSecondary.setProgress(if (toggleTop.isChecked()) 0.92f else 0.78f, animate = true)
            }
        }
        PageMotionBlueprint.attachTactileScalePress(plusBtn)
        PageMotionBlueprint.attachTactileScalePress(neonActionOrb)

        topControlsRow.addView(searchWell)
        topControlsRow.addView(plusBtn)
        topControlsRow.addView(neonActionOrb)
        addView(topControlsRow)

        // Row 2: Signature 'Closed / Open' Segmented Toggle + Glowing Electric Cyan Action Pill
        val segmentedRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(16f)
            }
        }

        segmentedToggle = Neumorph2SegmentedToggleView(context).apply {
            setLabels("Violet", "Cyan")
            setSelectedIndex(0, animate = false)
            layoutParams = LayoutParams(0, dp(42f), 1.15f).apply {
                marginEnd = dp(12f)
            }
        }

        val cyanCtaPill = TextView(context).apply {
            text = "Switch Accent"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(Color.parseColor("#0A151A"))
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            background = Neumorph2SurfaceDrawable(
                Neumorph2SurfaceDrawable.Style.CYAN_PILL,
                999f * density,
                density
            )
            setPadding(dp(12f), 0, dp(12f), 0)
            protectFromRetheme(this)
            layoutParams = LayoutParams(0, dp(46f), 0.85f)
            setOnClickListener {
                Haptics.confirm(it)
                val next = 1 - segmentedToggle.getSelectedIndex()
                segmentedToggle.setSelectedIndex(next, animate = true, notify = true)
            }
        }
        PageMotionBlueprint.attachTactileScalePress(cyanCtaPill)

        segmentedRow.addView(segmentedToggle)
        segmentedRow.addView(cyanCtaPill)
        addView(segmentedRow)

        // Row 3: Deep Soft-Carved Vertical-Slot Equalizer (left) + Dual 3D Toggle Switches (right)
        val midRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(14f)
            }
        }

        equalizerView = Neumorph2EqualizerView(context).apply {
            layoutParams = LayoutParams(0, dp(100f), 1.45f).apply {
                marginEnd = dp(12f)
            }
            setOnClickListener {
                Haptics.nav(it, dragging = false)
                eqPresetIndex = (eqPresetIndex + 1) % eqPresets.size
                setBars(eqPresets[eqPresetIndex], animate = true)
            }
        }

        val toggleWell = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            background = Neumorph2SurfaceDrawable(
                Neumorph2SurfaceDrawable.Style.RECESSED,
                18f * density,
                density
            )
            setPadding(dp(10f), dp(10f), dp(10f), dp(10f))
            protectFromRetheme(this)
            layoutParams = LayoutParams(0, dp(100f), 0.95f)
        }
        toggleTop = Neumorph2ToggleView(context).apply {
            setChecked(false, animate = false)
            layoutParams = LayoutParams(dp(64f), dp(34f))
        }
        toggleBottom = Neumorph2ToggleView(context).apply {
            setChecked(true, animate = false)
            layoutParams = LayoutParams(dp(64f), dp(34f)).apply {
                topMargin = dp(10f)
            }
        }
        toggleTop.setOnCheckedChangeListener { _, isChecked ->
            gaugeSecondary.setMetric(
                value = if (isChecked) "92%" else "78%",
                unit = if (isChecked) "Peak" else "Mastery",
                progress = if (isChecked) 0.92f else 0.78f,
                animate = true
            )
        }
        toggleBottom.setOnCheckedChangeListener { _, isChecked ->
            gaugePrimary.setMetric(
                value = if (isChecked) "14" else "08",
                unit = "Streak",
                progress = if (isChecked) 0.74f else 0.44f,
                animate = true
            )
        }
        toggleWell.addView(toggleTop)
        toggleWell.addView(toggleBottom)

        midRow.addView(equalizerView)
        midRow.addView(toggleWell)
        addView(midRow)

        // Row 4: Dual Signature Sculpted Neon Circular Radial Gauges
        val gaugesRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            clipChildren = false
            clipToPadding = false
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(14f)
            }
        }
        gaugePrimary = Neumorph2RadialGaugeView(context).apply {
            setMetric("14", "Streak", 0.74f, animate = false)
            layoutParams = LayoutParams(0, dp(126f), 1f).apply {
                marginEnd = dp(4f)
            }
        }
        gaugeSecondary = Neumorph2RadialGaugeView(context).apply {
            setMetric("78%", "Mastery", 0.78f, animate = false)
            layoutParams = LayoutParams(0, dp(126f), 1f).apply {
                marginStart = dp(4f)
            }
        }
        gaugesRow.addView(gaugePrimary)
        gaugesRow.addView(gaugeSecondary)
        addView(gaugesRow)

        segmentedToggle.setOnSegmentChangedListener { _, idx ->
            val cyanMode = idx == 1
            equalizerView.setCyanAccent(cyanMode)
            gaugePrimary.setCyanAccent(cyanMode)
            gaugeSecondary.setCyanAccent(cyanMode)
            toggleTop.setCyanAccent(cyanMode)
            toggleBottom.setCyanAccent(cyanMode)
        }
    }

    private fun createRaisedSquareButton(symbol: String, onClick: (View) -> Unit): TextView {
        return TextView(context).apply {
            text = symbol
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(Neumorph2Tokens.TEXT_PRIMARY)
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            background = Neumorph2SurfaceDrawable(
                Neumorph2SurfaceDrawable.Style.PILL,
                14f * density,
                density
            )
            setPadding(0, 0, 0, 0)
            protectFromRetheme(this)
            layoutParams = LayoutParams(dp(44f), dp(44f))
            setOnClickListener(onClick)
        }
    }

    private fun protectFromRetheme(v: View) {
        v.setTag(R.id.tag_neu2_dark_applied, "locked")
        v.setTag(R.id.tag_neu_dark_applied, true)
        v.setTag(R.id.tag_neu_light_applied, true)
    }
}

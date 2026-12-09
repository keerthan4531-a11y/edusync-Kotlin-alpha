package com.edusync.core.designsystem.glass

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import android.provider.Settings
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.math.PI
import kotlin.math.abs

/**
 * iOS 26 Dynamic Specular Highlight Controller.
 *
 * Uses a battery-friendly throttled Gravity / Accelerometer listener with low-pass
 * exponential smoothing to sweep the specular light angle across Liquid Glass edges
 * when the user tilts the phone. Automatically pauses during active scrolling and
 * disables itself when Reduce Motion (animator_duration_scale == 0) is active.
 */
object SpecularTiltController : SensorEventListener {

    fun interface Listener {
        fun onSpecularAngleChanged(angleRad: Float)
    }

    private const val BASE_ANGLE_DEG = 45f
    private const val MAX_SWEEP_DEG = 26f
    private const val SMOOTH_ALPHA = 0.16f
    private const val MIN_DELTA_RAD = 0.024f
    private const val MIN_INTERVAL_MS = 50L
    private const val SCROLL_PAUSE_MS = 400L

    private val listeners = CopyOnWriteArraySet<Listener>()
    private var sensorManager: SensorManager? = null
    private var registered = false
    private var currentAngleRad = Math.toRadians(BASE_ANGLE_DEG.toDouble()).toFloat()
    private var lastBroadcastRad = currentAngleRad
    private var lastEventMs = 0L
    @Volatile
    private var scrollPauseUntilMs = 0L

    fun register(context: Context, listener: Listener) {
        listeners.add(listener)
        listener.onSpecularAngleChanged(currentAngleRad)
        startIfNeeded(context.applicationContext)
    }

    fun unregister(listener: Listener) {
        listeners.remove(listener)
        if (listeners.isEmpty()) {
            stop()
        }
    }

    /** Temporarily suspends tilt-driven invalidations while the user is actively scrolling. */
    fun notifyScrollActive() {
        if (!registered) return
        scrollPauseUntilMs = SystemClock.uptimeMillis() + SCROLL_PAUSE_MS
    }

    private fun startIfNeeded(appContext: Context) {
        if (registered || isReduceMotionEnabled(appContext)) return
        val sm = appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return
        val sensor = sm.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            ?: return
        sensorManager = sm
        registered = sm.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI)
    }

    private fun stop() {
        if (!registered) return
        sensorManager?.unregisterListener(this)
        registered = false
    }

    private fun isReduceMotionEnabled(context: Context): Boolean {
        return runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.values.size < 2 || listeners.isEmpty()) return
        val now = SystemClock.uptimeMillis()
        if (now < scrollPauseUntilMs || now - lastEventMs < MIN_INTERVAL_MS) return
        lastEventMs = now

        // Normalize device tilt on X and Y into [-1, 1]
        val nx = (event.values[0] / 9.81f).coerceIn(-1f, 1f)
        val ny = ((event.values[1] - 4.5f) / 9.81f).coerceIn(-1f, 1f)
        val targetDeg = BASE_ANGLE_DEG + (nx * MAX_SWEEP_DEG) - (ny * (MAX_SWEEP_DEG * 0.45f))
        val targetRad = (targetDeg * PI / 180.0).toFloat()

        currentAngleRad += (targetRad - currentAngleRad) * SMOOTH_ALPHA
        if (abs(currentAngleRad - lastBroadcastRad) >= MIN_DELTA_RAD) {
            lastBroadcastRad = currentAngleRad
            for (l in listeners) {
                l.onSpecularAngleChanged(currentAngleRad)
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

package io.github.joaovz.phonedsc

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager

/**
 * Feeds the phone's orientation to [Pointing] and keeps its calibration across restarts.
 *
 * Reads Android's game rotation vector, which fuses gyroscope and accelerometer
 * but ignores the magnetometer. Altitude is referenced to gravity and does not
 * drift. Azimuth has an arbitrary zero and drifts slowly; SkySafari's star
 * alignment absorbs both.
 *
 * @param context used to reach the sensor service and the stored calibration.
 */
class OrientationTracker(context: Context) : Pointing(storedTube(context)), SensorEventListener {
    private val sensors = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val prefs = calibrationPrefs(context)

    /**
     * Starts receiving sensor readings.
     * @return false if the phone has no gyroscope-based rotation sensor.
     */
    fun start(): Boolean {
        val sensor = sensors.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) ?: return false
        return sensors.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
    }

    /** Stops receiving sensor readings. */
    fun stop() = sensors.unregisterListener(this)

    /** Stores the new calibration, so it survives restarts. */
    override fun onCalibrated() {
        prefs.edit().putFloat("x", tube[0]).putFloat("y", tube[1]).putFloat("z", tube[2]).apply()
    }

    /**
     * Passes a new orientation reading to [Pointing.update].
     * @param event rotation vector reading: quaternion (x, y, z, w) from phone to world axes.
     */
    override fun onSensorChanged(event: SensorEvent) = update(event.values)

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    companion object {
        /** Where the calibration is stored. */
        private fun calibrationPrefs(context: Context) = context.getSharedPreferences("calibration", Context.MODE_PRIVATE)

        /** Tube direction from the stored calibration, or null if there is none. */
        private fun storedTube(context: Context) = calibrationPrefs(context).run {
            if (contains("y")) floatArrayOf(getFloat("x", 0f), getFloat("y", 1f), getFloat("z", 0f)) else null
        }
    }
}

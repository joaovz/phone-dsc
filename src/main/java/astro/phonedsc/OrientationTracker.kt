package astro.phonedsc

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * Tracks where the telescope tube points, as altitude and azimuth.
 *
 * Reads Android's game rotation vector, which fuses gyroscope and accelerometer
 * but ignores the magnetometer. Altitude is referenced to gravity and does not
 * drift. Azimuth has an arbitrary zero and drifts slowly; SkySafari's star
 * alignment absorbs both.
 *
 * The phone sits on the tube with its top edge toward the sky end. Small tilts
 * of the phone affect the result in three ways:
 * - rolled around the tube axis: no effect;
 * - top edge raised or lowered relative to the tube: a constant altitude
 *   offset, absorbed by star alignment like an encoder's arbitrary zero
 *   (on a tilted equatorial platform a small error remains, mostly near the zenith);
 * - top edge turned sideways (not parallel to the tube in the plane of the
 *   screen): a pointing error that changes with altitude. The calibration
 *   swing measures this tilt and removes it.
 *
 * @param context used to reach the sensor service and the stored calibration.
 */
class OrientationTracker(context: Context) : SensorEventListener {
    private val sensors = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val prefs = context.getSharedPreferences("calibration", Context.MODE_PRIVATE)
    private val rotation = FloatArray(9) // phone-to-world rotation matrix, row-major
    private val previous = FloatArray(4) // previous orientation quaternion (x, y, z, w)
    private val world = FloatArray(3) // result of toWorld(), reused to avoid allocating 50 times a second
    private val step = FloatArray(3) // rotation since the previous reading, reused likewise
    private var swing: FloatArray? = null // rotation summed during calibration, in phone axes; null otherwise
    private var calibrated = prefs.contains("y")

    /** Tube direction in phone axes: the top edge (+Y) until calibrated. */
    private var tube = floatArrayOf(prefs.getFloat("x", 0f), prefs.getFloat("y", 1f), prefs.getFloat("z", 0f))

    /** Tube altitude above the horizon in degrees; NaN until the first reading. */
    @Volatile var altitude = Double.NaN
        private set

    /** Tube azimuth in degrees [0, 360), growing clockwise seen from above; NaN until the first reading. */
    @Volatile var azimuth = Double.NaN
        private set

    /** Sideways angle in degrees between the phone's top edge and the tube, or null if not calibrated. */
    val mountingError: Double?
        get() = if (calibrated) Math.toDegrees(acos(tube[1].toDouble().coerceAtMost(1.0))) else null

    /** Degrees the tube has swung since the calibration started, or null when not calibrating. */
    val swingDegrees: Double?
        get() = swing?.let { Math.toDegrees(2.0 * length(it)) }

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

    /** Starts the calibration: from now on, every rotation of the phone is summed to find the altitude axis. */
    fun startCalibration() {
        swing = FloatArray(3)
    }

    /** Abandons the calibration swing; the previous calibration is kept. */
    fun cancelCalibration() {
        swing = null
    }

    /**
     * Ends the calibration swing and, if it is usable, stores the corrected tube direction.
     *
     * Moving the tube only in altitude turns the phone around the altitude axis,
     * so the summed rotation gives that axis in phone coordinates. The tube is
     * perpendicular to it: removing the top edge's component along the axis
     * cancels the sideways tilt.
     *
     * @return null on success, otherwise why the swing was rejected (the previous calibration is kept).
     */
    fun finishCalibration(): String? {
        val axis = swing ?: return null
        swing = null
        if (Math.toDegrees(2.0 * length(axis)) < MIN_SWING) {
            return "Swing too small: swing the telescope at least ${MIN_SWING.toInt()}° in total, up and back."
        }
        normalize(axis)
        // The altitude axis is about horizontal: a steep axis means the tube also turned in azimuth.
        if (abs(toWorld(axis)[2]) > MAX_AXIS_TILT) {
            return "The telescope also turned in azimuth. Try again, keeping azimuth still."
        }
        val y = axis[1]
        tube = normalize(floatArrayOf(-y * axis[0], 1 - y * y, -y * axis[2])) // top edge minus its part along the axis
        prefs.edit().putFloat("x", tube[0]).putFloat("y", tube[1]).putFloat("z", tube[2]).apply()
        calibrated = true
        return null
    }

    /**
     * Converts a new orientation reading into the tube's altitude and azimuth.
     * @param event rotation vector reading: quaternion (x, y, z, w) from phone to world axes.
     */
    override fun onSensorChanged(event: SensorEvent) {
        val q = event.values
        swing?.let { addRotationStep(it, q) }
        q.copyInto(previous, endIndex = 4)
        // World axes: x and y horizontal with an arbitrary heading, z up.
        SensorManager.getRotationMatrixFromVector(rotation, q)
        val (x, y, up) = toWorld(tube)
        altitude = Math.toDegrees(asin(up.coerceIn(-1f, 1f).toDouble()))
        azimuth = (Math.toDegrees(atan2(x, y).toDouble()) + 360) % 360
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    /**
     * Adds the rotation since the previous reading to the calibration sum.
     * @param sum running sum, in phone axes.
     * @param q   current orientation quaternion (x, y, z, w).
     */
    private fun addRotationStep(sum: FloatArray, q: FloatArray) {
        val p = previous
        // Vector part of conj(p)·q: the step's rotation in phone axes, as half its angle along its axis.
        step[0] = p[3] * q[0] - p[0] * q[3] - p[1] * q[2] + p[2] * q[1]
        step[1] = p[3] * q[1] + p[0] * q[2] - p[1] * q[3] - p[2] * q[0]
        step[2] = p[3] * q[2] - p[0] * q[1] + p[1] * q[0] - p[2] * q[3]
        // Swinging back reverses the step: flip it so every step adds along the same axis.
        val sign = if (dot(step, sum) < 0) -1f else 1f
        for (i in 0..2) sum[i] += sign * step[i]
    }

    /** Rotates a vector from phone axes to world axes, using the latest reading; the result is overwritten by the next call. */
    private fun toWorld(v: FloatArray): FloatArray {
        for (i in 0..2) world[i] = rotation[3 * i] * v[0] + rotation[3 * i + 1] * v[1] + rotation[3 * i + 2] * v[2]
        return world
    }

    /** Dot product of two 3D vectors. */
    private fun dot(a: FloatArray, b: FloatArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]

    /** Length of a 3D vector. */
    private fun length(v: FloatArray) = sqrt(dot(v, v))

    /** Scales a 3D vector to unit length, in place; returns it for convenience. */
    private fun normalize(v: FloatArray): FloatArray {
        val n = length(v)
        for (i in 0..2) v[i] /= n
        return v
    }

    companion object {
        /** Minimum calibration swing, in degrees (up and back both count): 45° up and back. */
        const val MIN_SWING = 90.0

        /** sin(10°): how far from horizontal the measured altitude axis may be (base or platform tilt). */
        private const val MAX_AXIS_TILT = 0.17f
    }
}

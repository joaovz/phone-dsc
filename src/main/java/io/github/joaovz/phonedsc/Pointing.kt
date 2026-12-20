package io.github.joaovz.phonedsc

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * Computes where the telescope tube points, as altitude and azimuth, from the phone's orientation.
 *
 * Plain Kotlin with no Android types, so the unit tests can run it on a computer;
 * OrientationTracker feeds it the sensor readings and stores its calibration.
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
 * @param calibratedTube tube direction in phone axes from an earlier calibration, or null if there is none.
 */
open class Pointing(calibratedTube: FloatArray?) {
    private val latest = FloatArray(4) // latest orientation quaternion (x, y, z, w); zero until the first reading
    private val world = FloatArray(3) // result of toWorld(), reused to avoid allocating 50 times a second
    private val step = FloatArray(3) // rotation since the previous reading, reused likewise
    private var swing: FloatArray? = null // rotation summed during calibration, in phone axes; null otherwise
    private var calibrated = calibratedTube != null

    /** Tube direction in phone axes: the top edge (+Y) until calibrated. */
    protected var tube = calibratedTube ?: floatArrayOf(0f, 1f, 0f)
        private set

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

    /** Starts the calibration: from now on, every rotation of the phone is summed to find the altitude axis. */
    fun startCalibration() {
        swing = FloatArray(3)
    }

    /** Abandons the calibration swing; the previous calibration is kept. */
    fun cancelCalibration() {
        swing = null
    }

    /**
     * Ends the calibration swing and, if it is usable, keeps the corrected tube direction.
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
        calibrated = true
        onCalibrated()
        return null
    }

    /** Called after a successful calibration, with [tube] updated; OrientationTracker stores it. */
    protected open fun onCalibrated() = Unit

    /**
     * Converts a new orientation reading into the tube's altitude and azimuth.
     * @param q rotation vector reading: quaternion (x, y, z, w) from phone to world axes.
     */
    fun update(q: FloatArray) {
        swing?.let { addRotationStep(it, q) }
        q.copyInto(latest, endIndex = 4)
        // World axes: x and y horizontal with an arbitrary heading, z up.
        val (x, y, up) = toWorld(tube)
        altitude = Math.toDegrees(asin(up.coerceIn(-1f, 1f).toDouble()))
        azimuth = (Math.toDegrees(atan2(x, y).toDouble()) + 360) % 360
    }

    /**
     * Adds the rotation since the previous reading to the calibration sum.
     * @param sum running sum, in phone axes.
     * @param q   current orientation quaternion (x, y, z, w).
     */
    private fun addRotationStep(sum: FloatArray, q: FloatArray) {
        val p = latest // still the previous reading
        // Vector part of conj(p)·q: the step's rotation in phone axes, as half its angle along its axis.
        step[0] = p[3] * q[0] - p[0] * q[3] - p[1] * q[2] + p[2] * q[1]
        step[1] = p[3] * q[1] + p[0] * q[2] - p[1] * q[3] - p[2] * q[0]
        step[2] = p[3] * q[2] - p[0] * q[1] + p[1] * q[0] - p[2] * q[3]
        // Swinging back reverses the step: flip it so every step adds along the same axis.
        val sign = if (dot(step, sum) < 0) -1f else 1f
        for (i in 0..2) sum[i] += sign * step[i]
    }

    /** Rotates a vector from phone axes to world axes by the latest reading; the result is overwritten by the next call. */
    private fun toWorld(v: FloatArray): FloatArray {
        val (x, y, z, w) = latest
        // q·v·q*, as v + w·t + (x, y, z) × t with t = 2 (x, y, z) × v
        val tx = 2 * (y * v[2] - z * v[1])
        val ty = 2 * (z * v[0] - x * v[2])
        val tz = 2 * (x * v[1] - y * v[0])
        world[0] = v[0] + w * tx + y * tz - z * ty
        world[1] = v[1] + w * ty + z * tx - x * tz
        world[2] = v[2] + w * tz + x * ty - y * tx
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

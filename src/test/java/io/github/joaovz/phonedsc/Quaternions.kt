package io.github.joaovz.phonedsc

import kotlin.math.cos
import kotlin.math.sin

/**
 * Orientation quaternion (x, y, z, w) the rotation sensor would report for a phone on the telescope tube.
 *
 * With every angle zero the phone lies flat with its screen up and its top edge pointing at azimuth 0.
 *
 * @param alt      tube altitude in degrees.
 * @param az       tube azimuth in degrees, clockwise seen from above.
 * @param sideways angle in degrees between the phone's top edge and the tube, in the plane of the screen.
 * @param roll     rotation of the phone around the tube, in degrees.
 * @return the quaternion as floats, like the sensor's values.
 */
fun phone(alt: Double, az: Double, sideways: Double = 0.0, roll: Double = 0.0): FloatArray {
    val q = rotation(2, -az) * rotation(0, alt) * rotation(1, roll) * rotation(2, sideways)
    return FloatArray(4) { q[it].toFloat() }
}

/**
 * Quaternion of a rotation around one coordinate axis.
 * @param axis    0, 1 or 2 for x, y or z.
 * @param degrees rotation angle, counterclockwise looking from the axis' positive end.
 */
private fun rotation(axis: Int, degrees: Double): DoubleArray {
    val half = Math.toRadians(degrees) / 2
    return DoubleArray(4).also { it[axis] = sin(half); it[3] = cos(half) }
}

/** Quaternion product: the rotation [b] followed by this one. */
private operator fun DoubleArray.times(b: DoubleArray): DoubleArray {
    val (x, y, z, w) = this
    return doubleArrayOf(
        w * b[0] + x * b[3] + y * b[2] - z * b[1],
        w * b[1] - x * b[2] + y * b[3] + z * b[0],
        w * b[2] + x * b[1] - y * b[0] + z * b[3],
        w * b[3] - x * b[0] - y * b[1] - z * b[2],
    )
}

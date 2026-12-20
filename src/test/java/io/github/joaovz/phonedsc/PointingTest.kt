package io.github.joaovz.phonedsc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max

class PointingTest {
    /**
     * A telescope with a phone on its tube, feeding [pointing] readings like the sensor does.
     * @param sideways angle in degrees between the phone's top edge and the tube.
     */
    private class Telescope(private val sideways: Double, val pointing: Pointing = Pointing(null)) {
        private var alt = 0.0
        private var az = 0.0
        private var sign = 1f

        init {
            moveTo(0.0) // first reading, as from a sensor that is already running
        }

        /** Moves the tube in steps of at most 0.5°, like a 25°/s push read 50 times a second. */
        fun moveTo(alt: Double, az: Double = this.az) {
            val steps = max(1.0, ceil(max(abs(alt - this.alt), abs(az - this.az)) / 0.5)).toInt()
            val (alt0, az0) = this.alt to this.az
            for (i in 1..steps) {
                this.alt = alt0 + (alt - alt0) * i / steps
                this.az = az0 + (az - az0) * i / steps
                // q and -q are the same rotation and the sensor may report either: alternate them.
                sign = -sign
                pointing.update(phone(this.alt, this.az, sideways).map { sign * it }.toFloatArray())
            }
        }

        /**
         * Runs a calibration: from horizontal up to [top] and back down.
         * @param turn azimuth turned on the way up, which should spoil the calibration.
         * @return [Pointing.finishCalibration]'s result.
         */
        fun calibrate(top: Double, turn: Double = 0.0): String? {
            moveTo(0.0)
            pointing.startCalibration()
            moveTo(top, az + turn)
            moveTo(0.0)
            return pointing.finishCalibration()
        }

        /** Points the tube at [alt], [az] and checks that [pointing] reads the same, within 0.01°. */
        fun check(alt: Double, az: Double) {
            moveTo(alt, az)
            assertEquals(alt, pointing.altitude, 0.01)
            assertEquals(az, pointing.azimuth, 0.01)
        }
    }

    @Test
    fun readsTheTopEdgeBeforeCalibration() {
        val pointing = Pointing(null)
        assertTrue(pointing.altitude.isNaN() && pointing.azimuth.isNaN())
        pointing.update(phone(30.0, 90.0))
        assertEquals(30.0, pointing.altitude, 0.01)
        assertEquals(90.0, pointing.azimuth, 0.01)
        assertNull(pointing.mountingError)
    }

    @Test
    fun rollingThePhoneAroundTheTubeChangesNothing() {
        val pointing = Pointing(null)
        pointing.update(phone(50.0, 200.0, roll = 25.0))
        assertEquals(50.0, pointing.altitude, 0.01)
        assertEquals(200.0, pointing.azimuth, 0.01)
    }

    @Test
    fun swingCountsUpAndBack() {
        val telescope = Telescope(0.0)
        assertNull(telescope.pointing.swingDegrees)
        telescope.pointing.startCalibration()
        telescope.moveTo(45.0)
        telescope.moveTo(0.0)
        assertEquals(90.0, telescope.pointing.swingDegrees!!, 0.01)
        telescope.pointing.cancelCalibration()
        assertNull(telescope.pointing.swingDegrees)
    }

    @Test
    fun calibrationRemovesASidewaysTilt() {
        val telescope = Telescope(3.0)
        telescope.moveTo(60.0, 100.0)
        assertNotEquals(100.0, telescope.pointing.azimuth, 1.0) // off by about 6° before calibration
        assertNull(telescope.calibrate(45.2))
        assertEquals(3.0, telescope.pointing.mountingError!!, 0.01)
        for (alt in listOf(-5.0, 0.0, 30.0, 60.0, 80.0)) telescope.check(alt, 123.0)
    }

    @Test
    fun calibrationIsStoredAndRestored() {
        var stored: FloatArray? = null
        val pointing = object : Pointing(null) {
            override fun onCalibrated() { stored = tube.copyOf() }
        }
        val telescope = Telescope(3.0, pointing)
        telescope.calibrate(40.0) // too small
        assertNull(stored)
        telescope.calibrate(50.0)
        val restored = Telescope(3.0, Pointing(stored))
        assertEquals(3.0, restored.pointing.mountingError!!, 0.01)
        restored.check(60.0, 300.0)
    }

    @Test
    fun tooSmallASwingIsRejected() {
        val telescope = Telescope(3.0)
        assertTrue(telescope.calibrate(40.0)!!.startsWith("Swing too small"))
        assertNull(telescope.pointing.mountingError)
    }

    @Test
    fun turningInAzimuthIsRejectedAndKeepsTheCalibration() {
        val telescope = Telescope(3.0)
        assertNull(telescope.calibrate(50.0))
        assertTrue(telescope.calibrate(50.0, turn = 30.0)!!.startsWith("The telescope also turned in azimuth"))
        assertEquals(3.0, telescope.pointing.mountingError!!, 0.01)
        telescope.check(70.0, 10.0)
    }
}

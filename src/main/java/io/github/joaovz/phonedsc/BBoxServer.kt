package io.github.joaovz.phonedsc

import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread
import kotlin.math.roundToInt

/**
 * TCP server that answers SkySafari as a "Basic Encoder System" (BBox protocol).
 *
 * SkySafari asks for the position with the byte 'Q'. The reply holds both encoder
 * counts, azimuth first, each as a sign plus five digits, separated by a tab and
 * ended by a carriage return, e.g. "+04512\t+01297\r". Other bytes are ignored, so
 * the steps per revolution are entered in SkySafari rather than read from the app.
 *
 * @param port     TCP port to listen on (SkySafari's default is 4030).
 * @param pointing source of the tube's altitude and azimuth.
 */
class BBoxServer(private val port: Int, private val pointing: Pointing) {
    private var listener: ServerSocket? = null
    private val clients: MutableSet<Socket> = ConcurrentHashMap.newKeySet()

    /** Why the port could not be opened, or null if it is open. */
    @Volatile var error: String? = null
        private set

    /**
     * System.nanoTime() of SkySafari's last query, or null if none yet. SkySafari opens a new
     * connection for each reading, so this, not the number of open connections, shows it is reading.
     */
    @Volatile var lastQueryNanos: Long? = null
        private set

    /** Opens the port and accepts connections, on a background thread (Android forbids network work on the UI thread). */
    fun start() {
        val socket = ServerSocket().also { listener = it }
        thread(name = "bbox-accept") {
            try {
                socket.reuseAddress = true
                socket.bind(InetSocketAddress(port))
                while (true) {
                    val client = socket.accept()
                    thread(name = "bbox-client") { serve(client) }
                }
            } catch (e: IOException) {
                if (!socket.isClosed) error = e.message ?: e.toString() // otherwise stop() closed it: not an error
            } finally {
                socket.close()
            }
        }
    }

    /** Closes the port and every open connection. */
    fun stop() {
        listener?.close()
        clients.forEach { it.close() }
    }

    /**
     * Answers one connection's queries until it closes.
     * @param client the connected socket.
     */
    private fun serve(client: Socket) {
        clients += client
        try {
            client.use {
                it.tcpNoDelay = true // send each short reply at once
                val input = it.getInputStream()
                val output = it.getOutputStream()
                while (true) when (input.read()) {
                    -1 -> break
                    'Q'.code -> {
                        lastQueryNanos = System.nanoTime()
                        output.write(reply())
                    }
                }
            }
        } catch (e: IOException) {
            // Connection dropped, or closed by stop(): nothing else to clean up.
        } finally {
            clients -= client
        }
    }

    /**
     * Builds the reply to 'Q' from the current orientation.
     * @return the ASCII bytes "+AAAAA\t+BBBBB\r" (azimuth, altitude).
     */
    private fun reply(): ByteArray =
        "%+06d\t%+06d\r".format(Locale.US, counts(pointing.azimuth), counts(pointing.altitude))
            .toByteArray(Charsets.US_ASCII)

    /**
     * Converts an angle to encoder counts.
     * @param degrees angle in degrees; NaN (no reading yet) gives 0.
     * @return counts in [0, STEPS).
     */
    private fun counts(degrees: Double): Int =
        if (degrees.isNaN()) 0 else Math.floorMod((degrees / 360 * STEPS).roundToInt(), STEPS)

    companion object {
        /** Encoder steps per revolution, to be entered in SkySafari: 0.02° per step. */
        const val STEPS = 18000
    }
}

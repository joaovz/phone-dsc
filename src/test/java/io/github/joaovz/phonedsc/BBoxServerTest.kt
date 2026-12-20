package io.github.joaovz.phonedsc

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket

class BBoxServerTest {
    private val pointing = Pointing(null)
    private val port = ServerSocket(0).use { it.localPort } // a free port
    private val server = BBoxServer(port, pointing).apply { start() }

    @After
    fun stopServer() = server.stop()

    /** Connects to the server, retrying while it opens the port on its own thread. */
    private fun connect(): Socket {
        repeat(100) {
            try {
                return Socket("127.0.0.1", port)
            } catch (e: IOException) {
                Thread.sleep(20)
            }
        }
        return Socket("127.0.0.1", port)
    }

    /**
     * Sends [query] on a new connection, as SkySafari does, then closes the sending side.
     * @return everything the server replied before closing the connection.
     */
    private fun ask(query: String): String = connect().use {
        it.soTimeout = 2000
        it.getOutputStream().write(query.toByteArray(Charsets.US_ASCII))
        it.shutdownOutput()
        String(it.getInputStream().readAllBytes(), Charsets.US_ASCII)
    }

    @Test
    fun repliesWithAzimuthThenAltitude() {
        pointing.update(phone(30.0, 90.0))
        assertNull(server.lastQueryNanos)
        assertEquals("+04500\t+01500\r", ask("Q"))
        assertNotNull(server.lastQueryNanos)
    }

    @Test
    fun repliesZeroBeforeTheFirstReading() = assertEquals("+00000\t+00000\r", ask("Q"))

    @Test
    fun anglesWrapIntoOneTurn() {
        pointing.update(phone(-10.0, 359.995)) // rounds to 18000 counts, which is 0
        assertEquals("+00000\t+17500\r", ask("Q"))
    }

    @Test
    fun answersEveryQueryAndIgnoresOtherBytes() {
        pointing.update(phone(45.0, 180.0))
        assertEquals("+09000\t+02250\r".repeat(2), ask("HQ\rQ"))
    }

    @Test
    fun reportsABusyPort() {
        connect().close() // the first server holds the port
        val second = BBoxServer(port, pointing).apply { start() }
        repeat(100) { if (second.error == null) Thread.sleep(20) }
        assertNotNull(second.error)
        second.stop()
    }
}

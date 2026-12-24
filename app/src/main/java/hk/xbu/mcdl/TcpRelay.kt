package hk.xbu.mcdl

import java.io.Closeable
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore

/** User-started, bounded TCP relay. Closing it interrupts accepts and active streams. */
internal class TcpRelay(
    listenAddress: InetAddress,
    listenPort: Int,
    target: InetSocketAddress,
) : Closeable {
    private val lock = Any()
    private val sockets = mutableSetOf<Socket>()
    private val slots = Semaphore(8)
    private val workers = Executors.newFixedThreadPool(17)
    private val listener = ServerSocket()
    private var closed = false
    val port: Int get() = listener.localPort

    init {
        try {
            listener.reuseAddress = true
            listener.bind(InetSocketAddress(listenAddress, listenPort))
            workers.execute {
                try {
                    while (true) {
                        val incoming = listener.accept()
                        synchronized(lock) {
                            if (closed || !slots.tryAcquire()) {
                                incoming.close()
                            } else {
                                val outgoing = Socket()
                                sockets.add(incoming)
                                sockets.add(outgoing)
                                workers.execute { relay(incoming, outgoing, target) }
                            }
                        }
                    }
                } catch (_: IOException) { close() }
            }
        } catch (e: Exception) { close(); throw e }
    }

    private fun relay(incoming: Socket, outgoing: Socket, target: InetSocketAddress) {
        fun shutdown() { runCatching { incoming.close() }; runCatching { outgoing.close() } }
        fun copy(from: Socket, to: Socket) {
            try {
                from.getInputStream().copyTo(to.getOutputStream())
                to.shutdownOutput()
            } catch (_: IOException) { shutdown() }
        }
        try {
            outgoing.connect(target, 5000)
            val reply = synchronized(lock) {
                if (closed) return
                workers.submit { copy(outgoing, incoming) }
            }
            copy(incoming, outgoing)
            reply.get()
        } catch (_: Exception) {
            // A failed destination affects this connection, not the listening socket.
        } finally {
            shutdown()
            synchronized(lock) { sockets.remove(incoming); sockets.remove(outgoing) }
            slots.release()
        }
    }

    override fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            runCatching { listener.close() }
            sockets.forEach { runCatching { it.close() } }
            sockets.clear()
            workers.shutdownNow()
        }
    }
}

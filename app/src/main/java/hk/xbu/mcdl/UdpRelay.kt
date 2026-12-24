package hk.xbu.mcdl

import java.io.Closeable
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Maintains a separate upstream socket per local client so replies cannot cross sessions. */
internal class UdpRelay(address: InetAddress, port: Int, private val target: InetSocketAddress) : Closeable {
    private class Peer(val socket: DatagramSocket, var lastSeen: Long = System.nanoTime())
    private val lock = Any()
    private val peers = mutableMapOf<InetSocketAddress, Peer>()
    private val listener = DatagramSocket(null)
    private val workers = Executors.newFixedThreadPool(17)
    private var closed = false
    val port: Int get() = listener.localPort

    init {
        try {
            listener.bind(InetSocketAddress(address, port))
            workers.execute { receive() }
        } catch (e: Exception) { close(); throw e }
    }

    private fun receive() {
        val buffer = ByteArray(65535)
        try {
            while (true) {
                val packet = DatagramPacket(buffer, buffer.size)
                listener.receive(packet)
                val source = packet.socketAddress as InetSocketAddress
                val peer = synchronized(lock) {
                    if (closed) return
                    val entry = peers[source] ?: if (peers.size < 16) {
                        val socket = DatagramSocket()
                        try {
                            socket.connect(target)
                            socket.soTimeout = 1000
                            Peer(socket).also { created ->
                                peers[source] = created
                                workers.execute { receiveReplies(source, created) }
                            }
                        } catch (e: Exception) { socket.close(); throw e }
                    } else null
                    entry?.lastSeen = System.nanoTime()
                    entry
                } ?: continue
                try { peer.socket.send(DatagramPacket(buffer, packet.length)) }
                catch (_: IOException) { /* A destination failure must not stop other peers. */ }
            }
        } catch (_: IOException) { close() }
    }

    private fun receiveReplies(source: InetSocketAddress, peer: Peer) {
        val buffer = ByteArray(65535)
        try {
            while (true) {
                val packet = DatagramPacket(buffer, buffer.size)
                try { peer.socket.receive(packet) }
                catch (_: SocketTimeoutException) {
                    synchronized(lock) {
                        if (System.nanoTime() - peer.lastSeen >= TimeUnit.SECONDS.toNanos(60)) {
                            peers.remove(source, peer)
                            peer.socket.close()
                            return
                        }
                    }
                    continue
                }
                synchronized(lock) { peer.lastSeen = System.nanoTime() }
                listener.send(DatagramPacket(buffer, packet.length, source))
            }
        } catch (_: IOException) { /* Stop this peer only. */ }
        finally {
            synchronized(lock) { peers.remove(source, peer); peer.socket.close() }
        }
    }

    override fun close() = synchronized(lock) {
        if (closed) return
        closed = true
        listener.close()
        peers.values.forEach { it.socket.close() }
        peers.clear()
        workers.shutdownNow()
        Unit
    }
}

internal enum class RelayProtocol(val label: String) { TCP("TCP"), UDP("UDP"), BOTH("TCP + UDP") }

internal fun startPortRelay(protocol: RelayProtocol, address: InetAddress, port: Int, target: InetSocketAddress): Closeable {
    val tcp = if (protocol != RelayProtocol.UDP) TcpRelay(address, port, target) else null
    try {
        val udp = if (protocol != RelayProtocol.TCP) UdpRelay(address, tcp?.port ?: port, target) else null
        return Closeable { try { tcp?.close() } finally { udp?.close() } }
    } catch (e: Exception) { tcp?.close(); throw e }
}

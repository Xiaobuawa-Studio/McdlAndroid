package hk.xbu.mcdl

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class PortRelayTest {
    @Test fun bothProtocolsRoundTripAndReleaseTheSamePort() {
        val ip = InetAddress.getByName("127.0.0.1")
        val executor = Executors.newFixedThreadPool(2)
        try {
            ServerSocket(0, 1, ip).use { tcp ->
                DatagramSocket(InetSocketAddress(ip, tcp.localPort)).use { udp ->
                    tcp.soTimeout = 3000
                    udp.soTimeout = 3000
                    val replyTcp = executor.submit {
                        tcp.accept().use { peer ->
                            peer.soTimeout = 3000
                            peer.getOutputStream().write(peer.getInputStream().readBytes().reversedArray())
                        }
                    }
                    val replyUdp = executor.submit {
                        repeat(2) {
                            val request = DatagramPacket(ByteArray(64), 64)
                            udp.receive(request)
                            val reply = request.data.copyOf(request.length).reversedArray()
                            udp.send(DatagramPacket(reply, reply.size, request.socketAddress))
                        }
                    }
                    val port = ServerSocket(0, 1, ip).use { it.localPort }
                    startPortRelay(RelayProtocol.BOTH, ip, port, InetSocketAddress(ip, tcp.localPort)).use {
                        Socket().use { client ->
                            client.soTimeout = 3000
                            client.connect(InetSocketAddress(ip, port), 3000)
                            client.getOutputStream().write(byteArrayOf(4, 9, 2))
                            client.shutdownOutput()
                            assertArrayEquals(byteArrayOf(2, 9, 4), client.getInputStream().readBytes())
                        }
                        DatagramSocket().use { first -> DatagramSocket().use { second ->
                            val address = InetSocketAddress(ip, port)
                            fun send(client: DatagramSocket, value: Byte) {
                                client.soTimeout = 3000
                                val bytes = byteArrayOf(value, 7)
                                client.send(DatagramPacket(bytes, bytes.size, address))
                            }
                            fun receive(client: DatagramSocket, value: Byte) {
                                val packet = DatagramPacket(ByteArray(64), 64)
                                client.receive(packet)
                                assertArrayEquals(byteArrayOf(7, value), packet.data.copyOf(packet.length))
                            }
                            send(first, 3); send(second, 5)
                            receive(second, 5); receive(first, 3)
                        } }
                        replyTcp.get(3, TimeUnit.SECONDS)
                        replyUdp.get(3, TimeUnit.SECONDS)
                    }
                    ServerSocket().use { probe ->
                        probe.reuseAddress = true
                        probe.bind(InetSocketAddress(ip, port))
                    }
                    DatagramSocket(InetSocketAddress(ip, port)).close()
                }
            }
        } finally { executor.shutdownNow() }
    }

    @Test fun failedUdpBindRollsBackTcpInDualMode() {
        val ip = InetAddress.getByName("127.0.0.1")
        val port = ServerSocket().use { socket ->
            socket.reuseAddress = true
            socket.bind(InetSocketAddress(ip, 0))
            socket.localPort
        }
        DatagramSocket(InetSocketAddress(ip, port)).use { taken ->
            val endpoint = InetSocketAddress(ip, taken.localPort)
            assertThrows(java.net.BindException::class.java) {
                startPortRelay(RelayProtocol.BOTH, ip, taken.localPort, endpoint).close()
            }
            ServerSocket().use { probe ->
                probe.reuseAddress = true
                probe.bind(endpoint)
            }
        }
    }
}

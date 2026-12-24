package hk.xbu.mcdl

import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FrpArchiveTest {
    @get:Rule val folder = TemporaryFolder()
    private val root = "frp_0.72.1_android_arm64"

    private fun archive(vararg entries: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { gzip ->
            for ((name, text) in entries) {
                val body = text.toByteArray()
                val header = ByteArray(512)
                name.toByteArray().copyInto(header)
                body.size.toString(8).padStart(11, '0').toByteArray().copyInto(header, 124)
                header[156] = '0'.code.toByte()
                header.fill(32, 148, 156)
                header.sumOf { it.toInt() and 255 }.toString(8).padStart(6, '0').toByteArray().copyInto(header, 148)
                header[154] = 0
                gzip.write(header)
                gzip.write(body)
                gzip.write(ByteArray((512 - body.size % 512) % 512))
            }
            gzip.write(ByteArray(1024))
        }
        return out.toByteArray()
    }

    @Test fun extractsOnlyClientFiles() {
        val output = folder.newFolder()
        val bytes = archive("$root/frpc" to "client", "$root/frps" to "server", "$root/frpc.toml" to "example")
        unpackFrpClient(bytes.inputStream(), root, output)
        assertEquals(setOf("frpc", "frpc.toml"), output.list()?.toSet())
        assertEquals("client", output.resolve("frpc").readText())
    }

    @Test fun rejectsArchiveWithoutClient() {
        val output = folder.newFolder()
        val bytes = archive("$root/frps" to "server")
        assertThrows(IllegalStateException::class.java) { unpackFrpClient(bytes.inputStream(), root, output) }
        assertTrue(output.list().orEmpty().isEmpty())
    }

    @Test fun reportsProxyRejectionWithoutClaimingConnection() {
        val initial = FrpLive(active = true, message = "正在启动…")
        val loggedIn = initial.withLog("[I] login to server success")
        assertTrue(loggedIn.message.contains("等待隧道"))
        val rejected = loggedIn.withLog("[W] [test] start error: port already used")
        assertTrue(rejected.error.orEmpty().contains("端口被占用"))
        assertTrue(rejected.logs.last().contains("port already used"))
        assertEquals(rejected.error, rejected.withLog("[I] [other] start proxy success").error)
        assertNotNull(initial.withLog("[E] other runtime issue").error)
    }

    @Test fun exportsCustomTunnelNameSafely() {
        val config = makeFrpToml("localhost", 7000, 19132, 19133, "", true, "基岩\"内网")
        assertTrue(config.contains("name = \"基岩\\\"内网\""))
        assertThrows(IllegalArgumentException::class.java) {
            makeFrpToml("localhost", 7000, 19132, 19133, "", true, "a\nb")
        }
    }

    @Test fun configSupportsMultipleProxiesAndRejectsConflicts() {
        val tcp = FrpTunnel(25565, 25565, false, "Java")
        val udp = FrpTunnel(19132, 25565, true, "基岩")
        val config = makeFrpToml("localhost", 7000, "", listOf(tcp, udp))
        assertEquals(2, config.lineSequence().count { it == "[[proxies]]" })
        assertTrue(config.contains("name = \"Java\""))
        assertTrue(config.contains("type = \"udp\""))
        assertThrows(IllegalArgumentException::class.java) { makeFrpToml("localhost", 7000, "", listOf(tcp, udp.copy(name = "Java"))) }
        assertThrows(IllegalArgumentException::class.java) { makeFrpToml("localhost", 7000, "", listOf(tcp, udp.copy(udp = false))) }
    }

    @Test fun generatesConfigAndValidatesPorts() {
        val config = makeFrpToml("192。168。0。1", 7000, 19132, 19133, "x\"y", true)
        assertTrue(config.contains("serverAddr = \"192.168.0.1\""))
        assertTrue(config.contains("type = \"udp\""))
        assertTrue(config.contains("auth.token = \"x\\\"y\""))
        assertThrows(IllegalArgumentException::class.java) { makeFrpToml("localhost", 0, 1, 1, "", false) }
    }
}

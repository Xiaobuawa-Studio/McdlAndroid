package hk.xbu.mcdl

import java.io.File
import java.io.InputStream
import java.util.zip.GZIPInputStream

internal const val FRP_ARCHIVE_LIMIT = 48L * 1024 * 1024
private const val EXPANDED_LIMIT = 96L * 1024 * 1024

private fun InputStream.readExactly(bytes: ByteArray, count: Int = bytes.size) {
    var offset = 0
    while (offset < count) {
        val n = read(bytes, offset, count - offset)
        check(n > 0) { "归档意外结束" }
        offset += n
    }
}

internal fun unpackFrpClient(archive: InputStream, rootName: String, output: File) {
    require(rootName.matches(Regex("frp_[0-9]+(?:\\.[0-9]+){2}_android_(arm64|arm|amd64|386)")))
    val wanted = setOf("frpc", "frpc.toml", "LICENSE")
    val copied = mutableSetOf<String>()
    GZIPInputStream(archive).use { gzip ->
        val header = ByteArray(512)
        val buffer = ByteArray(32768)
        var expanded = 0L
        repeat(64) {
            gzip.readExactly(header)
            if (header.all { it == 0.toByte() }) {
                gzip.readExactly(header)
                check(header.all { it == 0.toByte() } && "frpc" in copied)
                return
            }
            fun field(from: Int, to: Int) = header.copyOfRange(from, to).decodeToString().substringBefore('\u0000').trim()
            val expectedSum = field(148, 156).toInt(8)
            check(expectedSum == header.indices.sumOf { if (it in 148..155) 32 else header[it].toInt() and 255 })
            val path = field(0, 100).removeSuffix("/")
            val size = field(124, 136).toLong(8)
            val type = header[156].toInt()
            check(size in 0..EXPANDED_LIMIT && field(345, 500).isEmpty())
            val padded = (size + 511) / 512 * 512
            expanded += 512 + padded
            check(expanded <= EXPANDED_LIMIT)
            val leaf = path.removePrefix("$rootName/")
            check((path == rootName && type == '5'.code && size == 0L) ||
                (path == "$rootName/$leaf" && leaf.matches(Regex("[A-Za-z0-9._-]+")) && (type == 0 || type == '0'.code)))
            val target = if (leaf in wanted) {
                check(copied.add(leaf) && size > 0)
                File(output, leaf).outputStream()
            } else null
            target.use { sink ->
                var remaining = padded
                while (remaining > 0) {
                    val step = minOf(remaining, buffer.size.toLong()).toInt()
                    gzip.readExactly(buffer, step)
                    val body = minOf(step.toLong(), (size - (padded - remaining)).coerceAtLeast(0)).toInt()
                    if (body > 0) sink?.write(buffer, 0, body)
                    remaining -= step
                }
            }
        }
        error("归档条目过多")
    }
}

internal data class FrpTunnel(val local: Int, val remote: Int, val udp: Boolean, val name: String) {
    val effectiveName get() = name.trim().ifBlank { "mcdl-${if (udp) "udp" else "tcp"}-$remote" }
}

internal fun makeFrpToml(host: String, server: Int, local: Int, remote: Int, token: String, udp: Boolean, tunnelName: String = ""): String =
    makeFrpToml(host, server, token, listOf(FrpTunnel(local, remote, udp, tunnelName)))

internal fun makeFrpToml(host: String, server: Int, token: String, tunnels: List<FrpTunnel>): String {
    val cleanHost = host.trim().replace('。', '.').replace('．', '.')
    require(cleanHost.length in 1..253 && cleanHost.matches(Regex("[A-Za-z0-9.:-]+")))
    require(server in 1..65535 && tunnels.size in 1..16)
    require(tunnels.all { it.local in 1..65535 && it.remote in 1..65535 && it.effectiveName.length <= 64 && it.name.none(Char::isISOControl) })
    require(tunnels.map { it.effectiveName }.distinct().size == tunnels.size) { "隧道名不能重复。" }
    require(tunnels.map { it.udp to it.remote }.distinct().size == tunnels.size) { "同协议的远程端口不能重复。" }
    require(token.length <= 256 && token.none { it.isISOControl() })
    fun escape(value: String) = value.replace("\\", "\\\\").replace("\"", "\\\"")
    val escaped = escape(token)
    return buildString {
        appendLine("serverAddr = \"$cleanHost\"")
        appendLine("serverPort = $server")
        if (token.isNotBlank()) {
            appendLine("auth.method = \"token\"")
            appendLine("auth.token = \"$escaped\"")
        }
        appendLine("transport.tls.enable = true")
        appendLine()
        tunnels.forEach { tunnel ->
            appendLine("[[proxies]]")
            appendLine("name = \"${escape(tunnel.effectiveName)}\"")
            appendLine("type = \"${if (tunnel.udp) "udp" else "tcp"}\"")
            appendLine("localIP = \"127.0.0.1\"")
            appendLine("localPort = ${tunnel.local}")
            appendLine("remotePort = ${tunnel.remote}")
            appendLine()
        }
    }
}

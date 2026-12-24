package hk.xbu.mcdl

import org.junit.Assert.*
import org.junit.Test

class FrpTomlTest {
    @Test fun nestedFieldsAndUnknownFieldsSurviveRoundTrip() {
        val text = """
            serverAddr = "example.invalid"
            transport.tls.enable = true
            "dotted.key" = { t = 12:30:00, value = 3 }
            [[proxies]]
            name = "web"
            type = "http"
            customDomains = ["mc.example.invalid"]
            [proxies.plugin]
            type = "static_file"
            localPath = "/path"
            [[visitors]]
            name = "visitor"
            type = "stcp"
            serverName = "web"
        """.trimIndent()
        val source = FrpToml.parse(text)
        assertEquals(source, FrpToml.parse(FrpToml.serialize(source)))
        val updated = FrpToml.update(source, listOf("proxies", 0, "plugin", "localPath"), "/changed")
        @Suppress("UNCHECKED_CAST")
        val result = FrpToml.parse(FrpToml.serialize(updated as Map<String, Any>))
        assertEquals(source["visitors"], result["visitors"])
        val proxy = (result["proxies"] as List<*>).first() as Map<*, *>
        assertEquals("/changed", (proxy["plugin"] as Map<*, *>)["localPath"])
    }

    @Test fun basicFormCreatesDefaultProxyAndPreservesAdvancedFields() {
        val initial = FrpToml.parse("transport.tls.enable = true\nvisitors = [{ name = 'v', type = 'stcp' }]")
        val created = FrpToml.patchProxy(initial, 0, "localPort", 19132L)
        val withAdvanced = FrpToml.patchProxy(created, 0, "metadatas", mapOf("region" to "local"))
        val edited = FrpToml.patchProxy(withAdvanced, 0, "type", "udp")
        val roundTrip = FrpToml.parse(FrpToml.serialize(edited))
        assertEquals(edited, roundTrip)
        assertEquals(initial["visitors"], roundTrip["visitors"])
        assertEquals(initial["transport"], roundTrip["transport"])
        val proxy = (roundTrip["proxies"] as List<*>).single() as Map<*, *>
        assertEquals("127.0.0.1", proxy["localIP"])
        assertEquals(mapOf("region" to "local"), proxy["metadatas"])
    }

    @Test fun advancedFormHidesOnlyFieldsCoveredByBasicForm() {
        for (path in listOf(listOf("serverAddr"), listOf("serverPort"), listOf("auth", "token"),
            listOf("proxies", 0, "name"), listOf("proxies", 1, "type"),
            listOf("proxies", 1, "localPort"), listOf("proxies", 1, "remotePort"))) {
            assertTrue(path.toString(), isFrpBasicField(path))
        }
        for (path in listOf(listOf("auth", "method"), listOf("proxies", 0, "localIP"),
            listOf("proxies", 0, "plugin", "type"), listOf("visitors", 0, "name"))) {
            assertFalse(path.toString(), isFrpBasicField(path))
        }
    }

    @Test fun tunnelNamesAreRequiredForActivationButBlankDraftCanBeParsed() {
        val draft = FrpToml.parse("[[proxies]]\nname = 'valid'\n[[proxies]]\nname = '  '")
        val error = assertThrows(IllegalArgumentException::class.java) { FrpToml.requireNamedProxies(draft) }
        assertTrue(error.message.orEmpty().contains("第 2 条"))
        FrpToml.requireNamedProxies(FrpToml.parse("[[proxies]]\nname = 'valid'"))
        FrpToml.requireNamedProxies(FrpToml.parse("[[visitors]]\nname = 'visitor'"))
    }

    @Test fun invalidTomlAndExtraAssignmentAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { FrpToml.parse("serverPort = [") }
        assertThrows(IllegalArgumentException::class.java) { FrpToml.parseValue("1\nother = true") }
    }

    @Test fun savedTokenCanBeRemovedAndRestored() {
        val text = "auth.token = \"demo\"\nauth.method = \"token\""
        val noToken = FrpToml.withoutToken(text)
        assertFalse(noToken.contains("demo"))
        assertEquals(FrpToml.parse(text), FrpToml.parse(FrpToml.restoreToken(noToken, "demo")))
    }

    @Test fun upstreamFullExampleRoundTripWhenProvided() {
        val path = System.getenv("MCDL_FRP_TEST_EXAMPLE") ?: return
        val parsed = FrpToml.parse(java.io.File(path).readText())
        assertEquals(15, (parsed["proxies"] as List<*>).size)
        assertEquals(2, (parsed["visitors"] as List<*>).size)
        assertEquals(parsed, FrpToml.parse(FrpToml.serialize(parsed)))
    }
}

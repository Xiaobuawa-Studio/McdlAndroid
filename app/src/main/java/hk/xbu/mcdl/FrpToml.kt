package hk.xbu.mcdl

import org.tomlj.Toml
import org.tomlj.TomlTable
import org.tomlj.TomlArray

internal object FrpToml {
    const val LIMIT = 128 * 1024

    fun parse(text: String): Map<String, Any> {
        require(text.toByteArray().size <= LIMIT) { "配置超过 128 KiB。" }
        val result = Toml.parse(text)
        require(!result.hasErrors()) { result.errors().first().position().let { "TOML 格式错误：$it" } }
        @Suppress("UNCHECKED_CAST")
        return value(result) as Map<String, Any>
    }

    private fun value(input: Any): Any = when (input) {
        is TomlTable -> input.keySet().associateWith { value(checkNotNull(input.get(listOf(it)))) }
        is TomlArray -> (0 until input.size()).map { value(checkNotNull(input.get(it))) }
        else -> input
    }

    fun requireNamedProxies(fields: Map<String, Any>) {
        val entries = fields["proxies"] ?: return
        require(entries is List<*>) { "proxies 必须是隧道列表。" }
        entries.forEachIndexed { index, proxy ->
            val name = (proxy as? Map<*, *>)?.get("name") as? String
            require(!name.isNullOrBlank()) { "请填写第 ${index + 1} 条隧道的名称。" }
        }
    }

    fun restoreToken(text: String, token: String): String {
        if (token.isEmpty()) return text
        val fields = parse(text)
        val auth = fields["auth"]
        if (auth is Map<*, *> && auth.containsKey("token")) return text
        return serialize(fields + ("auth" to ((auth as? Map<*, *>).orEmpty() + ("token" to token))))
    }

    fun withoutToken(text: String): String {
        val fields = parse(text)
        if ((fields["auth"] as? Map<*, *>)?.containsKey("token") != true) return text
        @Suppress("UNCHECKED_CAST")
        return serialize(update(fields, listOf("auth", "token"), null) as Map<String, Any>)
    }

    fun parseValue(text: String): Any {
        val fields = parse("value = $text")
        require(fields.keys == setOf("value")) { "请输入一个 TOML 值。" }
        return fields.getValue("value")
    }

    fun literal(item: Any): String = when (item) {
        is String -> buildString {
            append('"')
            item.forEach { c -> when (c) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (c.code < 32 || c.code == 127) append("\\u" + c.code.toString(16).padStart(4, '0')) else append(c)
            } }
            append('"')
        }
        is Map<*, *> -> item.entries.joinToString(", ", "{ ", " }") { (key, v) -> "${Toml.joinKeyPath(listOf(key as String))} = ${literal(checkNotNull(v))}" }
        is List<*> -> item.joinToString(", ", "[", "]") { literal(checkNotNull(it)) }
        is java.time.LocalTime -> item.format(java.time.format.DateTimeFormatter.ISO_LOCAL_TIME)
        is java.time.LocalDateTime -> item.format(java.time.format.DateTimeFormatter.ISO_LOCAL_DATE_TIME)
        is java.time.OffsetDateTime -> item.format(java.time.format.DateTimeFormatter.ISO_OFFSET_DATE_TIME)
        is Double -> when { item.isNaN() -> "nan"; item == Double.POSITIVE_INFINITY -> "inf"; item == Double.NEGATIVE_INFINITY -> "-inf"; else -> item.toString() }
        else -> item.toString()
    }

    fun serialize(fields: Map<String, Any>): String = buildString {
        fun key(name: String) = Toml.joinKeyPath(listOf(name))
        val tables = fields.filterValues { it is List<*> && it.isNotEmpty() && it.all { v -> v is Map<*, *> } }
        fields.filterKeys { it !in tables }.forEach { (name, item) -> appendLine("${key(name)} = ${literal(item)}") }
        tables.forEach { (name, array) ->
            (array as List<*>).forEach { entry ->
                appendLine()
                appendLine("[[${key(name)}]]")
                (entry as Map<*, *>).forEach { (k, v) -> appendLine("${key(k as String)} = ${literal(checkNotNull(v))}") }
            }
        }
    }

    fun patchField(fields: Map<String, Any>, key: String, value: Any?): Map<String, Any> =
        LinkedHashMap(fields).apply { if (value == null) remove(key) else put(key, value) }

    fun patchProxy(fields: Map<String, Any>, index: Int, key: String, value: Any?): Map<String, Any> {
        val existing = fields["proxies"] as? List<*> ?: emptyList<Any>()
        val rows = existing.map { checkNotNull(it) }.toMutableList()
        if (rows.isEmpty() && index == 0) rows.add(mapOf("type" to "tcp", "localIP" to "127.0.0.1"))
        val row = rows[index] as? Map<*, *> ?: error("该隧道不是 TOML 表。")
        rows[index] = patchField(row.entries.associate { it.key as String to checkNotNull(it.value) }, key, value)
        return patchField(fields, "proxies", rows)
    }

    fun update(node: Any, path: List<Any>, item: Any?): Any {
        val id = path.first()
        return when (node) {
            is Map<*, *> -> {
                @Suppress("UNCHECKED_CAST")
                val copy = LinkedHashMap(node as Map<String, Any>)
                val key = id as String
                if (path.size > 1) copy[key] = update(copy.getValue(key), path.drop(1), item)
                else if (item == null) copy.remove(key) else copy[key] = item
                copy
            }
            is List<*> -> node.toMutableList().apply {
                val index = id as Int
                if (path.size > 1) set(index, update(checkNotNull(get(index)), path.drop(1), item))
                else if (item == null) removeAt(index) else if (index == size) add(item) else set(index, item)
            }
            else -> error("该字段不是容器。")
        }
    }
}

package hk.xbu.mcdl

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import ui.feice.mochi.basic.MochiTextField

private data class FieldAddition(val path: List<Any>, val entryIndex: Int? = null, val initial: String = "")

internal fun isFrpBasicField(path: List<Any>): Boolean = when {
    path.size == 1 -> path[0] in setOf("serverAddr", "serverPort")
    path == listOf("auth", "token") -> true
    path.size == 3 && path[0] == "proxies" && path[1] is Int ->
        path[2] in setOf("name", "type", "localPort", "remotePort")
    else -> false
}

private fun frpSensitiveField(path: List<Any>): Boolean = path.any {
    Regex("(?i)token|password|secret|proxyurl|authorization|keycontent").containsMatchIn(it.toString())
}

@Composable
internal fun FrpStructuredFields(fields: Map<String, Any>, enabled: Boolean, change: (List<Any>, Any?) -> Unit) {
    var adding by remember { mutableStateOf<FieldAddition?>(null) }
    FrpFieldGroup(fields, emptyList(), enabled, change) { adding = it }
    RetainedDialog(adding) { target, visible ->
        var name by remember(target) { mutableStateOf("") }
        var text by remember(target) { mutableStateOf(target.initial) }
        var error by remember(target) { mutableStateOf<String?>(null) }
        GlassDialog(visible = visible, onDismissRequest = { adding = null },
            title = { Text(if (target.entryIndex == null) "新增字段" else "新增条目") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (target.entryIndex == null) FrpAdvancedInput("字段名", name, { name = it.take(256); error = null }, enabled)
                    FrpAdvancedInput("TOML 值", text, { text = it.take(FrpToml.LIMIT); error = null }, enabled,
                        secure = frpSensitiveField(target.path + name.trim()), multiline = true, error = error)
                }
            }, confirmButton = {
                GlassTextButton(enabled = enabled && visible, onClick = {
                    runCatching {
                        val path = if (target.entryIndex != null) target.path + target.entryIndex else {
                            val key = name.trim()
                            require(key.isNotEmpty() && key.none(Char::isISOControl)) { "请输入有效的字段名。" }
                            val path = target.path + key
                            require(!isFrpBasicField(path)) { "请在基础表单编辑此字段。" }
                            val group = target.path.fold(fields as Any) { node, part ->
                                checkNotNull(if (node is Map<*, *>) node[part] else (node as List<*>)[part as Int])
                            } as Map<*, *>
                            require(key !in group) { "此字段已存在，请编辑原字段。" }
                            path
                        }
                        change(path, FrpToml.parseValue(text))
                    }.onSuccess { adding = null }.onFailure { error = it.message ?: "无效的 TOML 值。" }
                }) { Text("应用") }
            }, dismissButton = { GlassTextButton(onClick = { adding = null }) { Text("取消") } })
    }
}

@Composable
private fun FrpFieldGroup(node: Any, parent: List<Any>, enabled: Boolean, change: (List<Any>, Any?) -> Unit, add: (FieldAddition) -> Unit) {
    val entries: List<Pair<Any, Any>> = when (node) {
        is Map<*, *> -> node.entries.map { checkNotNull(it.key) to checkNotNull(it.value) }
        is List<*> -> node.mapIndexed { index, value -> index to checkNotNull(value) }
        else -> emptyList()
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        entries.forEach { (part, value) ->
            val path = parent + part
            if (isFrpBasicField(path)) return@forEach
            val label = if (part is Int) {
                (value as? Map<*, *>)?.get("name")?.toString()?.takeIf { it.isNotBlank() } ?: "条目 ${part + 1}"
            } else part.toString()
            key(part) {
                if (value is Map<*, *> || value is List<*>) {
                    var expanded by remember { mutableStateOf(false) }
                    GlassCard(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(label, Modifier.weight(1f), style = GlassTheme.typography.titleMedium)
                            Text(if (expanded) "收起" else "展开", color = GlassTheme.colorScheme.primary, style = GlassTheme.typography.bodySmall)
                        }
                    }
                    AppContentVisibility(expanded) {
                        Column(Modifier.fillMaxWidth().padding(start = 8.dp, top = 8.dp)) {
                            FrpFieldGroup(value, path, enabled && expanded, change, add)
                        }
                    }
                } else FrpAdvancedValue(path, label, value, enabled, change)
            }
        }
        if (node is Map<*, *>) GlassTextButton(enabled = enabled, onClick = { add(FieldAddition(parent)) }) { Text("新增字段") }
        if (node is List<*> && parent != listOf("proxies")) GlassTextButton(enabled = enabled, onClick = {
            add(FieldAddition(parent, entryIndex = node.size, initial = if (node.firstOrNull() is Map<*, *>) "{}" else ""))
        }) { Text("新增条目") }
    }
}

@Composable
private fun FrpAdvancedValue(path: List<Any>, label: String, value: Any, enabled: Boolean, change: (List<Any>, Any?) -> Unit) {
    val original = if (value is String) value else FrpToml.literal(value)
    var text by remember(value) { mutableStateOf(original) }
    var error by remember(value) { mutableStateOf<String?>(null) }
    fun apply() {
        if (!enabled || text == original) return
        runCatching { change(path, if (value is String) text else FrpToml.parseValue(text)) }
            .onSuccess { error = null; text = original }
            .onFailure { error = it.message ?: "无效的 TOML 值。" }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FrpAdvancedInput(label, text, { text = it.take(FrpToml.LIMIT); error = null }, enabled,
            secure = frpSensitiveField(path), multiline = '\n' in original && !frpSensitiveField(path), error = error, onDone = ::apply)
        if (text != original) GlassTextButton(enabled = enabled, onClick = ::apply) { Text("应用") }
    }
}

@Composable
private fun FrpAdvancedInput(label: String, value: String, update: (String) -> Unit, enabled: Boolean,
                             secure: Boolean = false, multiline: Boolean = false, error: String? = null, onDone: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = GlassTheme.typography.bodySmall, color = GlassTheme.colorScheme.onSurfaceVariant)
        MochiTextField(value, update, Modifier.fillMaxWidth().heightIn(min = 44.dp), enabled = enabled,
            singleLine = !multiline, secure = secure, clearButton = !secure && !multiline, error = error,
            keyboardOptions = KeyboardOptions(imeAction = if (onDone != null && !multiline) ImeAction.Done else ImeAction.Default),
            keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }))
    }
}

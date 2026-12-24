package hk.xbu.mcdl

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class FrpSecrets(context: Context) {
    private val prefs = context.getSharedPreferences("frp_secure", Context.MODE_PRIVATE)

    private fun key(create: Boolean): SecretKey? {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        if (!create) return null
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }

    fun read(name: String): String? {
        val record = prefs.getString(name, null) ?: return null
        val (iv, bytes) = record.split(':', limit = 2)
        return Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.DECRYPT_MODE, checkNotNull(key(false)), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
            updateAAD(name.toByteArray())
            doFinal(Base64.decode(bytes, Base64.NO_WRAP)).decodeToString()
        }
    }

    fun write(name: String, value: String?) {
        val editor = prefs.edit()
        if (value.isNullOrEmpty()) editor.remove(name)
        else {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.ENCRYPT_MODE, checkNotNull(key(true)))
                updateAAD(name.toByteArray())
            }
            val encrypted = cipher.doFinal(value.toByteArray())
            editor.putString(name, Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(encrypted, Base64.NO_WRAP))
        }
        check(editor.commit())
    }

    fun queueConfig(text: String, rememberToken: Boolean, forgetNow: Boolean = false) {
        synchronized(writer) {
            queued?.cancel(false)
            queued = writer.schedule({
                val result = runCatching {
                    if (!rememberToken) {
                        write("token", null)
                        if (forgetNow) read("raw_toml")?.let { write("raw_toml", FrpToml.withoutToken(it)) }
                    }
                    val fields = runCatching { FrpToml.parse(text) }.getOrNull()
                    if (fields != null && text.isNotBlank()) {
                        val token = (fields["auth"] as? Map<*, *>)?.get("token") as? String
                        write("raw_toml", FrpToml.withoutToken(text))
                        if (rememberToken) write("token", token)
                    }
                    check(prefs.edit().putBoolean("remember_token", rememberToken).commit())
                }
                saveError.value = if (result.isFailure) "无法自动保存 FRP 配置。" else null
            }, if (forgetNow) 0L else 350L, java.util.concurrent.TimeUnit.MILLISECONDS)
        }
    }

    fun remembersToken(): Boolean = prefs.getBoolean("remember_token", prefs.contains("token"))

    companion object {
        private const val ALIAS = "mcdl-frp-config-v1"
        private val writer = java.util.concurrent.Executors.newSingleThreadScheduledExecutor()
        private var queued: java.util.concurrent.ScheduledFuture<*>? = null
        val saveError = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    }
}

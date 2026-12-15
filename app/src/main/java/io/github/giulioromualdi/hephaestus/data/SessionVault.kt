package io.github.giulioromualdi.hephaestus.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject

/** Store the API key and both endpoint bases together. Android Keystore holds the wrapping key. */
class SessionVault(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "hephaestus-session.v1"))
    private val alias = "hephaestus.session.v1"

    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun cipher() = Cipher.getInstance("AES/GCM/NoPadding")

    @Synchronized
    fun load(): Access? {
        val payload =
            try {
                file.readFully()
            } catch (_: FileNotFoundException) {
                return null
            }
        require(payload.size >= 12 + 16) { "Incomplete saved session." }
        val key = store().getKey(alias, null) as? SecretKey ?: error("Missing device key.")
        val decoder =
            cipher().apply {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, payload.copyOfRange(0, 12)))
            }
        val fields =
            JSONObject(String(decoder.doFinal(payload, 12, payload.size - 12), Charsets.UTF_8))
        return Access(
            Site.parse(fields.getString("api"), fields.getString("web")),
            fields.getString("key"),
        )
    }

    @Synchronized
    fun save(access: Access) {
        val key =
            store().getKey(alias, null) as? SecretKey
                ?: KeyGenerator.getInstance("AES", "AndroidKeyStore").run {
                    init(
                        KeyGenParameterSpec.Builder(
                                alias,
                                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                            )
                            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                            .setKeySize(256)
                            .build()
                    )
                    generateKey()
                }
        val encoder = cipher().apply { init(Cipher.ENCRYPT_MODE, key) }
        check(encoder.iv.size == 12)
        val fields =
            JSONObject()
                .put("api", access.site.api.toString())
                .put("web", access.site.web.toString())
                .put("key", access.apiKey)
        val payload = encoder.iv + encoder.doFinal(fields.toString().toByteArray(Charsets.UTF_8))
        val out = file.startWrite()
        try {
            out.write(payload)
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }

    @Synchronized
    fun clear() {
        file.delete()
        val keys = store()
        if (keys.containsAlias(alias)) keys.deleteEntry(alias)
    }
}

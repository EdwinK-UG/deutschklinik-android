package com.deutschklinik.app.feature.account

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.deutschklinik.app.data.AtomicStore
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Small secrets on the device: the session and the secret half of an e-mail link. */
interface Vault {
    fun read(name: String): String?
    /** False when it could only be kept until the app closes. */
    fun write(name: String, value: String): Boolean
    fun delete(name: String)
}

/** AES-GCM with a key that lives in the Android Keystore, so a copied file is useless elsewhere. Backups exclude it. */
class KeystoreVault(private val files: AtomicStore) : Vault {
    private val memory = HashMap<String, String>()

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build()
            )
            generateKey()
        }
    }

    @Synchronized override fun read(name: String): String? {
        memory[name]?.let { return it }
        val b = files.read("vault/$name") ?: return null
        return try {
            val c = Cipher.getInstance(MODE); c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b, 0, IV))
            c.updateAAD(name.toByteArray()); c.doFinal(b, IV, b.size - IV).decodeToString().also { memory[name] = it }
        } catch (_: GeneralSecurityException) { files.delete("vault/$name"); null } catch (_: RuntimeException) { null }
    }

    @Synchronized override fun write(name: String, value: String): Boolean {
        memory[name] = value
        // Some phones have a broken Keystore. Then the session lasts until the app closes; it is never stored in plain text.
        return try {
            val c = Cipher.getInstance(MODE); c.init(Cipher.ENCRYPT_MODE, key())
            c.updateAAD(name.toByteArray()); files.write("vault/$name", c.iv + c.doFinal(value.toByteArray())); true
        } catch (_: Exception) { files.delete("vault/$name"); false }
    }

    @Synchronized override fun delete(name: String) { memory.remove(name); files.delete("vault/$name") }

    private companion object { const val ALIAS = "dk_session"; const val MODE = "AES/GCM/NoPadding"; const val IV = 12 }
}

class MemoryVault : Vault {
    private val m = HashMap<String, String>()
    override fun read(name: String) = m[name]
    override fun write(name: String, value: String): Boolean { m[name] = value; return true }
    override fun delete(name: String) { m.remove(name) }
}

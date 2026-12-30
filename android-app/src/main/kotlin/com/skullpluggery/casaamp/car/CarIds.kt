package com.skullpluggery.casaamp.car

import com.russhwolf.settings.Settings
import com.skullpluggery.casaamp.core.car.CarNode
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

private const val KEY = "id_key"
private const val KEY_BYTES = 32
private const val NONCE_BYTES = 12
private const val TAG_BITS = 128
private const val HMAC = "HmacSHA256"

/* The ids of what a car lists, unreadable to it: a radio station can have the address of its stream in its uri, sign-in
   included. They still hold all that is needed after the app was started anew, and nobody else can make one up. The same
   place always has the same id, as a car knows a list by it: so the nonce comes from what it stands for. */
class CarIds(private val settings: Settings) {
    private val key: ByteArray by lazy {
        settings.getStringOrNull(KEY)?.let(Base64.getDecoder()::decode)
            ?: ByteArray(KEY_BYTES).also { SecureRandom().nextBytes(it) }.also { settings.putString(KEY, Base64.getEncoder().encodeToString(it)) }
    }

    private fun derived(purpose: String, data: ByteArray = ByteArray(0)): ByteArray =
        Mac.getInstance(HMAC).apply { init(SecretKeySpec(key, HMAC)) }.run {
            update(purpose.toByteArray())
            doFinal(data)
        }

    private fun cipher(mode: Int, nonce: ByteArray): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply { init(mode, SecretKeySpec(derived("key"), "AES"), GCMParameterSpec(TAG_BITS, nonce)) }

    fun idOf(node: CarNode): String {
        val text = node.id.toByteArray()
        val nonce = derived("nonce", text).copyOf(NONCE_BYTES)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(nonce + cipher(Cipher.ENCRYPT_MODE, nonce).doFinal(text))
    }

    /** Null for an id that is not from here. */
    fun nodeOf(id: String): CarNode? = try {
        val bytes = Base64.getUrlDecoder().decode(id)
        if (bytes.size <= NONCE_BYTES) null else CarNode.of(String(cipher(Cipher.DECRYPT_MODE, bytes.copyOf(NONCE_BYTES)).doFinal(bytes, NONCE_BYTES, bytes.size - NONCE_BYTES)))
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: GeneralSecurityException) {
        null
    }
}

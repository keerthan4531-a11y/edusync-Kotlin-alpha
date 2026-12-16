package com.edusync.core.data.remote

import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class E2eeKeyPair(
    val publicKeyB64: String,
    val privateKeyB64: String
)

data class EncryptedEnvelope(
    val ciphertextB64: String,
    val ivB64: String,
    val senderPublicKeyB64: String
)

/**
 * Zero-dependency End-to-End Encryption using ECDH (P-256) + AES-256-GCM.
 * Server never sees plaintext mail bodies when recipient public key is registered.
 */
object E2eeCrypto {

    @Volatile
    private var localKeys: E2eeKeyPair? = null

    fun attachOrGenerateKeys(load: () -> E2eeKeyPair?, save: (E2eeKeyPair) -> Unit): E2eeKeyPair {
        val existing = load()
        if (existing != null && existing.publicKeyB64.isNotBlank() && existing.privateKeyB64.isNotBlank()) {
            localKeys = existing
            return existing
        }
        val generated = generateKeyPair()
        localKeys = generated
        save(generated)
        return generated
    }

    fun publicKeyBase64(): String? = localKeys?.publicKeyB64

    fun generateKeyPair(): E2eeKeyPair {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"))
        val pair = kpg.generateKeyPair()
        val enc = Base64.getEncoder()
        return E2eeKeyPair(
            publicKeyB64 = enc.encodeToString(pair.public.encoded),
            privateKeyB64 = enc.encodeToString(pair.private.encoded)
        )
    }

    fun encryptFor(recipientPublicKeyB64: String, plaintext: String): EncryptedEnvelope? {
        val keys = localKeys ?: return null
        return runCatching {
            val priv = decodePrivateKey(keys.privateKeyB64)
            val pub = decodePublicKey(recipientPublicKeyB64)
            val aesKey = deriveSharedAesKey(priv, pub)

            val iv = ByteArray(12)
            SecureRandom().nextBytes(iv)

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, aesKey, GCMParameterSpec(128, iv))
            val encrypted = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))

            val enc = Base64.getEncoder()
            EncryptedEnvelope(
                ciphertextB64 = enc.encodeToString(encrypted),
                ivB64 = enc.encodeToString(iv),
                senderPublicKeyB64 = keys.publicKeyB64
            )
        }.getOrNull()
    }

    fun decryptFrom(senderPublicKeyB64: String, ciphertextB64: String, ivB64: String): String? {
        val keys = localKeys ?: return null
        return runCatching {
            val priv = decodePrivateKey(keys.privateKeyB64)
            val pub = decodePublicKey(senderPublicKeyB64)
            val aesKey = deriveSharedAesKey(priv, pub)

            val dec = Base64.getDecoder()
            val iv = dec.decode(ivB64)
            val ciphertext = dec.decode(ciphertextB64)

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, aesKey, GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        }.getOrNull()
    }

    private fun deriveSharedAesKey(priv: PrivateKey, pub: PublicKey): SecretKeySpec {
        val ka = KeyAgreement.getInstance("ECDH")
        ka.init(priv)
        ka.doPhase(pub, true)
        val shared = ka.generateSecret()
        val digest = MessageDigest.getInstance("SHA-256").digest(shared)
        return SecretKeySpec(digest, "AES")
    }

    private fun decodePublicKey(b64: String): PublicKey {
        val bytes = Base64.getDecoder().decode(b64)
        return KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(bytes))
    }

    private fun decodePrivateKey(b64: String): PrivateKey {
        val bytes = Base64.getDecoder().decode(b64)
        return KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(bytes))
    }
}

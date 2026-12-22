package app.tikr.backup

import kotlinx.serialization.Serializable
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.text.Normalizer
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Mit einem Passwort verschlüsselter Teil des Backups (#78). [salt], [iv] und [data] sind Base64. */
@Serializable
data class SecureBlock(
    val v: Int = 0,
    val kdf: String = "",
    val iterations: Int = 0,
    val salt: String = "",
    val cipher: String = "",
    val iv: String = "",
    val data: String = "",
)

sealed interface Unlocked {
    data class Ok(val text: String) : Unlocked
    /** Falsches Passwort oder veränderte Datei; beides ist nicht zu unterscheiden. */
    data object Rejected : Unlocked
    /** Verfahren, das diese Version nicht kennt. */
    data object Unsupported : Unlocked
}

/** AES-256-GCM mit einem Schlüssel aus PBKDF2-HMAC-SHA256. Rechnet spürbar lange, nicht im Hauptthread aufrufen. */
object BackupCrypto {
    const val MIN_PASSWORD = 12
    const val ITERATIONS = 600_000
    private const val VERSION = 1
    private const val KDF = "PBKDF2-HMAC-SHA256"
    private const val CIPHER = "AES-256-GCM"

    /** Obergrenze, damit eine manipulierte Datei die App nicht minutenlang rechnen lässt. */
    private val ALLOWED_ITERATIONS = 100_000..5_000_000

    fun encrypt(text: String, password: String, iterations: Int = ITERATIONS): SecureBlock {
        val random = SecureRandom()
        val salt = ByteArray(16).also(random::nextBytes)
        val iv = ByteArray(12).also(random::nextBytes)
        val head = SecureBlock(VERSION, KDF, iterations, b64(salt), CIPHER, b64(iv))
        val cipher = cipher(Cipher.ENCRYPT_MODE, head, password, salt, iv)
        return head.copy(data = b64(cipher.doFinal(text.encodeToByteArray())))
    }

    fun supported(b: SecureBlock) =
        b.v == VERSION && b.kdf == KDF && b.cipher == CIPHER && b.iterations in ALLOWED_ITERATIONS

    fun decrypt(block: SecureBlock, password: String): Unlocked {
        if (!supported(block)) return Unlocked.Unsupported
        if (password.isEmpty()) return Unlocked.Rejected
        return try {
            val decoder = Base64.getDecoder()
            val cipher = cipher(Cipher.DECRYPT_MODE, block, password, decoder.decode(block.salt), decoder.decode(block.iv))
            Unlocked.Ok(cipher.doFinal(decoder.decode(block.data)).decodeToString())
        } catch (_: GeneralSecurityException) {
            Unlocked.Rejected
        } catch (_: IllegalArgumentException) {
            Unlocked.Rejected // kein gültiges Base64 oder leeres Salt
        }
    }

    private fun cipher(mode: Int, head: SecureBlock, password: String, salt: ByteArray, iv: ByteArray): Cipher {
        // Gleiche Zeichen, gleiches Passwort: Umlaute können je nach Tastatur zerlegt ankommen.
        val chars = Normalizer.normalize(password, Normalizer.Form.NFC).toCharArray()
        val spec = PBEKeySpec(chars, salt, head.iterations, 256)
        try {
            val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
                updateAAD("tikr-secure|${head.v}|${head.kdf}|${head.iterations}|${head.salt}|${head.cipher}".encodeToByteArray())
            }
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
    }

    private fun b64(bytes: ByteArray) = Base64.getEncoder().encodeToString(bytes)
}

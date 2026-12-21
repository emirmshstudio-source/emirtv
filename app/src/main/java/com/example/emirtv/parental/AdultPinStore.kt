package com.example.emirtv.parental

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

data class AdultPinRecord(val salt: ByteArray, val hash: ByteArray, val iterations: Int = 600_000) {
    fun matches(pin: String): Boolean = MessageDigest.isEqual(hash, derive(pin, salt, iterations))
    companion object {
        fun create(pin: String): AdultPinRecord {
            val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
            return AdultPinRecord(salt, derive(pin, salt, 600_000))
        }
        private fun derive(pin: String, salt: ByteArray, iterations: Int): ByteArray {
            val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, 256)
            return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
            finally { spec.clearPassword() }
        }
    }
}

interface AdultPinStore {
    fun read(): AdultPinRecord?
    fun write(record: AdultPinRecord)
}

class MemoryAdultPinStore : AdultPinStore {
    private var record: AdultPinRecord? = null
    override fun read() = record
    override fun write(record: AdultPinRecord) { this.record = record }
}

/** PIN verifier only; the unlocked state is never persisted or backed up. */
class FileAdultPinStore(context: Context, name: String = "iptv-adult-pin") : AdultPinStore {
    private val file = AtomicFile(File(context.noBackupFilesDir, name))
    override fun read(): AdultPinRecord? {
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return null
        val fields = file.openRead().bufferedReader().use { it.readText() }.split(':')
        require(fields.size == 4 && fields[0] == "1")
        val iterations = fields[1].toInt().also { require(it in 100_000..1_000_000) }
        val decoder = Base64.getDecoder()
        val salt = decoder.decode(fields[2]).also { require(it.size == 16) }
        val hash = decoder.decode(fields[3]).also { require(it.size == 32) }
        return AdultPinRecord(salt, hash, iterations)
    }
    override fun write(record: AdultPinRecord) {
        val encoder = Base64.getEncoder()
        val bytes = "1:${record.iterations}:${encoder.encodeToString(record.salt)}:${encoder.encodeToString(record.hash)}".toByteArray()
        val stream = file.startWrite()
        try { stream.write(bytes); file.finishWrite(stream) }
        catch (error: Exception) { file.failWrite(stream); throw error }
    }
}

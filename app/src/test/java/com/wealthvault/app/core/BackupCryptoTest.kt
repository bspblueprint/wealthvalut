package com.wealthvault.app.core

import com.wealthvault.app.core.crypto.BackupCrypto
import com.wealthvault.app.core.crypto.NotABackupException
import com.wealthvault.app.core.crypto.WrongPasswordException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class BackupCryptoTest {
    private val json = """{"assets":[{"name":"EPF","currentValue":812345.5}],"note":"₹ test"}""".toByteArray()

    @Test fun round_trip() {
        val enc = BackupCrypto.encrypt(json, "secret123".toCharArray())
        assertFalse(String(enc, Charsets.ISO_8859_1).contains("EPF")) // not readable as plain text
        assertArrayEquals(json, BackupCrypto.decrypt(enc, "secret123".toCharArray()))
    }

    @Test(expected = WrongPasswordException::class)
    fun wrong_password_is_rejected() {
        val enc = BackupCrypto.encrypt(json, "secret123".toCharArray())
        BackupCrypto.decrypt(enc, "secret124".toCharArray())
    }

    @Test(expected = WrongPasswordException::class)
    fun tampering_is_detected() {
        val enc = BackupCrypto.encrypt(json, "secret123".toCharArray())
        enc[enc.size - 5] = (enc[enc.size - 5] + 1).toByte()
        BackupCrypto.decrypt(enc, "secret123".toCharArray())
    }

    @Test(expected = NotABackupException::class)
    fun random_file_is_rejected() {
        BackupCrypto.decrypt("hello world, definitely not a backup file".toByteArray(), "secret123".toCharArray())
    }

    @Test(expected = IllegalArgumentException::class)
    fun short_password_is_refused() {
        BackupCrypto.encrypt(json, "123".toCharArray())
    }
}

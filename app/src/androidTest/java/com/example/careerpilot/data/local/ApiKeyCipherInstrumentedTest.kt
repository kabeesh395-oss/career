package com.example.careerpilot.data.local

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ApiKeyCipherInstrumentedTest {
    @Test
    fun geminiKeyIsEncryptedWithRandomIvAndCanBeRecoveredOnDevice() {
        val secret = "AIzaSy-user-owned-test-key"
        val firstCiphertext = ApiKeyCipher.encrypt(secret)
        val secondCiphertext = ApiKeyCipher.encrypt(secret)

        assertTrue(firstCiphertext.startsWith("enc:v1:"))
        assertFalse(firstCiphertext.contains(secret))
        assertNotEquals(firstCiphertext, secondCiphertext)
        assertEquals(secret, ApiKeyCipher.decrypt(firstCiphertext))
    }
}

package com.vibecodear.credentials

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.vibecodear.database.ProjectEntity
import com.vibecodear.database.VibecodearDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import javax.crypto.KeyGenerator

@RunWith(RobolectricTestRunner::class)
class CredentialRepositoryTest {
    private lateinit var db: VibecodearDatabase
    private lateinit var repo: CredentialRepository
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @Before fun setUp() = runTest {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), VibecodearDatabase::class.java)
            .allowMainThreadQueries().build()
        db.projectDao().insert(ProjectEntity("p", "P", "", "WEB", "IDEA", "", "", "", emptyList(), false, 1, 1))
        repo = CredentialRepository(db.credentialDao(), db.auditDao(), SecretCipher { key }) { 5 }
    }

    @After fun tearDown() = db.close()

    @Test fun `value is stored encrypted and never in audit or info`() = runTest {
        val id = repo.save("p", null, "STRIPE_KEY", "Stripe", Environment.PRODUCTION, "sk_live_123")
        val raw = db.credentialDao().get(id)!!
        assertFalse(String(raw.encryptedValue, Charsets.ISO_8859_1).contains("sk_live_123"))
        assertFalse(raw.toString().contains("sk_live_123"))
        assertEquals("sk_live_123", repo.reveal(id))
        assertEquals(listOf("STRIPE_KEY"), repo.observe("p").first().map { it.name })
        assertTrue(db.auditDao().observe("p").first().none { it.message.contains("sk_live_123") })
    }

    @Test fun `invalid names and duplicates are rejected`() = runTest {
        assertTrue(runCatching { repo.save("p", null, "bad name", "", Environment.DEVELOPMENT, "x") }.exceptionOrNull() is CredentialException)
        repo.save("p", null, "API_KEY", "", Environment.DEVELOPMENT, "a")
        assertTrue(runCatching { repo.save("p", null, "API_KEY", "", Environment.DEVELOPMENT, "b") }.exceptionOrNull() is CredentialException)
        repo.save("p", null, "API_KEY", "", Environment.PRODUCTION, "c") // same name, other environment is fine
    }

    @Test fun `env file quotes unsafe values and only includes one environment`() = runTest {
        repo.save("p", null, "PLAIN", "", Environment.DEVELOPMENT, "abc-123")
        repo.save("p", null, "SPACED", "", Environment.DEVELOPMENT, "a b\"c\nd")
        repo.save("p", null, "PROD_ONLY", "", Environment.PRODUCTION, "zzz")
        val env = repo.envFile("p", Environment.DEVELOPMENT)
        assertTrue(env.lines().contains("PLAIN=abc-123"))
        assertTrue(env.lines().contains("SPACED=\"a b\\\"c\\nd\""))
        assertFalse(env.contains("PROD_ONLY"))
    }
}

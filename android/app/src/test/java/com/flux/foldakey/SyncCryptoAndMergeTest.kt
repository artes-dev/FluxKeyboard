package com.flux.foldakey

import com.flux.foldakey.data.DefaultPresets
import com.flux.foldakey.data.SetupRepository
import com.flux.foldakey.model.SyncBundle
import com.flux.foldakey.sync.SyncCrypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncCryptoAndMergeTest {

    @Test
    fun `derives valid Cloudflare workspace credentials and round-trips AES-GCM encryption`() {
        val key = SyncCrypto.generateSyncKey()
        assertTrue(key.startsWith("flux-"))

        val creds1 = SyncCrypto.deriveCredentials(key)
        val creds2 = SyncCrypto.deriveCredentials(key)
        assertEquals(creds1.workspaceId, creds2.workspaceId)
        assertEquals(creds1.authToken, creds2.authToken)
        assertTrue(Regex("^[a-f0-9]{32}$").matches(creds1.workspaceId))

        val secretPayload = """{"activeSetupId":"setup-radial-pro","setups":[]}"""
        val envelope = SyncCrypto.encrypt(secretPayload, creds1.encryptionKey)
        assertNotEquals(secretPayload, envelope.ciphertext)
        val decrypted = SyncCrypto.decrypt(envelope, creds2.encryptionKey)
        assertEquals(secretPayload, decrypted)
    }

    @Test
    fun `smartMergeBundles preserves newest setup per ID and unites personal dictionary`() {
        val baseSetups = DefaultPresets.createDefaultSetups()
        val s1Old = baseSetups[0].copy(name = "Old Local", updatedAt = 1000L)
        val s1New = baseSetups[0].copy(name = "New Remote", updatedAt = 2000L)
        val s2LocalOnly = baseSetups[1].copy(name = "Local Only", updatedAt = 1500L)
        val s3RemoteOnly = baseSetups[2].copy(name = "Remote Only", updatedAt = 1800L)

        val local = SyncBundle(
            exportedAt = 1900L,
            activeSetupId = s2LocalOnly.id,
            setups = listOf(s1Old, s2LocalOnly),
            personalDictionary = mapOf("foldakey" to 200, "shared" to 50),
        )
        val remote = SyncBundle(
            exportedAt = 2100L,
            activeSetupId = s1New.id,
            setups = listOf(s1New, s3RemoteOnly),
            personalDictionary = mapOf("cloudflare" to 300, "shared" to 120),
        )

        val merged = SetupRepository.smartMergeBundles(local, remote)
        assertEquals(3, merged.setups.size)
        assertEquals("New Remote", merged.setups.first { it.id == s1Old.id }.name)
        assertEquals(s1New.id, merged.activeSetupId)
        assertEquals(200, merged.personalDictionary["foldakey"])
        assertEquals(300, merged.personalDictionary["cloudflare"])
        assertEquals(120, merged.personalDictionary["shared"])
    }
}

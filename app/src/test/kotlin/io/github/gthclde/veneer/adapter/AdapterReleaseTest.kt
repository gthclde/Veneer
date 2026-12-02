package io.github.gthclde.veneer.adapter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

class AdapterReleaseTest {
    private val keys = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    private val publicKey = Base64.getEncoder().encodeToString(keys.public.encoded)
    private val script = "console.log('adapter');".toByteArray()

    private fun manifest(protocol: Int = ADAPTER_PROTOCOL, version: Long = 1905, sha: String = AdapterRelease.sha256(script)) =
        """{"protocol":$protocol,"version":$version,"content":"$sha"}""".toByteArray()

    private fun sign(bytes: ByteArray): ByteArray =
        Signature.getInstance("SHA256withECDSA").run { initSign(keys.private); update(bytes); sign() }

    private fun check(manifest: ByteArray, signature: ByteArray = sign(manifest), content: ByteArray? = script, bundled: Long = 1900, atLeast: Long = 0) =
        AdapterRelease.check(manifest, signature, content, bundled, atLeast, publicKey)

    @Test fun aSignedNewerAdapterIsAccepted() {
        val result = check(manifest())
        assertEquals(AdapterRelease.Result.Accepted(AdapterManifest(ADAPTER_PROTOCOL, 1905, AdapterRelease.sha256(script))), result)
    }

    @Test fun aChangedManifestFailsTheSignature() {
        val signed = manifest()
        val changed = manifest(version = 1999)
        assertEquals(AdapterRelease.Result.Rejected("signature invalid"), check(changed, sign(signed)))
    }

    @Test fun anotherKeyIsRejected() {
        val other = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val bytes = manifest()
        val foreign = Signature.getInstance("SHA256withECDSA").run { initSign(other.private); update(bytes); sign() }
        assertEquals(AdapterRelease.Result.Rejected("signature invalid"), check(bytes, foreign))
    }

    @Test fun aChangedScriptIsRejected() {
        val result = check(manifest(), content = "console.log('evil');".toByteArray())
        assertEquals(AdapterRelease.Result.Rejected("page script does not match the manifest"), result)
    }

    @Test fun anotherProtocolIsRejected() {
        assertTrue(check(manifest(protocol = ADAPTER_PROTOCOL + 1)) is AdapterRelease.Result.Rejected)
    }

    @Test fun notNewerThanTheBuiltInOneIsRejected() {
        assertTrue(check(manifest(version = 1900), bundled = 1900) is AdapterRelease.Result.Rejected)
    }

    @Test fun olderThanTheStoredDownloadIsRejected() {
        assertTrue(check(manifest(version = 1905), atLeast = 1906) is AdapterRelease.Result.Rejected)
        assertTrue(check(manifest(version = 1906), atLeast = 1906) is AdapterRelease.Result.Accepted)
    }

    @Test fun theManifestAloneCanBeChecked() {
        assertTrue(check(manifest(), content = null) is AdapterRelease.Result.Accepted)
    }

    @Test fun brokenInputIsRejectedNotThrown() {
        assertFalse(AdapterRelease.verifySignature(byteArrayOf(1, 2), byteArrayOf(3), publicKey))
        assertEquals(null, AdapterRelease.parse("not json".toByteArray()))
        assertFalse(AdapterRelease.verifySignature(manifest(), sign(manifest()), "not a key"))
    }

    @Test fun theBuiltInKeyIsReadable() {
        // A broken constant would reject every update silently.
        assertFalse(AdapterRelease.verifySignature(manifest(), sign(manifest())))
        java.security.KeyFactory.getInstance("EC").generatePublic(java.security.spec.X509EncodedKeySpec(Base64.getDecoder().decode(AdapterRelease.PUBLIC_KEY)))
    }
}

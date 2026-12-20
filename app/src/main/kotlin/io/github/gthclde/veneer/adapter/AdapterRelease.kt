package io.github.gthclde.veneer.adapter

import io.github.gthclde.veneer.web.YtJson
import io.github.gthclde.veneer.web.get
import io.github.gthclde.veneer.web.long
import io.github.gthclde.veneer.web.string
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/**
 * What the app and the adapter's page script (content.js) agree on: the messages and commands
 * between them. Raise it whenever a change to content.js needs a matching change in the app;
 * apps with another protocol then ignore that adapter (CI reads this line).
 */
const val ADAPTER_PROTOCOL = 1

/** The description of a published adapter: `veneer-adapter.json`. */
data class AdapterManifest(val protocol: Int, val version: Long, val contentSha256: String)

/**
 * Checks of a downloaded adapter (brainstorm Q12). The manifest is signed with the adapter
 * signing key (ECDSA P-256 with SHA-256; the private key is a GitHub secret, separate from the
 * APK signing key); the manifest names the page script's SHA-256.
 */
object AdapterRelease {
    /** The adapter signing key's public half (X.509 DER, Base64). */
    const val PUBLIC_KEY = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEeBHVh+YnDaqNvuglzQ+P2SqAOq/1ZRnwb8svIm/UnS602lP0nIzxXBh3CLOyX4dBrfl1+tUFxeaqf84eUon8uA=="

    sealed interface Result {
        data class Accepted(val manifest: AdapterManifest) : Result
        data class Rejected(val reason: String) : Result

        /** Properly signed, but not newer than what the app already has: nothing to do. */
        data class NotNewer(val manifest: AdapterManifest, val reason: String) : Result
    }

    fun verifySignature(manifest: ByteArray, signature: ByteArray, publicKey: String = PUBLIC_KEY): Boolean = runCatching {
        val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(publicKey)))
        Signature.getInstance("SHA256withECDSA").run {
            initVerify(key)
            update(manifest)
            verify(signature)
        }
    }.getOrDefault(false)

    fun parse(manifest: ByteArray): AdapterManifest? = runCatching {
        val json = YtJson.parser.parseToJsonElement(manifest.decodeToString())
        AdapterManifest(
            protocol = json["protocol"].long?.toInt() ?: return null,
            version = json["version"].long ?: return null,
            contentSha256 = json["content"].string?.lowercase() ?: return null,
        )
    }.getOrNull()

    fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /**
     * Whether a downloaded or stored adapter may be used: signed with the adapter key, for this
     * app's protocol, newer than the one built into the app and not older than [atLeast] (no
     * going back to an older download), and its page script is the one the manifest names.
     * [content] may be null to check the manifest alone (before downloading the script).
     */
    fun check(
        manifest: ByteArray,
        signature: ByteArray,
        content: ByteArray?,
        bundledVersion: Long,
        atLeast: Long = 0,
        publicKey: String = PUBLIC_KEY,
    ): Result {
        if (!verifySignature(manifest, signature, publicKey)) return Result.Rejected("signature invalid")
        val parsed = parse(manifest) ?: return Result.Rejected("manifest not understood")
        if (parsed.protocol != ADAPTER_PROTOCOL) return Result.Rejected("protocol ${parsed.protocol}, app has $ADAPTER_PROTOCOL")
        if (parsed.version <= bundledVersion) return Result.NotNewer(parsed, "version ${parsed.version} is not newer than the built-in $bundledVersion")
        if (parsed.version < atLeast) return Result.NotNewer(parsed, "version ${parsed.version} is older than $atLeast")
        if (content != null && sha256(content) != parsed.contentSha256) return Result.Rejected("page script does not match the manifest")
        return Result.Accepted(parsed)
    }
}

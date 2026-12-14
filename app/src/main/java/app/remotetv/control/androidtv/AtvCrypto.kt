package app.remotetv.control.androidtv

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import app.remotetv.control.Net
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.Principal
import java.security.PrivateKey
import java.security.interfaces.RSAPublicKey
import java.security.cert.X509Certificate
import java.util.Calendar
import java.util.Date
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509KeyManager
import javax.security.auth.x500.X500Principal

/** The phone's TLS identity toward Android TVs, kept in the Android Keystore. */
object AtvIdentity {
    // v1 keys lacked the raw-RSA (decrypt / no padding) permission Conscrypt needs to sign
    // the TLS client handshake, so they are replaced.
    private const val ALIAS = "atvremote-client-v2"
    private const val OLD_ALIAS = "atvremote-client"

    private val keyStore: KeyStore by lazy { KeyStore.getInstance("AndroidKeyStore").apply { load(null) } }

    private fun ensureKey() {
        if (keyStore.containsAlias(ALIAS)) return
        if (keyStore.containsAlias(OLD_ALIAS)) keyStore.deleteEntry(OLD_ALIAS)
        val notAfter = Calendar.getInstance().apply { add(Calendar.YEAR, 20) }.time
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(2048)
            .setDigests(
                KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA1, KeyProperties.DIGEST_SHA256,
                KeyProperties.DIGEST_SHA384, KeyProperties.DIGEST_SHA512,
            )
            // PKCS#1 for TLS 1.2, PSS for TLS 1.3.
            .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1, KeyProperties.SIGNATURE_PADDING_RSA_PSS)
            // Conscrypt signs TLS handshakes with a raw RSA private-key operation (Cipher, no padding).
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE, KeyProperties.ENCRYPTION_PADDING_RSA_PKCS1)
            .setRandomizedEncryptionRequired(false)
            .setCertificateSubject(X500Principal("CN=atvremote"))
            .setCertificateSerialNumber(BigInteger.valueOf(System.currentTimeMillis()))
            .setCertificateNotBefore(Date(System.currentTimeMillis() - 86_400_000L))
            .setCertificateNotAfter(notAfter)
            .build()
        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore").apply {
            initialize(spec)
            generateKeyPair()
        }
    }

    val certificate: X509Certificate
        get() {
            ensureKey()
            return keyStore.getCertificate(ALIAS) as X509Certificate
        }

    private val keyManager = object : X509KeyManager {
        override fun chooseClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?) = ALIAS
        override fun getCertificateChain(alias: String?): Array<X509Certificate> = arrayOf(certificate)
        override fun getPrivateKey(alias: String?): PrivateKey {
            ensureKey()
            return keyStore.getKey(ALIAS, null) as PrivateKey
        }
        override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?) = arrayOf(ALIAS)
        override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?) = null
        override fun chooseServerAlias(keyType: String?, issuers: Array<out Principal>?, socket: Socket?) = null
    }

    /** Opens a TLS socket presenting our client certificate. Blocking: call on Dispatchers.IO. */
    fun openSocket(host: String, port: Int, timeoutMs: Int = 5_000): SSLSocket {
        ensureKey()
        val ctx = SSLContext.getInstance("TLS").apply { init(arrayOf(keyManager), arrayOf(Net.lanTrustManager), null) }
        val raw = Socket().apply { connect(InetSocketAddress(host, port), timeoutMs) }
        val ssl = ctx.socketFactory.createSocket(raw, host, port, true) as SSLSocket
        ssl.soTimeout = timeoutMs
        ssl.startHandshake()
        return ssl
    }
}

object PairingSecret {
    /**
     * The polo pairing secret: SHA-256 over client modulus, client exponent, server modulus,
     * server exponent (unsigned big-endian) and the last 4 hex digits of the code on screen.
     * The first 2 hex digits of the code must equal the hash's first byte, which lets us
     * reject a mistyped code before sending it. Returns null for a wrong code.
     */
    fun compute(client: RSAPublicKey, server: RSAPublicKey, code: String): ByteArray? =
        compute(client.modulus, client.publicExponent, server.modulus, server.publicExponent, code)

    fun compute(clientMod: BigInteger, clientExp: BigInteger, serverMod: BigInteger, serverExp: BigInteger, code: String): ByteArray? {
        val pin = code.trim().uppercase()
        if (!isWellFormed(pin)) return null
        val md = MessageDigest.getInstance("SHA-256")
        listOf(clientMod, clientExp, serverMod, serverExp).forEach { md.update(unsigned(it)) }
        md.update(hex(pin.substring(2)))
        val hash = md.digest()
        return if ((hash[0].toInt() and 0xFF) == pin.substring(0, 2).toInt(16)) hash else null
    }

    fun isWellFormed(code: String) = code.length == 6 && code.all { it in '0'..'9' || it in 'A'..'F' || it in 'a'..'f' }

    internal fun unsigned(n: BigInteger): ByteArray {
        val b = n.toByteArray()
        return if (b.size > 1 && b[0] == 0.toByte()) b.copyOfRange(1, b.size) else b
    }

    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}

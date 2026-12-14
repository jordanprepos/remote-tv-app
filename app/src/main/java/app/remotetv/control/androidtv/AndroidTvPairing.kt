package app.remotetv.control.androidtv

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.security.interfaces.RSAPublicKey
import javax.net.ssl.SSLSocket

class WrongCodeException : IOException("That code doesn't match the one on the TV")

/**
 * Android TV Remote v2 pairing ("polo") on TLS port 6467.
 *
 * [start] runs the handshake up to the point where the TV shows a 6-character code;
 * [finish] sends the secret derived from that code. Afterwards the TV trusts our client
 * certificate and [AndroidTvController] can connect to port 6466.
 */
class AndroidTvPairing(private val host: String, private val clientName: String) {
    private var socket: SSLSocket? = null

    suspend fun start() = withContext(Dispatchers.IO) {
        close()
        val s = AtvIdentity.openSocket(host, PORT, timeoutMs = 8_000)
        socket = s
        send(outer { message(10) { string(1, "atvremote"); string(2, clientName) } })
        expect(11)
        send(outer { message(20) { message(1) { int(1, ENCODING_HEX); int(2, 6) }; int(3, ROLE_INPUT) } })
        expect(20)
        send(outer { message(30) { message(1) { int(1, ENCODING_HEX); int(2, 6) }; int(2, ROLE_INPUT) } })
        expect(31)
        // The TV now shows the code; the user may take a while to type it.
        s.soTimeout = 0
    }

    suspend fun finish(code: String) = withContext(Dispatchers.IO) {
        val s = socket ?: throw IOException("Pairing isn't running")
        val server = s.session.peerCertificates.first().publicKey as RSAPublicKey
        val client = AtvIdentity.certificate.publicKey as RSAPublicKey
        val secret = PairingSecret.compute(client, server, code) ?: throw WrongCodeException()
        s.soTimeout = 10_000
        send(outer { message(40) { bytes(1, secret) } })
        expect(41)
        close()
    }

    fun close() {
        runCatching { socket?.close() }
        socket = null
    }

    private fun outer(body: ProtoWriter.() -> Unit) =
        ProtoWriter().int(1, PROTOCOL_VERSION).int(2, STATUS_OK).apply(body).toByteArray()

    private fun send(bytes: ByteArray) {
        val s = socket ?: throw IOException("Pairing isn't running")
        writeFrame(s.outputStream, bytes)
    }

    private fun expect(field: Int): ProtoMessage {
        val s = socket ?: throw IOException("Pairing isn't running")
        val msg = ProtoMessage.parse(readFrame(s.inputStream))
        val status = msg.long(2)?.toInt() ?: STATUS_OK
        if (status == STATUS_BAD_SECRET) throw WrongCodeException()
        if (status != STATUS_OK) throw IOException("TV refused pairing (status $status)")
        if (!msg.has(field)) throw IOException("Unexpected pairing reply from the TV")
        return msg
    }

    companion object {
        const val PORT = 6467
        private const val PROTOCOL_VERSION = 2
        private const val STATUS_OK = 200
        private const val STATUS_BAD_SECRET = 402
        private const val ENCODING_HEX = 3
        private const val ROLE_INPUT = 1
    }
}

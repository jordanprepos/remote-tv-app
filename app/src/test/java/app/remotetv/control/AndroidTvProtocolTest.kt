package app.remotetv.control

import app.remotetv.control.androidtv.PairingSecret
import app.remotetv.control.androidtv.ProtoMessage
import app.remotetv.control.androidtv.ProtoWriter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger

class AndroidTvProtocolTest {
    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    @Test fun pairingSecretMatchesReferenceImplementation() {
        // Expected digest computed with Python's hashlib the same way androidtvremote2 does.
        val secret = PairingSecret.compute(
            BigInteger("DEADBEEFCAFE", 16), BigInteger.valueOf(65537),
            BigInteger("A5A5A5A5F00D", 16), BigInteger.valueOf(65537),
            "D41234",
        )
        assertArrayEquals(hex("d42251daf51e77974fb4650d9a19bedda4026b0dbcf9bc9adc4b44d53c3a2044"), secret)
        // lower-case input is accepted too
        assertArrayEquals(secret, PairingSecret.compute(
            BigInteger("DEADBEEFCAFE", 16), BigInteger.valueOf(65537),
            BigInteger("A5A5A5A5F00D", 16), BigInteger.valueOf(65537), "d41234"))
    }

    @Test fun mistypedCodeIsRejectedLocally() {
        val e = BigInteger.valueOf(65537)
        assertNull(PairingSecret.compute(BigInteger("DEADBEEFCAFE", 16), e, BigInteger("A5A5A5A5F00D", 16), e, "D51234"))
        assertNull(PairingSecret.compute(BigInteger.TEN, e, BigInteger.TEN, e, "12345"))
        assertNull(PairingSecret.compute(BigInteger.TEN, e, BigInteger.TEN, e, "12345G"))
    }

    @Test fun keyInjectEncodesLikeProtoc() {
        // RemoteMessage { remote_key_inject { key_code: KEYCODE_DPAD_UP (19) direction: SHORT (3) } }
        val bytes = ProtoWriter().message(10) { int(1, 19); int(2, 3) }.toByteArray()
        assertArrayEquals(hex("520408131003"), bytes)
    }

    @Test fun pairingRequestEncodesLikeProtoc() {
        // PairingMessage { protocol_version: 2 status: 200 pairing_request { service_name: "atvremote" client_name: "R" } }
        val bytes = ProtoWriter().int(1, 2).int(2, 200).message(10) { string(1, "atvremote"); string(2, "R") }.toByteArray()
        assertArrayEquals(hex("080210c801520e0a0961747672656d6f74651201" + "52"), bytes)
    }

    @Test fun parsesNestedPingRequest() {
        val raw = ProtoWriter().message(8) { int(1, 300); int(2, 7) }.toByteArray()
        val msg = ProtoMessage.parse(raw)
        assertTrue(msg.has(8))
        assertEquals(300L, msg.message(8)!!.long(1))
        assertEquals(7L, msg.message(8)!!.long(2))
    }
}

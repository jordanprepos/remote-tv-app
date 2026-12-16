package app.remotetv.ir

/** One IR transmission: carrier frequency plus alternating on/off durations in microseconds. */
class IrSignal(val frequencyHz: Int, val pattern: IntArray) {
    val durationUs: Int get() = pattern.sum()
}

enum class IrProtocol { NEC, NEC_EXT, SAMSUNG32, SIRC12, SIRC15, RCA }

/** An IR code as listed in Flipper-IRDB: protocol, device address and command. */
data class IrCode(val protocol: IrProtocol, val address: Int, val command: Int)

/**
 * Encodes protocol codes into raw pulse patterns for ConsumerIrManager.transmit().
 * Timings follow the published protocol specs (same as Flipper Zero / IRremote).
 */
object IrEncoder {
    fun encode(code: IrCode): IrSignal = when (code.protocol) {
        IrProtocol.NEC -> pulseDistance(9000, 4500, code.address, code.address.inv(), code.command)
        // Extended NEC: a 16-bit address (low byte first) instead of address + inverted address.
        IrProtocol.NEC_EXT -> pulseDistance(9000, 4500, code.address, code.address shr 8, code.command)
        // Samsung32 repeats the address byte instead of inverting it, and uses a 4.5 ms leader.
        IrProtocol.SAMSUNG32 -> pulseDistance(4500, 4500, code.address, code.address, code.command)
        IrProtocol.SIRC12 -> sirc(code.command, code.address, addressBits = 5)
        IrProtocol.SIRC15 -> sirc(code.command, code.address, addressBits = 8)
        IrProtocol.RCA -> rca(code.address, code.command)
    }

    private const val BIT_MARK = 560
    private const val ZERO_SPACE = 560
    private const val ONE_SPACE = 1690

    /** NEC-family frame: leader, 4 bytes LSB-first (a, a2, cmd, ~cmd), stop bit. */
    private fun pulseDistance(leadMark: Int, leadSpace: Int, a: Int, a2: Int, cmd: Int): IrSignal {
        val p = ArrayList<Int>(68)
        p += leadMark; p += leadSpace
        for (byte in intArrayOf(a and 0xFF, a2 and 0xFF, cmd and 0xFF, cmd.inv() and 0xFF)) {
            for (bit in 0 until 8) {
                p += BIT_MARK
                p += if ((byte shr bit) and 1 == 1) ONE_SPACE else ZERO_SPACE
            }
        }
        p += BIT_MARK
        // Trailing gap so back-to-back presses stay distinct.
        p += 40_000
        return IrSignal(38_000, p.toIntArray())
    }

    /**
     * Sony SIRC: 2.4 ms header, then 7 command bits and 5 or 8 address bits LSB-first,
     * 1 = 1.2 ms mark, 0 = 0.6 ms mark, 0.6 ms spaces, 40 kHz. Each frame starts every 45 ms
     * and Sony TVs only react after seeing it at least three times.
     */
    private fun sirc(command: Int, address: Int, addressBits: Int): IrSignal {
        val frame = ArrayList<Int>()
        frame += 2400; frame += 600
        val bits = (command and 0x7F) or ((address and ((1 shl addressBits) - 1)) shl 7)
        val total = 7 + addressBits
        for (i in 0 until total) {
            frame += if ((bits shr i) and 1 == 1) 1200 else 600
            frame += 600
        }
        // Stretch the last space so each frame lasts 45 ms.
        val used = frame.sum()
        frame[frame.lastIndex] += (45_000 - used).coerceAtLeast(600)
        val p = ArrayList<Int>(frame.size * 3)
        repeat(3) { p += frame }
        return IrSignal(40_000, p.toIntArray())
    }

    /**
     * RCA (used by TCL's non-Roku TVs): 4 ms mark + 4 ms space header, then 24 bits: 4-bit address,
     * 8-bit command, inverted address, inverted command, then a stop mark. Each bit is a 0.5 ms mark
     * followed by a 1 ms space (0) or 2 ms space (1).
     *
     * Bit order and carrier follow Flipper Zero, which the Flipper-IRDB codes were captured and
     * checked with: least significant bit first, 38 kHz. (The original RCA spec says MSB first at
     * 56 kHz; Flipper-IRDB command values are those bytes bit-reversed, e.g. TCL's "1" is 0x8C.)
     */
    private fun rca(address: Int, command: Int): IrSignal {
        val a = address and 0xF
        val c = command and 0xFF
        val bits = a or (c shl 4) or ((a.inv() and 0xF) shl 12) or ((c.inv() and 0xFF) shl 16)
        val p = ArrayList<Int>(2 + 24 * 2 + 2)
        p += 4000; p += 4000
        for (i in 0 until 24) {
            p += 500
            p += if ((bits shr i) and 1 == 1) 2000 else 1000
        }
        p += 500
        p += 8000 // gap before any following frame
        return IrSignal(38_000, p.toIntArray())
    }
}

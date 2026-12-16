package app.remotetv.ir

import app.remotetv.data.Brand
import app.remotetv.data.RemoteKey
import app.remotetv.data.RemoteKey.*
import app.remotetv.ir.IrProtocol.*

/**
 * IR code sets per brand. Values come from Flipper-IRDB
 * (https://github.com/Lucaslhm/Flipper-IRDB):
 *  - Samsung: TVs/Samsung/Samsung_BN59-01315J.ir (Samsung32, address 0x07)
 *  - LG:      TVs/LG/LG_AKB75375608.ir (NEC, address 0x04)
 *  - Sony:    TVs/Sony/Sony_Bravia_KD-55XF80xx-49XF80xx-43XF80xx.ir (SIRC address 1, SIRC15 for media keys)
 *  - TCL:     TVs/TCL/TCL_65C635K.ir (RCA, address 0xF). TCL's Google TV / Android TV and older
 *             non-Roku models; the same codes appear in TCL_40S615, TCL_43S446 and TCL_LED49D2930.
 *  - TCL Roku TV: TVs/TCL/TCL_Roku_TV_55S405.ir and TCL_50S423.ir (NECext, address 0xC7EA, the
 *             standard Roku remote codes)
 * These are each brand's standard TV code sets and work on most models from the last ~15 years.
 */
object IrCodes {
    fun forBrand(brand: Brand): Map<RemoteKey, IrCode> = when (brand) {
        Brand.SAMSUNG -> samsung
        Brand.LG -> lg
        Brand.SONY -> sony
        Brand.TCL -> tcl
        Brand.TCL_ROKU -> tclRoku
        else -> emptyMap()
    }

    private fun table(protocol: IrProtocol, address: Int, vararg pairs: Pair<RemoteKey, Int>) =
        pairs.associate { (k, cmd) -> k to IrCode(protocol, address, cmd) }

    private val samsung = table(
        SAMSUNG32, 0x07,
        POWER to 0x02, // toggle, from Samsung_TV_Full.ir; some newer remotes send 0xE6 instead
        VOL_UP to 0x07, VOL_DOWN to 0x0B, MUTE to 0x0F,
        CH_UP to 0x12, CH_DOWN to 0x10,
        UP to 0x60, DOWN to 0x61, LEFT to 0x65, RIGHT to 0x62, OK to 0x68,
        BACK to 0x58, HOME to 0x79, MENU to 0x1A, INPUT to 0x01,
        PLAY to 0x47, PAUSE to 0x4A, REWIND to 0x45, FAST_FORWARD to 0x48,
        DIGIT_1 to 0x04, DIGIT_2 to 0x05, DIGIT_3 to 0x06, DIGIT_4 to 0x08, DIGIT_5 to 0x09,
        DIGIT_6 to 0x0A, DIGIT_7 to 0x0C, DIGIT_8 to 0x0D, DIGIT_9 to 0x0E, DIGIT_0 to 0x11,
    )

    private val lg = table(
        NEC, 0x04,
        POWER to 0x08,
        VOL_UP to 0x02, VOL_DOWN to 0x03, MUTE to 0x09,
        CH_UP to 0x00, CH_DOWN to 0x01,
        UP to 0x40, DOWN to 0x41, LEFT to 0x07, RIGHT to 0x06, OK to 0x44,
        BACK to 0x28, HOME to 0x7C, MENU to 0x43, INPUT to 0x0B,
        PLAY to 0xB0, PAUSE to 0xBA, REWIND to 0x8F, FAST_FORWARD to 0x8E,
        DIGIT_0 to 0x10, DIGIT_1 to 0x11, DIGIT_2 to 0x12, DIGIT_3 to 0x13, DIGIT_4 to 0x14,
        DIGIT_5 to 0x15, DIGIT_6 to 0x16, DIGIT_7 to 0x17, DIGIT_8 to 0x18, DIGIT_9 to 0x19,
    )

    private val sony = table(
        SIRC12, 0x01,
        POWER to 0x15,
        VOL_UP to 0x12, VOL_DOWN to 0x13, MUTE to 0x14,
        CH_UP to 0x10, CH_DOWN to 0x11,
        UP to 0x74, DOWN to 0x75, LEFT to 0x34, RIGHT to 0x33, OK to 0x65,
        HOME to 0x60, INPUT to 0x25,
        DIGIT_1 to 0x00, DIGIT_2 to 0x01, DIGIT_3 to 0x02, DIGIT_4 to 0x03, DIGIT_5 to 0x04,
        DIGIT_6 to 0x05, DIGIT_7 to 0x06, DIGIT_8 to 0x07, DIGIT_9 to 0x08, DIGIT_0 to 0x09,
    ) + table(
        SIRC15, 0x97,
        BACK to 0x23, PLAY to 0x1A, PAUSE to 0x19, REWIND to 0x1B, FAST_FORWARD to 0x1C,
    ) + table(
        SIRC15, 0xC4,
        MENU to 0x4B, // "Action menu"
    )

    private val tcl = table(
        RCA, 0x0F,
        POWER to 0x54,
        VOL_UP to 0xF4, VOL_DOWN to 0x74, MUTE to 0xFC,
        CH_UP to 0xB4, CH_DOWN to 0x34,
        UP to 0x9A, DOWN to 0x1A, LEFT to 0x6A, RIGHT to 0xEA, OK to 0x2F,
        BACK to 0xE4, HOME to 0x10, MENU to 0x37, INPUT to 0xC5,
        PLAY to 0xA8, PAUSE to 0x98, REWIND to 0xB8, FAST_FORWARD to 0x38,
        DIGIT_0 to 0x0C, DIGIT_1 to 0x8C, DIGIT_2 to 0x4C, DIGIT_3 to 0xCC, DIGIT_4 to 0x2C,
        DIGIT_5 to 0xAC, DIGIT_6 to 0x6C, DIGIT_7 to 0xEC, DIGIT_8 to 0x1C, DIGIT_9 to 0x9C,
    )

    // Roku remotes have no number, channel or input keys; Play and Pause share one key.
    private val tclRoku = table(
        NEC_EXT, 0xC7EA,
        POWER to 0x17,
        VOL_UP to 0x0F, VOL_DOWN to 0x10, MUTE to 0x20,
        UP to 0x19, DOWN to 0x33, LEFT to 0x1E, RIGHT to 0x2D, OK to 0x2A,
        BACK to 0x66, HOME to 0x03, MENU to 0x61, // the * (options) key
        PLAY to 0x4C, PAUSE to 0x4C, REWIND to 0x34, FAST_FORWARD to 0x55,
    )
}

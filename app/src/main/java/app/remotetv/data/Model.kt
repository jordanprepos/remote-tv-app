package app.remotetv.data

/** Every button on the remote screen, independent of how it reaches the TV. */
enum class RemoteKey(val label: String) {
    POWER("Power"),
    UP("Up"), DOWN("Down"), LEFT("Left"), RIGHT("Right"), OK("OK"),
    BACK("Back"), HOME("Home"), MENU("Menu"),
    VOL_UP("Volume up"), VOL_DOWN("Volume down"), MUTE("Mute"),
    CH_UP("Channel up"), CH_DOWN("Channel down"),
    INPUT("Input"),
    PLAY("Play"), PAUSE("Pause"), REWIND("Rewind"), FAST_FORWARD("Fast forward"),
    DIGIT_0("0"), DIGIT_1("1"), DIGIT_2("2"), DIGIT_3("3"), DIGIT_4("4"),
    DIGIT_5("5"), DIGIT_6("6"), DIGIT_7("7"), DIGIT_8("8"), DIGIT_9("9");

    companion object {
        fun digit(n: Int): RemoteKey = entries[DIGIT_0.ordinal + n]
    }
}

/** How the phone talks to the TV. */
enum class Link { WIFI, INFRARED }

enum class Brand(val title: String, val wifi: Boolean, val infrared: Boolean) {
    SAMSUNG("Samsung", wifi = true, infrared = true),
    LG("LG", wifi = true, infrared = true),
    ROKU("Roku", wifi = true, infrared = false),
    ANDROID_TV("Android TV / Google TV", wifi = true, infrared = false),
    SONY("Sony", wifi = false, infrared = true),
    // Over Wi-Fi, TCL's Google TVs are Android TVs and TCL Roku TVs are Rokus.
    TCL("TCL", wifi = false, infrared = true),
    TCL_ROKU("TCL Roku TV", wifi = false, infrared = true),
}

/**
 * A TV the user has paired or added.
 *
 * @param host IP address for Wi-Fi TVs, empty for infrared.
 * @param credential what the TV handed back on pairing (Samsung token, LG client-key,
 *   or "paired" for Android TV, whose credential is the phone's client certificate).
 */
data class TvDevice(
    val id: String,
    val name: String,
    val brand: Brand,
    val link: Link,
    val host: String = "",
    val credential: String? = null,
) {
    val needsPinPairing: Boolean get() = link == Link.WIFI && brand == Brand.ANDROID_TV && credential == null

    companion object {
        fun wifiId(brand: Brand, host: String) = "wifi:${brand.name}:$host"
        fun irId(brand: Brand) = "ir:${brand.name}"
    }
}

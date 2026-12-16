# TV Remote (Android)

An Android remote for smart TVs, built from the "TV Remote" design canvas. It controls TVs over Wi‑Fi (Samsung, LG, Roku, Android TV / Google TV) or through the phone's infrared blaster (Samsung, LG, Sony, TCL, TCL Roku TV).

Kotlin + Jetpack Compose, minSdk 26, targetSdk 36.

## Build and run

```bash
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
./gradlew :app:assembleDebug        # APK in app/build/outputs/apk/debug/
./gradlew :app:installDebug         # install on a connected phone or emulator
./gradlew :app:testDebugUnitTest    # IR encoder + Android TV protocol tests
```

Or open the folder in Android Studio.

## How pairing works

| TV | Link | First-time pairing | What gets saved |
|---|---|---|---|
| Samsung (Tizen, 2016+) | WebSocket `wss://TV:8002` (falls back to `ws://TV:8001`) | TV shows **Allow** | token |
| LG (webOS) | WebSocket `wss://TV:3001` (falls back to `ws://TV:3000`) | TV shows **Accept** | client-key |
| Roku | HTTP ECP `http://TV:8060` | none | – |
| Android TV / Google TV | Android TV Remote v2, TLS `6467` (pairing) / `6466` (control) | type the **6-character code** the TV shows | the phone's client certificate (Android Keystore) |
| Infrared | `ConsumerIrManager` | none, point the phone at the TV | brand |

TVs are found with SSDP (Roku, Samsung, LG) and mDNS `_androidtvremote2._tcp` (Android TV). If discovery misses a TV, use **Pair with a code from the TV** to add it by IP address.

Routers sometimes give a TV a new IP address. If a saved Wi‑Fi TV doesn't answer, the app scans for about 3 seconds for a TV with the same brand and name. If exactly one turns up at a new address, the app moves the saved TV there and connects, keeping its pairing. Picking a moved TV from the scan list also reuses its pairing. If the name matches more than one TV, nothing is moved.

## Code map

- `app/src/main/java/app/remotetv/ui/`: Compose screens: `RemoteScreen`, `DevicesScreen`, keyboard and number pad (`Panels`), pairing sheets (`PairSheets`)
- `RemoteViewModel.kt`: app state, connection lifecycle (including finding a TV whose IP changed), ordered key queue, persistence
- `control/`: one `TvController` per protocol (`RokuController`, `SamsungController`, `LgController`, `androidtv/`)
- `ir/`: IR pulse encoder (NEC, extended NEC, Samsung32, Sony SIRC, RCA) and per-brand code tables
- `discovery/Discovery.kt`: SSDP and NSD scanning

## Known limits

- **Tested so far**: Roku control end to end against a mock ECP server (D-pad, touchpad, buttons, text, digits); Android TV discovery, code pairing and control connection against a real Google TV, with D-pad presses moving the selection on the TV, typing, backspace and Search in YouTube's search box, and reconnecting after the TV's IP address changed; IR pulse encoding against the well-known NEC/Samsung32/Roku hex values and Flipper Zero's RCA encoder; infrared control of a real TCL TV from a phone with an IR blaster. Samsung and LG control (Wi‑Fi and infrared) and Sony infrared are **not yet verified on hardware**.
- **Infrared** needs a phone with an IR blaster (many Xiaomi/Redmi/POCO, Honor, Huawei). Most phones, including Pixels and all iPhones, have none. The IR codes are each brand's standard TV set from [Flipper-IRDB](https://github.com/Lucaslhm/Flipper-IRDB). Some older or regional models use different codes. TCL has two sets: **TCL** (Google TV, Android TV and older non-Roku models, RCA format) and **TCL Roku TV** (Roku's NEC codes, so no number, channel or input keys). Over Wi‑Fi, add a TCL Google TV as Android TV / Google TV and a TCL Roku TV as Roku.
- **Power on over Wi‑Fi**: LG and many Samsung TVs drop off the network in standby, so Wi‑Fi can turn them off but not back on. Use IR or the TV's own remote for that.
- **Typing**: every Wi‑Fi TV needs a text field focused on the TV first, such as a search box. On Android TV, LG and Roku each key goes to the TV as you type, and the keyboard's **Search** key runs the search. Android TV text goes through the remote protocol's IME messages, because Google TV's keyboard ignores letter key presses. Samsung gets the whole text when you tap **Send**. IR can't type.
- **Local network traffic**: TV APIs use self-signed certificates, so the app accepts any certificate on these LAN connections (see `control/Net.kt`).

## Credits

- LG pairing manifest (`res/raw/lg_pairing.json`) from [lgtv2](https://github.com/hobbyquaker/lgtv2) (MIT).
- Android TV protocol details follow [androidtvremote2](https://github.com/tronikos/androidtvremote2) and [androidtv-remote](https://github.com/louis49/androidtv-remote).
- Fonts: Inter and Space Grotesk (SIL Open Font License).

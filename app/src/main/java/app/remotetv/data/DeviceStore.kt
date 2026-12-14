package app.remotetv.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Saves paired TVs (and their pairing credentials) in app-private SharedPreferences. */
class DeviceStore(context: Context) {
    private val prefs = context.getSharedPreferences("tvs", Context.MODE_PRIVATE)

    fun load(): List<TvDevice> {
        val raw = prefs.getString(KEY_DEVICES, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.getJSONObject(i)
                val brand = runCatching { Brand.valueOf(o.getString("brand")) }.getOrNull() ?: return@mapNotNull null
                val link = runCatching { Link.valueOf(o.getString("link")) }.getOrNull() ?: return@mapNotNull null
                TvDevice(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    brand = brand,
                    link = link,
                    host = o.optString("host"),
                    credential = if (o.has("credential")) o.getString("credential") else null,
                )
            }
        }.getOrDefault(emptyList())
    }

    fun save(devices: List<TvDevice>) {
        val arr = JSONArray()
        devices.forEach { d ->
            arr.put(JSONObject().apply {
                put("id", d.id)
                put("name", d.name)
                put("brand", d.brand.name)
                put("link", d.link.name)
                put("host", d.host)
                d.credential?.let { put("credential", it) }
            })
        }
        prefs.edit().putString(KEY_DEVICES, arr.toString()).apply()
    }

    var lastDeviceId: String?
        get() = prefs.getString(KEY_LAST, null)
        set(value) = prefs.edit().putString(KEY_LAST, value).apply()

    private companion object {
        const val KEY_DEVICES = "devices"
        const val KEY_LAST = "last"
    }
}

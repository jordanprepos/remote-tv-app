package app.remotetv.control

import android.annotation.SuppressLint
import okhttp3.OkHttpClient
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/**
 * TVs serve their local APIs with self-signed certificates that no CA can vouch for,
 * so the secure ports (Samsung 8002, LG 3001) are only reachable with a trust manager
 * that accepts them. This client is used for LAN TV addresses only, never for the internet.
 */
object Net {
    @SuppressLint("CustomX509TrustManager", "TrustAllX509TrustManager")
    val lanTrustManager = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .build()
    }

    /** For TV WebSockets on the LAN; pings keep idle sockets from being dropped. */
    val lanTls: OkHttpClient by lazy {
        val ssl = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf(lanTrustManager), SecureRandom())
        }
        http.newBuilder()
            .sslSocketFactory(ssl.socketFactory, lanTrustManager)
            .hostnameVerifier { _, _ -> true }
            .readTimeout(0, TimeUnit.SECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .build()
    }
}

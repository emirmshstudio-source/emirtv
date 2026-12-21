package com.example.emirtv.player.network

import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import okhttp3.OkHttpClient

/**
 * CloudStream uyarlaması: Geçersiz, süresi dolmuş veya kendinden imzalı (self-signed)
 * SSL sertifikalarına sahip üçüncü taraf video akış sunucuları için güvenli olmayan bağlantı toleransı.
 */
class SSLTrustManager : X509TrustManager {
    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
    override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()

    companion object {
        val trustAllManager = SSLTrustManager()

        val permissiveSslSocketFactory by lazy {
            val sslContext = SSLContext.getInstance("TLS")
            sslContext.init(null, arrayOf<TrustManager>(trustAllManager), SecureRandom())
            sslContext.socketFactory
        }

        val trustAllHostnameVerifier = HostnameVerifier { _, _ -> true }

        fun OkHttpClient.Builder.ignoreAllSSLErrors(): OkHttpClient.Builder {
            return sslSocketFactory(permissiveSslSocketFactory, trustAllManager)
                .hostnameVerifier(trustAllHostnameVerifier)
        }

        fun applyDefaultHttpsURLConnectionBypass() {
            try {
                HttpsURLConnection.setDefaultHostnameVerifier(trustAllHostnameVerifier)
                HttpsURLConnection.setDefaultSSLSocketFactory(permissiveSslSocketFactory)
            } catch (ignored: Exception) {}
        }
    }
}

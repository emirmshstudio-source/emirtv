package com.example.emirtv.player.network

import android.util.Log
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.dnsoverhttps.DnsOverHttps
import java.net.InetAddress
import java.util.concurrent.TimeUnit

/**
 * DNS-over-HTTPS (DoH) sağlayıcısı.
 * Türkiye'deki ISS (Türk Telekom, Superonline vb.) DNS sansürlerini ve engellemelerini aşmak için
 * Cloudflare (1.1.1.1) ve Google (8.8.8.8) DoH sunucularını kullanır.
 * Başarısız olması durumunda otomatik olarak sistem DNS'ine düşer.
 */
object DohDnsProvider {
    private const val TAG = "DohDnsProvider"

    private val bootstrapClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()
    }

    val cloudflareDoh: Dns by lazy {
        try {
            DnsOverHttps.Builder()
                .client(bootstrapClient)
                .url("https://cloudflare-dns.com/dns-query".toHttpUrl())
                .bootstrapDnsHosts(
                    listOf(
                        InetAddress.getByName("1.1.1.1"),
                        InetAddress.getByName("1.0.0.1")
                    )
                )
                .includeIPv6(false)
                .build()
        } catch (e: Throwable) {
            Log.w(TAG, "Cloudflare DoH hazırlanamadı: ${e.message}")
            Dns.SYSTEM
        }
    }

    val googleDoh: Dns by lazy {
        try {
            DnsOverHttps.Builder()
                .client(bootstrapClient)
                .url("https://dns.google/dns-query".toHttpUrl())
                .bootstrapDnsHosts(
                    listOf(
                        InetAddress.getByName("8.8.8.8"),
                        InetAddress.getByName("8.8.4.4")
                    )
                )
                .includeIPv6(false)
                .build()
        } catch (e: Throwable) {
            Log.w(TAG, "Google DoH hazırlanamadı: ${e.message}")
            Dns.SYSTEM
        }
    }

    val dohDns: Dns by lazy {
        ResilientDohDns(
            primary = cloudflareDoh,
            secondary = googleDoh,
            fallback = Dns.SYSTEM
        )
    }

    private class ResilientDohDns(
        private val primary: Dns,
        private val secondary: Dns,
        private val fallback: Dns
    ) : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            if (hostname.equals("localhost", ignoreCase = true) || isIpAddress(hostname)) {
                return fallback.lookup(hostname)
            }

            // 1. Öncelik: Cloudflare DoH (1.1.1.1)
            try {
                val results = primary.lookup(hostname)
                if (results.isNotEmpty()) {
                    return results
                }
            } catch (_: Throwable) {
                // Cloudflare DoH başarısız ise Google DoH'a geç
            }

            // 2. Öncelik: Google DoH (8.8.8.8)
            try {
                val results = secondary.lookup(hostname)
                if (results.isNotEmpty()) {
                    return results
                }
            } catch (_: Throwable) {
                // Google DoH başarısız ise sistem DNS'ine geç
            }

            // 3. Fallback: Yerel Sistem DNS
            return fallback.lookup(hostname)
        }

        private fun isIpAddress(hostname: String): Boolean {
            return hostname.matches(Regex("""^\d{1,3}\.\d{1,3}\.\d{1,3}\.\d{1,3}$""")) ||
                hostname.contains(":")
        }
    }
}

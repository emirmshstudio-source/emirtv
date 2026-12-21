package com.example.emirtv.player.network

import okhttp3.Dns
import java.net.Inet4Address
import java.net.InetAddress

/**
 * Removes IPv6 candidates whenever DNS supplies at least one IPv4 address. This prevents
 * OkHttp 5 fast fallback from racing an IPv6 route for IP-bound signed streams. If DNS supplies
 * no IPv4 address, the original IPv6-only result remains available.
 */
class SmartIpv4Dns(private val delegate: Dns = Dns.SYSTEM) : Dns {

    override fun lookup(hostname: String): List<InetAddress> {
        val addresses = delegate.lookup(hostname)
        val ipv4Addresses = addresses.filterIsInstance<Inet4Address>()
        return ipv4Addresses.ifEmpty { addresses }
    }
}

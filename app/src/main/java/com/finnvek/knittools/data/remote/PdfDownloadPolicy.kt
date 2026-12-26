package com.finnvek.knittools.data.remote

import java.io.IOException
import java.net.InetAddress
import java.net.Proxy
import java.net.Socket
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSocketFactory

internal fun URL.isPdfDownloadOrigin(): Boolean {
    val domain = host.lowercase()
    val approved =
        domain == "ravelry.com" || domain.endsWith(".ravelry.com") ||
            domain.endsWith(".ravelrycache.com")
    return protocol == "https" &&
        (port == -1 || port == defaultPort) &&
        userInfo == null &&
        approved &&
        runCatching { toURI().host == host }.getOrDefault(false)
}

internal fun InetAddress.isPublicPdfAddress(): Boolean {
    if (isAnyLocalAddress || isLoopbackAddress || isLinkLocalAddress) return false
    if (isSiteLocalAddress || isMulticastAddress) return false
    val bytes = address
    return if (bytes.size == 16) bytes.isGlobalIpv6() else bytes.isGlobalIpv4()
}

private fun ByteArray.octet(index: Int): Int = this[index].toInt() and 0xff

private fun ByteArray.isGlobalIpv4(): Boolean {
    val second = octet(1)
    val third = octet(2)
    return when (octet(0)) {
        0, in 224..255 -> false
        100 -> second !in 64..127
        192 -> !((second == 0 && third in setOf(0, 2)) || (second == 88 && third == 99))
        198 -> second !in 18..19 && !(second == 51 && third == 100)
        203 -> !(second == 0 && third == 113)
        else -> true
    }
}

private fun ByteArray.isGlobalIpv6(): Boolean {
    val prefix = (octet(0) shl 8) or octet(1)
    val next = (octet(2) shl 8) or octet(3)
    return when (prefix) {
        0x2001 -> next >= 0x200 && next != 0xdb8
        0x2002, 0x3fff -> false
        else -> prefix in 0x2000..0x3fff
    }
}

// HTTP-välityspalvelin avaa tunnelin. Sen osoite ei ole ladattavan tiedoston palvelimen osoite.
internal fun URL.openPdfConnection(proxy: Proxy): HttpsURLConnection =
    (openConnection(proxy) as HttpsURLConnection).apply {
        if (proxy.type() != Proxy.Type.HTTP) sslSocketFactory = PdfSocketFactory(sslSocketFactory)
    }

// Tarkista suoran yhteyden vastapää ennen TLS-kättelyä. Alusta tarkistaa varmenteen ja palvelinnimen.
internal class PdfSocketFactory(
    private val delegate: SSLSocketFactory,
) : SSLSocketFactory() {
    override fun getDefaultCipherSuites(): Array<String> = delegate.defaultCipherSuites

    override fun getSupportedCipherSuites(): Array<String> = delegate.supportedCipherSuites

    override fun createSocket(
        socket: Socket,
        host: String,
        port: Int,
        autoClose: Boolean,
    ): Socket = delegate.createSocket(socket.checked(), host, port, autoClose)

    override fun createSocket(
        host: String,
        port: Int,
    ): Socket = delegate.createSocket(host, port).checked()

    override fun createSocket(
        host: String,
        port: Int,
        localHost: InetAddress,
        localPort: Int,
    ): Socket = delegate.createSocket(host, port, localHost, localPort).checked()

    override fun createSocket(
        host: InetAddress,
        port: Int,
    ): Socket = delegate.createSocket(host, port).checked()

    override fun createSocket(
        address: InetAddress,
        port: Int,
        localAddress: InetAddress,
        localPort: Int,
    ): Socket = delegate.createSocket(address, port, localAddress, localPort).checked()

    private fun Socket.checked(): Socket {
        if (inetAddress?.isPublicPdfAddress() != true) {
            close()
            throw IOException("Invalid PDF download address")
        }
        return this
    }
}

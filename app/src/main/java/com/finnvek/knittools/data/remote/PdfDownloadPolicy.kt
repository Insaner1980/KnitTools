package com.finnvek.knittools.data.remote

import java.io.IOException
import java.net.InetAddress
import java.net.Socket
import java.net.URL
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
    val bytes = address
    val privateRange =
        if (bytes.size == 16) {
            // Accept only global unicast IPv6.
            bytes[0].toInt() and 0xe0 != 0x20
        } else {
            val first = bytes[0].toInt() and 0xff
            val second = bytes[1].toInt() and 0xff
            first == 0 || first >= 224 || (first == 100 && second in 64..127)
        }
    return !privateRange && !isAnyLocalAddress && !isLoopbackAddress &&
        !isLinkLocalAddress && !isSiteLocalAddress && !isMulticastAddress
}

// Check the actual peer before TLS sends a request. The platform still verifies the certificate and hostname.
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

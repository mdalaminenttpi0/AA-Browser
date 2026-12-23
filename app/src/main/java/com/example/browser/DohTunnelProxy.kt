package com.example.browser

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import com.example.data.prefs.DnsProvider
import com.example.extensions.ExtensionProxySpec
import okhttp3.Dns
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.util.Locale
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Local loopback HTTP/CONNECT tunnel proxy for Android WebView.
 *
 * By overriding WebView's proxy via [ProxyController] to `127.0.0.1:<port>`,
 * Chromium keeps its authentic BoringSSL TLS fingerprint, HTTP/2 stack, cookies,
 * POST bodies, Range streaming, WebSockets, and Cloudflare Turnstile widgets intact,
 * while TCP connections resolve hostnames via IPv4-first DNS-over-HTTPS (1.1.1.1 / 8.8.8.8)
 * so carrier DNS blackholing or broken ISP IPv6 routes cannot cause `net::ERR_TIMED_OUT`.
 */
object DohTunnelProxy {

    internal data class ConnectTarget(
        val host: String,
        val port: Int
    )

    internal data class RewrittenHttpRequest(
        val method: String,
        val host: String,
        val port: Int,
        val rewrittenRequestLine: String
    )

    private const val CONNECT_TIMEOUT_MS = 6500
    private const val HAPPY_EYEBALLS_STAGGER_MS = 300L
    private const val RELAY_IDLE_TIMEOUT_MS = 60_000
    private const val MAX_HEADER_BYTES = 64 * 1024

    private val lock = Any()
    private val proxyApplied = AtomicBoolean(false)

    @Volatile
    private var currentProvider: DnsProvider = DnsProvider.SYSTEM

    @Volatile
    private var currentCustomUrl: String = ""

    @Volatile
    private var activeExtensionProxy: ExtensionProxySpec? = null

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var listenPort: Int = -1

    @Volatile
    private var appliedPort: Int = -1

    private val directExecutor = Executor { runnable -> runnable.run() }

    private val workerPool: ExecutorService by lazy {
        Executors.newCachedThreadPool { r ->
            Thread(r, "AA-DohTunnelWorker").apply { isDaemon = true }
        }
    }

    fun isProxyOverrideActive(): Boolean = proxyApplied.get()

    fun needsProxy(provider: DnsProvider): Boolean =
        (provider != DnsProvider.SYSTEM) ||
            DohHttpTransport.hasAnyFallbackHost() ||
            (activeExtensionProxy?.isActiveFixedProxy == true)

    fun setExtensionProxy(spec: ExtensionProxySpec?) {
        synchronized(lock) {
            activeExtensionProxy = spec
            syncWithWebView(currentProvider, currentCustomUrl)
        }
    }

    fun getActiveExtensionProxy(): ExtensionProxySpec? = activeExtensionProxy

    fun syncWithWebView(
        provider: DnsProvider,
        customUrl: String,
        onReady: (() -> Unit)? = null
    ) {
        synchronized(lock) {
            currentProvider = provider
            currentCustomUrl = customUrl
            DohHttpTransport.updateActiveConfig(provider, customUrl)

            val extProxy = activeExtensionProxy
            val needProxy = (provider != DnsProvider.SYSTEM) ||
                DohHttpTransport.hasAnyFallbackHost() ||
                (extProxy?.isActiveFixedProxy == true)
            if (needProxy) {
                ensureStartedLocked()
            }
        }
        runOnMainThread {
            applyProxyOverrideOnMainThread(onReady)
        }
    }

    private fun runOnMainThread(block: () -> Unit) {
        val mainLooper = runCatching { Looper.getMainLooper() }.getOrNull()
        if (mainLooper == null || Looper.myLooper() == mainLooper) {
            block()
        } else {
            Handler(mainLooper).post(block)
        }
    }

    @SuppressLint("RequiresFeature")
    private fun applyProxyOverrideOnMainThread(onReady: (() -> Unit)? = null) {
        var immediateCallback = false
        synchronized(lock) {
            val needProxy = (currentProvider != DnsProvider.SYSTEM) ||
                DohHttpTransport.hasAnyFallbackHost() ||
                (activeExtensionProxy?.isActiveFixedProxy == true)
            if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
                proxyApplied.set(false)
                appliedPort = -1
                immediateCallback = true
                return@synchronized
            }

            if (!needProxy) {
                if (proxyApplied.getAndSet(false)) {
                    appliedPort = -1
                    val startedClear = runCatching {
                        ProxyController.getInstance().clearProxyOverride(directExecutor) {
                            onReady?.invoke()
                        }
                    }.isSuccess
                    if (!startedClear) immediateCallback = true
                } else {
                    immediateCallback = true
                }
                return@synchronized
            }

            val port = ensureStartedLocked()
            if (port <= 0) {
                proxyApplied.set(false)
                appliedPort = -1
                immediateCallback = true
                return@synchronized
            }

            if (!proxyApplied.get() || appliedPort != port) {
                val config = ProxyConfig.Builder()
                    .addProxyRule("127.0.0.1:$port")
                    .addBypassRule("localhost")
                    .addBypassRule("127.0.0.1")
                    .addBypassRule("[::1]")
                    .addBypassRule("*.aabrowse.local")
                    .build()
                runCatching {
                    ProxyController.getInstance().setProxyOverride(config, directExecutor) {
                        appliedPort = port
                        proxyApplied.set(true)
                        onReady?.invoke()
                    }
                }.onFailure {
                    proxyApplied.set(false)
                    appliedPort = -1
                    immediateCallback = true
                }
            } else {
                immediateCallback = true
            }
        }
        if (immediateCallback) {
            onReady?.invoke()
        }
    }

    private fun ensureStartedLocked(): Int {
        val existing = serverSocket
        if (existing != null && !existing.isClosed && listenPort > 0) {
            return listenPort
        }
        return runCatching {
            val ss = ServerSocket(0, 128, InetAddress.getByName("127.0.0.1"))
            serverSocket = ss
            listenPort = ss.localPort
            val acceptThread = Thread({
                while (!ss.isClosed) {
                    try {
                        val client = ss.accept()
                        workerPool.execute { handleClient(client) }
                    } catch (_: Exception) {
                        if (ss.isClosed) break
                    }
                }
            }, "AA-DohTunnelAccept").apply { isDaemon = true }
            acceptThread.start()
            listenPort
        }.getOrDefault(-1)
    }

    private fun handleClient(client: Socket) {
        var upstream: Socket? = null
        try {
            client.soTimeout = 15_000
            client.tcpNoDelay = true

            val input = client.getInputStream()
            val output = client.getOutputStream()

            val headerBytes = readHttpHeaderBlock(input) ?: return
            val headerText = String(headerBytes, Charsets.ISO_8859_1)
            val lines = headerText.split("\r\n")
            val requestLine = lines.firstOrNull()?.trim().orEmpty()
            if (requestLine.isEmpty()) return

            if (requestLine.startsWith("CONNECT ", ignoreCase = true)) {
                val target = parseConnectTarget(requestLine) ?: run {
                    sendBadGateway(output, "400 Bad Request")
                    return
                }
                upstream = resolveAndConnect(target.host, target.port)
                if (upstream == null) {
                    sendBadGateway(output, "502 Bad Gateway")
                    return
                }
                upstream.tcpNoDelay = true
                output.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray(Charsets.US_ASCII))
                output.flush()

                client.soTimeout = RELAY_IDLE_TIMEOUT_MS
                upstream.soTimeout = RELAY_IDLE_TIMEOUT_MS
                relayBidirectional(client, upstream)
            } else {
                val hostHeader = lines.drop(1)
                    .firstOrNull { it.startsWith("Host:", ignoreCase = true) }
                    ?.substringAfter(':')
                    ?.trim()
                val parsed = rewriteAbsoluteHttpRequestLine(requestLine, hostHeader) ?: run {
                    sendBadGateway(output, "400 Bad Request")
                    return
                }
                upstream = resolveAndConnect(parsed.host, parsed.port)
                if (upstream == null) {
                    sendBadGateway(output, "502 Bad Gateway")
                    return
                }
                upstream.tcpNoDelay = true
                val rebuilt = buildPlainHttpForwardRequest(parsed.rewrittenRequestLine, lines.drop(1))
                val upstreamOut = upstream.getOutputStream()
                upstreamOut.write(rebuilt.toByteArray(Charsets.ISO_8859_1))
                upstreamOut.flush()

                client.soTimeout = RELAY_IDLE_TIMEOUT_MS
                upstream.soTimeout = RELAY_IDLE_TIMEOUT_MS
                relayBidirectional(client, upstream)
            }
        } catch (_: Exception) {
            // Connection closed / reset cleanly
        } finally {
            runCatching { upstream?.close() }
            runCatching { client.close() }
        }
    }

    internal fun buildPlainHttpForwardRequest(
        rewrittenRequestLine: String,
        headerLines: List<String>
    ): String = buildString {
        append(rewrittenRequestLine).append("\r\n")
        for (line in headerLines) {
            if (line.isEmpty()) continue
            val lower = line.lowercase(Locale.ROOT)
            if (lower.startsWith("proxy-connection:") ||
                lower.startsWith("connection:") ||
                lower.startsWith("keep-alive:") ||
                lower.startsWith("proxy-authorization:") ||
                lower.startsWith("proxy-authenticate:")
            ) {
                continue
            }
            append(line).append("\r\n")
        }
        append("Connection: close\r\n")
        append("\r\n")
    }

    private fun resolveAndConnect(host: String, port: Int): Socket? {
        val extProxy = activeExtensionProxy
        if (extProxy != null && extProxy.isActiveFixedProxy && !shouldBypassProxy(host, extProxy.bypassList)) {
            connectViaExtensionProxy(extProxy, host, port)?.let { return it }
        }
        return resolveAndConnectDirect(host, port)
    }

    internal fun shouldBypassProxy(host: String, bypassList: List<String>): Boolean {
        val clean = host.trim().lowercase(Locale.ROOT)
        if (clean == "localhost" || clean == "127.0.0.1" || clean == "::1") return true
        return bypassList.any { pattern ->
            val p = pattern.trim().lowercase(Locale.ROOT)
            when {
                p.isEmpty() -> false
                p == "<local>" -> !clean.contains('.')
                p.startsWith("*.") -> clean.endsWith(p.removePrefix("*")) || clean == p.removePrefix("*.")
                p.startsWith(".") -> clean.endsWith(p) || clean == p.removePrefix(".")
                else -> clean == p
            }
        }
    }

    private fun connectViaExtensionProxy(
        proxy: ExtensionProxySpec,
        targetHost: String,
        targetPort: Int
    ): Socket? {
        val proxySocket = resolveAndConnectDirect(proxy.host, proxy.port) ?: return null
        return runCatching {
            proxySocket.soTimeout = 10_000
            proxySocket.tcpNoDelay = true
            val finalSocket = if (proxy.scheme.equals("https", ignoreCase = true)) {
                val sslFactory = javax.net.ssl.SSLSocketFactory.getDefault() as javax.net.ssl.SSLSocketFactory
                (sslFactory.createSocket(proxySocket, proxy.host, proxy.port, true) as javax.net.ssl.SSLSocket).apply {
                    startHandshake()
                }
            } else {
                proxySocket
            }

            when (proxy.scheme.lowercase(Locale.ROOT)) {
                "socks5" -> performSocks5Handshake(finalSocket, targetHost, targetPort, proxy.username, proxy.password)
                "socks4" -> performSocks4aHandshake(finalSocket, targetHost, targetPort)
                else -> performHttpConnectHandshake(finalSocket, targetHost, targetPort, proxy.username, proxy.password)
            }
            finalSocket
        }.getOrElse {
            runCatching { proxySocket.close() }
            null
        }
    }

    private fun performHttpConnectHandshake(
        sock: Socket,
        targetHost: String,
        targetPort: Int,
        username: String?,
        password: String?
    ) {
        val out = sock.getOutputStream()
        val authority = if (targetHost.contains(':')) "[$targetHost]:$targetPort" else "$targetHost:$targetPort"
        val req = buildString {
            append("CONNECT ").append(authority).append(" HTTP/1.1\r\n")
            append("Host: ").append(authority).append("\r\n")
            append("Proxy-Connection: keep-alive\r\n")
            if (!username.isNullOrBlank()) {
                val creds = "$username:${password.orEmpty()}".toByteArray(Charsets.UTF_8)
                val b64 = android.util.Base64.encodeToString(creds, android.util.Base64.NO_WRAP)
                append("Proxy-Authorization: Basic ").append(b64).append("\r\n")
            }
            append("\r\n")
        }
        out.write(req.toByteArray(Charsets.ISO_8859_1))
        out.flush()
        val respHeaders = readHttpHeaderBlock(sock.getInputStream())
            ?: throw IllegalStateException("Upstream proxy closed during CONNECT")
        val statusLine = String(respHeaders, Charsets.ISO_8859_1).lineSequence().firstOrNull().orEmpty()
        val code = statusLine.split(Regex("""\s+""")).getOrNull(1)?.toIntOrNull() ?: 0
        if (code !in 200..299) {
            throw IllegalStateException("Upstream proxy CONNECT rejected: $statusLine")
        }
    }

    private fun performSocks5Handshake(
        sock: Socket,
        targetHost: String,
        targetPort: Int,
        username: String?,
        password: String?
    ) {
        val out = sock.getOutputStream()
        val input = sock.getInputStream()
        val hasAuth = !username.isNullOrBlank()
        if (hasAuth) {
            out.write(byteArrayOf(0x05, 0x02, 0x00, 0x02))
        } else {
            out.write(byteArrayOf(0x05, 0x01, 0x00))
        }
        out.flush()

        val greeting = ByteArray(2)
        readFully(input, greeting)
        if (greeting[0].toInt() != 0x05) throw IllegalStateException("Invalid SOCKS5 version")
        when (greeting[1].toInt() and 0xFF) {
            0x00 -> {}
            0x02 -> {
                val uBytes = (username ?: "").toByteArray(Charsets.UTF_8)
                val pBytes = (password ?: "").toByteArray(Charsets.UTF_8)
                val authBuf = ByteArray(3 + uBytes.size + pBytes.size)
                authBuf[0] = 0x01
                authBuf[1] = uBytes.size.coerceAtMost(255).toByte()
                System.arraycopy(uBytes, 0, authBuf, 2, authBuf[1].toInt() and 0xFF)
                val pIdx = 2 + (authBuf[1].toInt() and 0xFF)
                authBuf[pIdx] = pBytes.size.coerceAtMost(255).toByte()
                System.arraycopy(pBytes, 0, authBuf, pIdx + 1, authBuf[pIdx].toInt() and 0xFF)
                out.write(authBuf)
                out.flush()
                val authResp = ByteArray(2)
                readFully(input, authResp)
                if (authResp[1].toInt() != 0x00) throw IllegalStateException("SOCKS5 auth failed")
            }
            else -> throw IllegalStateException("SOCKS5 auth method unsupported")
        }

        val hostBytes = targetHost.toByteArray(Charsets.UTF_8)
        val req = ByteArray(7 + hostBytes.size)
        req[0] = 0x05
        req[1] = 0x01 // CONNECT
        req[2] = 0x00
        req[3] = 0x03 // DOMAINNAME
        req[4] = hostBytes.size.coerceAtMost(255).toByte()
        System.arraycopy(hostBytes, 0, req, 5, req[4].toInt() and 0xFF)
        val portOffset = 5 + (req[4].toInt() and 0xFF)
        req[portOffset] = ((targetPort ushr 8) and 0xFF).toByte()
        req[portOffset + 1] = (targetPort and 0xFF).toByte()
        out.write(req)
        out.flush()

        val replyHead = ByteArray(4)
        readFully(input, replyHead)
        if (replyHead[0].toInt() != 0x05 || replyHead[1].toInt() != 0x00) {
            throw IllegalStateException("SOCKS5 CONNECT failed: ${replyHead[1].toInt() and 0xFF}")
        }
        val extraLen = when (replyHead[3].toInt() and 0xFF) {
            0x01 -> 4 + 2
            0x04 -> 16 + 2
            0x03 -> (input.read().coerceAtLeast(0)) + 2
            else -> 0
        }
        if (extraLen > 0) readFully(input, ByteArray(extraLen))
    }

    private fun performSocks4aHandshake(sock: Socket, targetHost: String, targetPort: Int) {
        val out = sock.getOutputStream()
        val input = sock.getInputStream()
        val hostBytes = targetHost.toByteArray(Charsets.UTF_8)
        val req = ByteArray(9 + hostBytes.size + 1)
        req[0] = 0x04
        req[1] = 0x01 // CONNECT
        req[2] = ((targetPort ushr 8) and 0xFF).toByte()
        req[3] = (targetPort and 0xFF).toByte()
        req[4] = 0x00; req[5] = 0x00; req[6] = 0x00; req[7] = 0x01 // 0.0.0.1 -> SOCKS4a domain
        req[8] = 0x00 // empty user id
        System.arraycopy(hostBytes, 0, req, 9, hostBytes.size)
        req[9 + hostBytes.size] = 0x00
        out.write(req)
        out.flush()

        val resp = ByteArray(8)
        readFully(input, resp)
        if ((resp[1].toInt() and 0xFF) != 0x5A) {
            throw IllegalStateException("SOCKS4a CONNECT rejected")
        }
    }

    private fun readFully(input: InputStream, buf: ByteArray) {
        var off = 0
        while (off < buf.size) {
            val n = input.read(buf, off, buf.size - off)
            if (n < 0) throw IllegalStateException("Unexpected EOF from proxy")
            off += n
        }
    }

    private fun resolveAndConnectDirect(host: String, port: Int): Socket? {
        val provider = currentProvider
        val preferSystem = provider == DnsProvider.SYSTEM && !DohHttpTransport.isFallbackEnabledForHost(host)

        if (preferSystem) {
            val sys = runCatching {
                Dns.SYSTEM.lookup(host).sortedByDescending { it is Inet4Address }
            }.getOrDefault(emptyList())
            connectFirstReachable(sys, port)?.let { return it }
        }

        val effectiveProvider = if (provider == DnsProvider.SYSTEM) DnsProvider.CLOUDFLARE else provider
        val dohAddresses = runCatching {
            DohHttpTransport.resolveAddresses(host, effectiveProvider, currentCustomUrl)
        }.getOrDefault(emptyList())
        connectFirstReachable(dohAddresses, port)?.let { return it }

        // If DoH-returned IPs are unreachable on this mobile carrier (e.g. IPv6-only NAT64), retry with system DNS
        if (!preferSystem) {
            val sysFallback = runCatching { Dns.SYSTEM.lookup(host) }.getOrDefault(emptyList())
            val remaining = sysFallback.filter { addr -> dohAddresses.none { it == addr } }
            connectFirstReachable(remaining, port)?.let { return it }
        }
        return null
    }

    private fun connectFirstReachable(addresses: List<InetAddress>, port: Int): Socket? {
        if (addresses.isEmpty()) return null
        val ordered = (addresses.filterIsInstance<Inet4Address>() + addresses.filterNot { it is Inet4Address })
            .distinct()
            .take(3)
        if (ordered.size == 1) {
            return connectSingleAddress(ordered.first(), port)
        }

        // Staggered IPv4-first connection race across top 2 addresses so a stalled edge IP fails over quickly
        val winner = java.util.concurrent.atomic.AtomicReference<Socket?>(null)
        val firstFinished = java.util.concurrent.CountDownLatch(1)
        val allFinished = java.util.concurrent.CountDownLatch(2)

        fun launchConnect(addr: InetAddress) {
            workerPool.execute {
                val sock = Socket()
                try {
                    sock.connect(InetSocketAddress(addr, port), CONNECT_TIMEOUT_MS)
                    if (!winner.compareAndSet(null, sock)) {
                        runCatching { sock.close() }
                    } else {
                        firstFinished.countDown()
                    }
                } catch (_: Exception) {
                    runCatching { sock.close() }
                } finally {
                    if (allFinished.count == 1L) {
                        firstFinished.countDown()
                    }
                    allFinished.countDown()
                }
            }
        }

        launchConnect(ordered[0])
        runCatching {
            firstFinished.await(HAPPY_EYEBALLS_STAGGER_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
        }
        winner.get()?.let { return it }

        launchConnect(ordered[1])
        runCatching {
            allFinished.await((CONNECT_TIMEOUT_MS + 500).toLong(), java.util.concurrent.TimeUnit.MILLISECONDS)
        }
        winner.get()?.let { return it }

        return ordered.getOrNull(2)?.let { connectSingleAddress(it, port) }
    }

    private fun connectSingleAddress(addr: InetAddress, port: Int): Socket? {
        val sock = Socket()
        return try {
            sock.connect(InetSocketAddress(addr, port), CONNECT_TIMEOUT_MS)
            sock
        } catch (_: Exception) {
            runCatching { sock.close() }
            null
        }
    }

    private fun relayBidirectional(client: Socket, upstream: Socket) {
        val cIn = client.getInputStream()
        val cOut = client.getOutputStream()
        val uIn = upstream.getInputStream()
        val uOut = upstream.getOutputStream()

        val upstreamToClient = workerPool.submit {
            copyStreamQuietly(uIn, cOut)
            runCatching { client.shutdownOutput() }
        }
        try {
            copyStreamQuietly(cIn, uOut)
            runCatching { upstream.shutdownOutput() }
            runCatching { upstreamToClient.get() }
        } finally {
            upstreamToClient.cancel(true)
        }
    }

    private fun copyStreamQuietly(input: InputStream, output: OutputStream) {
        val buf = ByteArray(16 * 1024)
        try {
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                output.write(buf, 0, read)
                output.flush()
            }
        } catch (_: Exception) {
            // Stream ended or closed
        }
    }

    private fun readHttpHeaderBlock(input: InputStream): ByteArray? {
        val out = ByteArrayOutputStream(512)
        var state = 0
        while (out.size() < MAX_HEADER_BYTES) {
            val b = input.read()
            if (b < 0) return null
            out.write(b)
            state = when (state) {
                0 -> if (b == '\r'.code) 1 else 0
                1 -> if (b == '\n'.code) 2 else if (b == '\r'.code) 1 else 0
                2 -> if (b == '\r'.code) 3 else 0
                3 -> if (b == '\n'.code) return out.toByteArray() else if (b == '\r'.code) 1 else 0
                else -> 0
            }
        }
        return null
    }

    private fun sendBadGateway(output: OutputStream, status: String) {
        runCatching {
            val msg = "HTTP/1.1 $status\r\nConnection: close\r\nContent-Length: 0\r\n\r\n"
            output.write(msg.toByteArray(Charsets.US_ASCII))
            output.flush()
        }
    }

    internal fun parseConnectTarget(requestLine: String): ConnectTarget? {
        val parts = requestLine.trim().split(Regex("""\s+"""))
        if (parts.size < 2 || !parts[0].equals("CONNECT", ignoreCase = true)) return null
        val authority = parts[1].trim()
        if (authority.isEmpty()) return null
        return if (authority.startsWith("[")) {
            val closeIdx = authority.indexOf(']')
            if (closeIdx <= 1) return null
            val host = authority.substring(1, closeIdx)
            val portPart = authority.substring(closeIdx + 1)
            val port = if (portPart.startsWith(":")) {
                portPart.substring(1).toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            } else 443
            ConnectTarget(host = host, port = port)
        } else {
            val colonIdx = authority.lastIndexOf(':')
            if (colonIdx > 0) {
                val host = authority.substring(0, colonIdx).trim()
                val port = authority.substring(colonIdx + 1).toIntOrNull()
                    ?.takeIf { it in 1..65535 } ?: return null
                if (host.isEmpty()) return null
                ConnectTarget(host = host, port = port)
            } else {
                ConnectTarget(host = authority, port = 443)
            }
        }
    }

    internal fun rewriteAbsoluteHttpRequestLine(
        requestLine: String,
        hostHeader: String? = null
    ): RewrittenHttpRequest? {
        val parts = requestLine.trim().split(Regex("""\s+"""))
        if (parts.size < 3) return null
        val method = parts[0].uppercase(Locale.ROOT)
        val target = parts[1]
        val version = parts[2]

        if (target.startsWith("http://", ignoreCase = true) ||
            target.startsWith("https://", ignoreCase = true)
        ) {
            val uri = runCatching { URI(target) }.getOrNull() ?: return null
            val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
            val defaultPort = if (uri.scheme.equals("https", ignoreCase = true)) 443 else 80
            val port = if (uri.port > 0) uri.port else defaultPort
            val rawPath = uri.rawPath?.takeIf { it.isNotEmpty() } ?: "/"
            val rawQuery = uri.rawQuery?.let { "?$it" }.orEmpty()
            val originTarget = rawPath + rawQuery
            return RewrittenHttpRequest(
                method = method,
                host = host,
                port = port,
                rewrittenRequestLine = "$method $originTarget $version"
            )
        }

        val cleanHostHeader = hostHeader?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val hp = parseConnectTarget("CONNECT $cleanHostHeader $version")
        val resolvedHost = hp?.host ?: cleanHostHeader
        val resolvedPort = if (cleanHostHeader.contains(':')) (hp?.port ?: 80) else 80
        val relative = if (target.startsWith("/")) target else "/$target"
        return RewrittenHttpRequest(
            method = method,
            host = resolvedHost,
            port = resolvedPort,
            rewrittenRequestLine = "$method $relative $version"
        )
    }
}

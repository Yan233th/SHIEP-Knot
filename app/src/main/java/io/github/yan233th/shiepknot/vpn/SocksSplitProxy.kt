package io.github.yan233th.shiepknot.vpn

import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Future
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.Semaphore
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Local SOCKS5 boundary in front of Pipeline.
 *
 * CONNECT is forwarded to Pipeline's SOCKS5. UDP ASSOCIATE is terminated here
 * with direct IPv4/IPv6 datagram I/O. FRAG != 0 is discarded.
 *
 * Session and worker caps follow the hardened prototype: unbounded accept under
 * full-tunnel load would otherwise grow threads without bound.
 */
class SocksSplitProxy(
    internal val pipelineSocksPort: Int,
    private val maxPacketBytes: Int = DEFAULT_MAX_PACKET_BYTES,
    private val udpIdleTimeoutMillis: Int = DEFAULT_UDP_IDLE_TIMEOUT_MILLIS,
) : Closeable {
    private val closed = AtomicBoolean(false)
    private val sessions = Semaphore(MAX_SESSIONS)
    private val resources = ConcurrentHashMap.newKeySet<Closeable>()
    private val threadNumber = AtomicInteger()
    private val workers = ThreadPoolExecutor(
        0,
        MAX_WORKERS,
        30L,
        TimeUnit.SECONDS,
        SynchronousQueue(),
        { task ->
            Thread(
                null,
                task,
                "shiepknot-socks-${threadNumber.incrementAndGet()}",
                WORKER_STACK_SIZE,
            ).apply { isDaemon = true }
        },
    )
    private val serverSocket = ServerSocket().apply {
        reuseAddress = false
        bind(InetSocketAddress(LOOPBACK, 0))
    }
    private val acceptThread = Thread(::acceptLoop, "shiepknot-socks-accept").apply {
        isDaemon = true
        start()
    }

    val port: Int = serverSocket.localPort

    init {
        require(pipelineSocksPort in 1..65535) { "invalid pipeline port" }
        require(udpIdleTimeoutMillis > 0) { "invalid udp idle timeout" }
        require(maxPacketBytes > 0) { "invalid max packet size" }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        runCatching { serverSocket.close() }
        resources.forEach { runCatching { it.close() } }
        resources.clear()
        workers.shutdownNow()
        acceptThread.interrupt()
    }

    private fun acceptLoop() {
        while (!closed.get()) {
            val client = try {
                serverSocket.accept()
            } catch (_: SocketException) {
                break
            } catch (_: IOException) {
                if (closed.get()) break else continue
            }
            client.tcpNoDelay = true
            if (!sessions.tryAcquire()) {
                runCatching { client.close() }
                continue
            }
            try {
                track(client)
            } catch (_: SocketException) {
                sessions.release()
                runCatching { client.close() }
                break
            }
            try {
                workers.execute {
                    try {
                        handleClient(client)
                    } catch (_: Exception) {
                        // Isolate malformed or interrupted local SOCKS sessions.
                    } finally {
                        untrack(client)
                        runCatching { client.close() }
                        sessions.release()
                    }
                }
            } catch (_: RejectedExecutionException) {
                untrack(client)
                runCatching { client.close() }
                sessions.release()
            }
        }
    }

    private fun handleClient(client: Socket) {
        client.soTimeout = HANDSHAKE_TIMEOUT_MILLIS
        val input = client.getInputStream()
        val output = client.getOutputStream()

        val header = readFully(input, 2)
        if (header[0] != SOCKS_VERSION) return
        val methods = readFully(input, header[1].toInt() and 0xff)
        if (!methods.contains(METHOD_NO_AUTH)) {
            output.write(byteArrayOf(SOCKS_VERSION, METHOD_NO_ACCEPTABLE))
            output.flush()
            return
        }
        output.write(byteArrayOf(SOCKS_VERSION, METHOD_NO_AUTH))
        output.flush()

        val request = readFully(input, 4)
        if (request[0] != SOCKS_VERSION || request[2] != 0.toByte()) return
        when (request[1]) {
            CMD_CONNECT -> handleConnect(client, input, output, request[3])
            CMD_UDP_ASSOCIATE -> handleUdpAssociate(client, input, output, request[3])
            else -> writeReply(output, REP_COMMAND_NOT_SUPPORTED, ATYP_IPV4, ZERO_IPV4, 0)
        }
    }

    private fun handleConnect(
        client: Socket,
        input: InputStream,
        output: OutputStream,
        atyp: Byte,
    ) {
        val target = readAddress(input, atyp)
        val port = readPort(input)
        val upstream = track(Socket())
        var replyStarted = false
        try {
            upstream.tcpNoDelay = true
            upstream.connect(InetSocketAddress(LOOPBACK, pipelineSocksPort), UPSTREAM_CONNECT_TIMEOUT_MILLIS)
            val upIn = upstream.getInputStream()
            val upOut = upstream.getOutputStream()

            upOut.write(byteArrayOf(SOCKS_VERSION, 1, METHOD_NO_AUTH))
            upOut.flush()
            val greet = readFully(upIn, 2)
            if (greet[0] != SOCKS_VERSION || greet[1] != METHOD_NO_AUTH) {
                writeReply(output, REP_GENERAL_FAILURE, ATYP_IPV4, ZERO_IPV4, 0)
                return
            }

            upOut.write(byteArrayOf(SOCKS_VERSION, CMD_CONNECT, 0, atyp))
            writeAddress(upOut, atyp, target)
            writePort(upOut, port)
            upOut.flush()

            val replyHeader = readFully(upIn, 4)
            val replyAtyp = replyHeader[3]
            val bound = readAddress(upIn, replyAtyp)
            val boundPort = readPort(upIn)
            replyStarted = true
            output.write(replyHeader)
            writeAddress(output, replyAtyp, bound)
            writePort(output, boundPort)
            output.flush()
            if (replyHeader[1] != REP_SUCCEEDED) return

            client.soTimeout = 0
            val reverse = submitWorker { relayHalf(upstream, client) } ?: return
            relayHalf(client, upstream)
            try {
                reverse.get()
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        } catch (_: IOException) {
            if (!replyStarted) writeReply(output, REP_GENERAL_FAILURE, ATYP_IPV4, ZERO_IPV4, 0)
        } finally {
            untrack(upstream)
            runCatching { upstream.close() }
        }
    }

    private fun handleUdpAssociate(
        client: Socket,
        input: InputStream,
        output: OutputStream,
        atyp: Byte,
    ) {
        readAddress(input, atyp)
        readPort(input)

        val udpSocket = track(DatagramSocket(null))
        try {
            udpSocket.reuseAddress = false
            udpSocket.bind(InetSocketAddress(LOOPBACK, 0))
            // Idle timeout ends the association (prototype behavior), not a tight poll loop.
            udpSocket.soTimeout = udpIdleTimeoutMillis
            val bind = udpSocket.localSocketAddress as InetSocketAddress
            val replyAtyp = if (bind.address is Inet6Address) ATYP_IPV6 else ATYP_IPV4
            writeReply(output, REP_SUCCEEDED, replyAtyp, bind.address.address, bind.port)

            // A silent TCP control channel keeps the association alive until EOF.
            client.soTimeout = 0
            val watcher = submitWorker {
                runCatching {
                    while (client.getInputStream().read() >= 0) {
                        // Control connection keeps the UDP association alive.
                    }
                }
                runCatching { udpSocket.close() }
            } ?: return

            relayUdp(udpSocket)
            runCatching { client.close() }
            runCatching { watcher.get(1, TimeUnit.SECONDS) }
        } finally {
            untrack(udpSocket)
            runCatching { udpSocket.close() }
        }
    }

    private fun relayUdp(relay: DatagramSocket) {
        val buffer = ByteArray(maxPacketBytes.coerceAtMost(MAX_UDP_PACKET_SIZE))
        var clientPeer: InetSocketAddress? = null
        while (!closed.get()) {
            val packet = DatagramPacket(buffer, buffer.size)
            try {
                relay.receive(packet)
            } catch (_: SocketTimeoutException) {
                break
            } catch (_: SocketException) {
                break
            }

            val from = InetSocketAddress(packet.address, packet.port)
            val peer = clientPeer
            if (peer == null) {
                if (!from.address.isLoopbackAddress) continue
                clientPeer = from
                handleClientUdpDatagram(
                    udpSocket = relay,
                    data = packet.data,
                    offset = packet.offset,
                    length = packet.length,
                )
            } else if (from == peer) {
                handleClientUdpDatagram(
                    udpSocket = relay,
                    data = packet.data,
                    offset = packet.offset,
                    length = packet.length,
                )
            } else {
                val header = encodeSocksUdpHeader(from)
                val payloadLength = packet.length
                if (header.size + payloadLength > maxPacketBytes) continue
                val framed = ByteArray(header.size + payloadLength)
                System.arraycopy(header, 0, framed, 0, header.size)
                System.arraycopy(packet.data, packet.offset, framed, header.size, payloadLength)
                val reply = DatagramPacket(framed, framed.size, peer.address, peer.port)
                runCatching { relay.send(reply) }
            }
        }
    }

    private fun handleClientUdpDatagram(
        udpSocket: DatagramSocket,
        data: ByteArray,
        offset: Int,
        length: Int,
    ) {
        if (length < 4) return
        if (data[offset] != 0.toByte() || data[offset + 1] != 0.toByte()) return
        if (data[offset + 2] != 0.toByte()) return // FRAG != 0

        var cursor = offset + 3
        val atyp = data[cursor]
        cursor++
        val host: InetAddress
        when (atyp) {
            ATYP_IPV4 -> {
                if (cursor + 4 > offset + length) return
                host = InetAddress.getByAddress(data.copyOfRange(cursor, cursor + 4))
                cursor += 4
            }
            ATYP_IPV6 -> {
                if (cursor + 16 > offset + length) return
                host = InetAddress.getByAddress(data.copyOfRange(cursor, cursor + 16))
                cursor += 16
            }
            ATYP_DOMAIN -> {
                if (cursor >= offset + length) return
                val domainLength = data[cursor].toInt() and 0xff
                cursor++
                if (cursor + domainLength > offset + length) return
                val domain = String(data, cursor, domainLength, Charsets.US_ASCII)
                cursor += domainLength
                host = InetAddress.getByName(domain)
            }
            else -> return
        }
        if (cursor + 2 > offset + length) return
        val port = ((data[cursor].toInt() and 0xff) shl 8) or (data[cursor + 1].toInt() and 0xff)
        cursor += 2
        val payloadLength = offset + length - cursor
        if (payloadLength < 0) return
        val outbound = DatagramPacket(data, cursor, payloadLength, host, port)
        udpSocket.send(outbound)
    }

    private fun encodeSocksUdpHeader(source: InetSocketAddress): ByteArray =
        encodeSocksUdpHeader(source.address, source.port)

    private fun submitWorker(task: () -> Unit): Future<*>? = try {
        workers.submit(task)
    } catch (_: RejectedExecutionException) {
        null
    }

    private fun <T : Closeable> track(resource: T): T {
        if (closed.get()) {
            runCatching { resource.close() }
            throw SocketException("SOCKS5 split proxy is closed")
        }
        resources.add(resource)
        if (closed.get() && resources.remove(resource)) {
            runCatching { resource.close() }
            throw SocketException("SOCKS5 split proxy is closed")
        }
        return resource
    }

    private fun untrack(resource: Closeable) {
        resources.remove(resource)
    }

    companion object {
        const val DEFAULT_MAX_PACKET_BYTES = 64 * 1024
        const val DEFAULT_UDP_IDLE_TIMEOUT_MILLIS = 60_000
        const val MAX_SESSIONS = 96
        const val MAX_WORKERS = MAX_SESSIONS * 2
        const val TCP_BUFFER_SIZE = 16 * 1024
        private const val WORKER_STACK_SIZE = 256L * 1024L
        private const val HANDSHAKE_TIMEOUT_MILLIS = 10_000
        private const val UPSTREAM_CONNECT_TIMEOUT_MILLIS = 5_000
        private const val MAX_UDP_PACKET_SIZE = 65_535
        private val LOOPBACK: InetAddress = InetAddress.getByName("127.0.0.1")

        const val SOCKS_VERSION: Byte = 0x05
        const val METHOD_NO_AUTH: Byte = 0x00
        const val METHOD_NO_ACCEPTABLE: Byte = 0xFF.toByte()
        const val CMD_CONNECT: Byte = 0x01
        const val CMD_UDP_ASSOCIATE: Byte = 0x03
        const val ATYP_IPV4: Byte = 0x01
        const val ATYP_DOMAIN: Byte = 0x03
        const val ATYP_IPV6: Byte = 0x04
        const val REP_SUCCEEDED: Byte = 0x00
        const val REP_GENERAL_FAILURE: Byte = 0x01
        const val REP_COMMAND_NOT_SUPPORTED: Byte = 0x07
        private val ZERO_IPV4 = byteArrayOf(0, 0, 0, 0)

        fun readFully(input: InputStream, length: Int): ByteArray {
            val buffer = ByteArray(length)
            var offset = 0
            while (offset < length) {
                val read = input.read(buffer, offset, length - offset)
                if (read < 0) throw IOException("unexpected EOF")
                offset += read
            }
            return buffer
        }

        fun readPort(input: InputStream): Int {
            val bytes = readFully(input, 2)
            return ((bytes[0].toInt() and 0xff) shl 8) or (bytes[1].toInt() and 0xff)
        }

        fun writePort(output: OutputStream, port: Int) {
            output.write(byteArrayOf(((port ushr 8) and 0xff).toByte(), (port and 0xff).toByte()))
        }

        fun readAddress(input: InputStream, atyp: Byte): ByteArray {
            return when (atyp) {
                ATYP_IPV4 -> readFully(input, 4)
                ATYP_IPV6 -> readFully(input, 16)
                ATYP_DOMAIN -> {
                    val length = input.read()
                    if (length < 0) throw IOException("unexpected EOF")
                    val domain = readFully(input, length)
                    byteArrayOf(length.toByte()) + domain
                }
                else -> throw IOException("unsupported atyp $atyp")
            }
        }

        fun writeAddress(output: OutputStream, atyp: Byte, encoded: ByteArray) {
            output.write(encoded)
        }

        fun writeReply(
            output: OutputStream,
            rep: Byte,
            atyp: Byte,
            bindAddress: ByteArray,
            bindPort: Int,
        ) {
            output.write(byteArrayOf(SOCKS_VERSION, rep, 0, atyp))
            writeAddress(output, atyp, bindAddress)
            writePort(output, bindPort)
            output.flush()
        }

        private fun relayHalf(source: Socket, destination: Socket) {
            try {
                source.getInputStream().copyTo(destination.getOutputStream(), TCP_BUFFER_SIZE)
                destination.shutdownOutput()
            } catch (_: IOException) {
                // A broken connection must wake the worker serving the other direction.
                runCatching { source.close() }
                runCatching { destination.close() }
            }
        }

        /**
         * SOCKS5 UDP header for a source address. Collapses IPv4-mapped IPv6
         * to ATYP IPv4 so hev peers get a stable framing.
         */
        fun encodeSocksUdpHeader(address: InetAddress, port: Int): ByteArray {
            val original = address.address
            val bytes = if (original.size == 16 && original.isIpv4Mapped()) {
                original.copyOfRange(12, 16)
            } else {
                original
            }
            val atyp = when (bytes.size) {
                4 -> ATYP_IPV4
                16 -> ATYP_IPV6
                else -> ATYP_IPV4
            }
            val header = ByteArray(4 + bytes.size + 2)
            header[0] = 0
            header[1] = 0
            header[2] = 0
            header[3] = atyp
            System.arraycopy(bytes, 0, header, 4, bytes.size)
            header[4 + bytes.size] = ((port ushr 8) and 0xff).toByte()
            header[5 + bytes.size] = (port and 0xff).toByte()
            return header
        }

        private fun ByteArray.isIpv4Mapped(): Boolean =
            size == 16 &&
                take(10).all { it == 0.toByte() } &&
                this[10] == 0xff.toByte() &&
                this[11] == 0xff.toByte()
    }
}

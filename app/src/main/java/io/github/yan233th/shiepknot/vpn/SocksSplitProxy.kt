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
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Local SOCKS5 boundary in front of Pipeline.
 *
 * CONNECT is forwarded to Pipeline's SOCKS5. UDP ASSOCIATE is terminated here
 * with direct IPv4/IPv6 datagram I/O. FRAG != 0 is discarded.
 */
class SocksSplitProxy(
    private val pipelineSocksPort: Int,
    private val maxPacketBytes: Int = DEFAULT_MAX_PACKET_BYTES,
) : Closeable {
    private val closed = AtomicBoolean(false)
    private val serverSocket = ServerSocket().apply {
        reuseAddress = true
        bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0))
    }
    private val acceptExecutor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "shiepknot-socks-accept").apply { isDaemon = true }
    }
    private val workerExecutor: ExecutorService = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "shiepknot-socks-worker").apply { isDaemon = true }
    }

    val port: Int
        get() = serverSocket.localPort

    init {
        require(pipelineSocksPort in 1..65535) { "invalid pipeline port" }
        acceptExecutor.execute { acceptLoop() }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        runCatching { serverSocket.close() }
        acceptExecutor.shutdownNow()
        workerExecutor.shutdownNow()
        acceptExecutor.awaitTermination(2, TimeUnit.SECONDS)
        workerExecutor.awaitTermination(2, TimeUnit.SECONDS)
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
            workerExecutor.execute {
                try {
                    handleClient(client)
                } catch (_: Exception) {
                    runCatching { client.close() }
                }
            }
        }
    }

    private fun handleClient(client: Socket) {
        client.tcpNoDelay = true
        client.soTimeout = 30_000
        val input = client.getInputStream()
        val output = client.getOutputStream()

        val header = readFully(input, 2)
        if (header[0] != SOCKS_VERSION) {
            client.close()
            return
        }
        val methods = readFully(input, header[1].toInt() and 0xff)
        if (!methods.contains(METHOD_NO_AUTH)) {
            output.write(byteArrayOf(SOCKS_VERSION, METHOD_NO_ACCEPTABLE))
            output.flush()
            client.close()
            return
        }
        output.write(byteArrayOf(SOCKS_VERSION, METHOD_NO_AUTH))
        output.flush()

        val request = readFully(input, 4)
        if (request[0] != SOCKS_VERSION || request[2] != 0.toByte()) {
            client.close()
            return
        }
        when (request[1]) {
            CMD_CONNECT -> handleConnect(client, input, output, request[3])
            CMD_UDP_ASSOCIATE -> handleUdpAssociate(client, input, output, request[3])
            else -> {
                writeReply(output, REP_COMMAND_NOT_SUPPORTED, ATYP_IPV4, ZERO_IPV4, 0)
                client.close()
            }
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
        val upstream = Socket()
        try {
            upstream.tcpNoDelay = true
            upstream.connect(InetSocketAddress("127.0.0.1", pipelineSocksPort), 10_000)
            val upIn = upstream.getInputStream()
            val upOut = upstream.getOutputStream()

            upOut.write(byteArrayOf(SOCKS_VERSION, 1, METHOD_NO_AUTH))
            upOut.flush()
            val greet = readFully(upIn, 2)
            if (greet[0] != SOCKS_VERSION || greet[1] != METHOD_NO_AUTH) {
                writeReply(output, REP_GENERAL_FAILURE, ATYP_IPV4, ZERO_IPV4, 0)
                upstream.close()
                client.close()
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
            output.write(replyHeader)
            writeAddress(output, replyAtyp, bound)
            writePort(output, boundPort)
            output.flush()
            if (replyHeader[1] != REP_SUCCEEDED) {
                upstream.close()
                client.close()
                return
            }

            client.soTimeout = 0
            upstream.soTimeout = 0
            val first = workerExecutor.submit { pump(input, upOut) }
            try {
                pump(upIn, output)
            } finally {
                runCatching { client.shutdownOutput() }
                runCatching { upstream.shutdownOutput() }
                first.cancel(true)
                runCatching { client.close() }
                runCatching { upstream.close() }
            }
        } catch (_: Exception) {
            runCatching { writeReply(output, REP_GENERAL_FAILURE, ATYP_IPV4, ZERO_IPV4, 0) }
            runCatching { upstream.close() }
            runCatching { client.close() }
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

        val udpSocket = DatagramSocket(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0))
        udpSocket.soTimeout = 1_000
        val bind = udpSocket.localSocketAddress as InetSocketAddress
        val replyAtyp = if (bind.address is Inet6Address) ATYP_IPV6 else ATYP_IPV4
        writeReply(output, REP_SUCCEEDED, replyAtyp, bind.address.address, bind.port)

        val associationOpen = AtomicBoolean(true)
        var clientPeer: InetSocketAddress? = null

        val udpWorker = workerExecutor.submit {
            val buffer = ByteArray(maxPacketBytes)
            while (associationOpen.get() && !closed.get()) {
                val packet = DatagramPacket(buffer, buffer.size)
                try {
                    udpSocket.receive(packet)
                } catch (_: SocketTimeoutException) {
                    continue
                } catch (_: SocketException) {
                    break
                }

                val from = InetSocketAddress(packet.address, packet.port)
                val peer = clientPeer
                if (peer == null) {
                    if (!from.address.isLoopbackAddress) continue
                    clientPeer = from
                    handleClientUdpDatagram(
                        udpSocket = udpSocket,
                        data = packet.data,
                        offset = packet.offset,
                        length = packet.length,
                    )
                } else if (from == peer) {
                    handleClientUdpDatagram(
                        udpSocket = udpSocket,
                        data = packet.data,
                        offset = packet.offset,
                        length = packet.length,
                    )
                } else {
                    // Reply from remote target: wrap as SOCKS UDP back to peer.
                    val header = encodeSocksUdpHeader(from)
                    val payloadLength = packet.length
                    if (header.size + payloadLength > maxPacketBytes) continue
                    val framed = ByteArray(header.size + payloadLength)
                    System.arraycopy(header, 0, framed, 0, header.size)
                    System.arraycopy(packet.data, packet.offset, framed, header.size, payloadLength)
                    val reply = DatagramPacket(framed, framed.size, peer.address, peer.port)
                    runCatching { udpSocket.send(reply) }
                }
            }
        }

        try {
            val sink = ByteArray(256)
            client.soTimeout = 1_000
            while (associationOpen.get() && !closed.get()) {
                val read = try {
                    client.getInputStream().read(sink)
                } catch (_: SocketTimeoutException) {
                    continue
                }
                if (read < 0) break
            }
        } finally {
            associationOpen.set(false)
            runCatching { udpSocket.close() }
            udpWorker.cancel(true)
            runCatching { client.close() }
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

    private fun encodeSocksUdpHeader(source: InetSocketAddress): ByteArray {
        val address = source.address.address
        val atyp = if (source.address is Inet6Address) ATYP_IPV6 else ATYP_IPV4
        val header = ByteArray(4 + address.size + 2)
        header[0] = 0
        header[1] = 0
        header[2] = 0
        header[3] = atyp
        System.arraycopy(address, 0, header, 4, address.size)
        val port = source.port
        header[4 + address.size] = ((port ushr 8) and 0xff).toByte()
        header[5 + address.size] = (port and 0xff).toByte()
        return header
    }

    companion object {
        const val DEFAULT_MAX_PACKET_BYTES = 64 * 1024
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

        fun pump(input: InputStream, output: OutputStream) {
            val buffer = ByteArray(32 * 1024)
            while (true) {
                val read = try {
                    input.read(buffer)
                } catch (_: IOException) {
                    break
                }
                if (read < 0) break
                try {
                    output.write(buffer, 0, read)
                    output.flush()
                } catch (_: IOException) {
                    break
                }
            }
        }
    }
}

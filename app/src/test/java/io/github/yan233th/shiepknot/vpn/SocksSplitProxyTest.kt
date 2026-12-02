package io.github.yan233th.shiepknot.vpn

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

class SocksSplitProxyTest {
    @Test
    fun noAuthGreetingAndConnectForward() {
        val pipeline = ServerSocket(0)
        val executor = Executors.newSingleThreadExecutor()
        val seenTarget = AtomicReference<String>()
        executor.execute {
            val upstream = pipeline.accept()
            val input = DataInputStream(upstream.getInputStream())
            val output = DataOutputStream(upstream.getOutputStream())
            // greeting
            assertEquals(5, input.readUnsignedByte())
            assertEquals(1, input.readUnsignedByte())
            assertEquals(0, input.readUnsignedByte())
            output.write(byteArrayOf(0x05, 0x00))
            output.flush()
            // connect request
            assertEquals(5, input.readUnsignedByte())
            assertEquals(1, input.readUnsignedByte())
            assertEquals(0, input.readUnsignedByte())
            assertEquals(1, input.readUnsignedByte()) // ipv4
            val ip = ByteArray(4)
            input.readFully(ip)
            val port = input.readUnsignedShort()
            seenTarget.set("${ip.joinToString(".")}:$port")
            // success bind 0.0.0.0:0
            output.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
            output.flush()
            // echo one byte
            val payload = input.read()
            output.write(payload)
            output.flush()
            upstream.close()
        }

        SocksSplitProxy(pipeline.localPort).use { proxy ->
            Socket("127.0.0.1", proxy.port).use { client ->
                val input = DataInputStream(client.getInputStream())
                val output = DataOutputStream(client.getOutputStream())
                output.write(byteArrayOf(0x05, 0x01, 0x00))
                output.flush()
                assertEquals(5, input.readUnsignedByte())
                assertEquals(0, input.readUnsignedByte())

                // CONNECT 1.2.3.4:80
                output.write(byteArrayOf(0x05, 0x01, 0x00, 0x01, 1, 2, 3, 4, 0, 80.toByte()))
                output.flush()
                assertEquals(5, input.readUnsignedByte())
                assertEquals(0, input.readUnsignedByte())
                assertEquals(0, input.readUnsignedByte())
                assertEquals(1, input.readUnsignedByte())
                val bind = ByteArray(4)
                input.readFully(bind)
                input.readUnsignedShort()

                output.write(0x2A)
                output.flush()
                assertEquals(0x2A, input.read())
            }
        }

        assertEquals("1.2.3.4:80", seenTarget.get())
        pipeline.close()
        executor.shutdownNow()
    }

    @Test
    fun connectPumpRelaysPayloadLargerThanTcpBufferWithoutPerChunkFlush() {
        val payload = ByteArray(SocksSplitProxy.TCP_BUFFER_SIZE * 2 + 97) { index ->
            (index % 251).toByte()
        }
        val pipeline = ServerSocket(0)
        val executor = Executors.newSingleThreadExecutor()
        executor.execute {
            val upstream = pipeline.accept()
            val input = DataInputStream(upstream.getInputStream())
            val output = DataOutputStream(upstream.getOutputStream())
            assertEquals(5, input.readUnsignedByte())
            assertEquals(1, input.readUnsignedByte())
            assertEquals(0, input.readUnsignedByte())
            output.write(byteArrayOf(0x05, 0x00))
            output.flush()
            assertEquals(5, input.readUnsignedByte())
            assertEquals(1, input.readUnsignedByte())
            assertEquals(0, input.readUnsignedByte())
            assertEquals(1, input.readUnsignedByte())
            input.skipBytes(6)
            output.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
            output.flush()
            val received = ByteArray(payload.size)
            input.readFully(received)
            output.write(received)
            output.flush()
            upstream.close()
        }

        SocksSplitProxy(pipeline.localPort).use { proxy ->
            Socket("127.0.0.1", proxy.port).use { client ->
                client.tcpNoDelay = true
                val input = DataInputStream(client.getInputStream())
                val output = DataOutputStream(client.getOutputStream())
                output.write(byteArrayOf(0x05, 0x01, 0x00))
                output.flush()
                assertEquals(5, input.readUnsignedByte())
                assertEquals(0, input.readUnsignedByte())
                output.write(byteArrayOf(0x05, 0x01, 0x00, 0x01, 1, 2, 3, 4, 0, 80.toByte()))
                output.flush()
                assertEquals(5, input.readUnsignedByte())
                assertEquals(0, input.readUnsignedByte())
                assertEquals(0, input.readUnsignedByte())
                assertEquals(1, input.readUnsignedByte())
                input.skipBytes(6)

                output.write(payload)
                output.flush()
                val echoed = ByteArray(payload.size)
                input.readFully(echoed)
                assertArrayEquals(payload, echoed)
            }
        }

        pipeline.close()
        executor.shutdownNow()
    }

    @Test
    fun clientCanReadReplyAfterEndingItsUpload() = withConnectedPeers { client, upstream ->
        assertHalfClosePreservesReply(client, upstream)
    }

    @Test
    fun clientCanFinishUploadAfterPipelineEndsItsReply() = withConnectedPeers { client, upstream ->
        assertHalfClosePreservesReply(upstream, client)
    }

    private fun assertHalfClosePreservesReply(first: Socket, second: Socket) {
        val request = "request".toByteArray()
        val response = "response after EOF".toByteArray()
        first.getOutputStream().write(request)
        first.shutdownOutput()
        assertArrayEquals(request, second.getInputStream().readBytes())
        second.getOutputStream().write(response)
        second.shutdownOutput()
        assertArrayEquals(response, first.getInputStream().readBytes())
    }

    private fun withConnectedPeers(check: (Socket, Socket) -> Unit) {
        val loopback = InetAddress.getByName("127.0.0.1")
        val greeting = byteArrayOf(5, 1, 0)
        val noAuth = byteArrayOf(5, 0)
        val connect = byteArrayOf(5, 1, 0, 1, 1, 2, 3, 4, 0, 80)
        val success = byteArrayOf(5, 0, 0, 1, 0, 0, 0, 0, 0, 0)
        ServerSocket(0, 1, loopback).use { listener ->
            listener.soTimeout = 3_000
            SocksSplitProxy(listener.localPort).use { proxy ->
                Socket(loopback, proxy.port).use { client ->
                    client.soTimeout = 3_000
                    client.getOutputStream().write(greeting)
                    assertArrayEquals(noAuth, client.getInputStream().readNBytes(noAuth.size))
                    client.getOutputStream().write(connect)
                    listener.accept().use { upstream ->
                        upstream.soTimeout = 3_000
                        val input = upstream.getInputStream()
                        assertArrayEquals(greeting, input.readNBytes(greeting.size))
                        upstream.getOutputStream().write(noAuth)
                        assertArrayEquals(connect, input.readNBytes(connect.size))
                        upstream.getOutputStream().write(success)
                        assertArrayEquals(success, client.getInputStream().readNBytes(success.size))
                        check(client, upstream)
                    }
                }
            }
        }
    }

    @Test
    fun udpAssociationSurvivesSilentControlPastHandshakeTimeout() {
        DatagramSocket(0, InetAddress.getByName("127.0.0.1")).use { echo ->
            echo.soTimeout = 3_000
            SocksSplitProxy(pipelineSocksPort = 1).use { proxy ->
                // pipeline port unused for pure UDP associate path
                Socket("127.0.0.1", proxy.port).use { control ->
                    control.soTimeout = 3_000
                    val input = DataInputStream(control.getInputStream())
                    val output = DataOutputStream(control.getOutputStream())
                    output.write(byteArrayOf(0x05, 0x01, 0x00))
                    output.flush()
                    assertEquals(5, input.readUnsignedByte())
                    assertEquals(0, input.readUnsignedByte())

                    // UDP ASSOCIATE 0.0.0.0:0
                    output.write(byteArrayOf(0x05, 0x03, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                    output.flush()
                    assertEquals(5, input.readUnsignedByte())
                    assertEquals(0, input.readUnsignedByte())
                    assertEquals(0, input.readUnsignedByte())
                    assertEquals(1, input.readUnsignedByte())
                    val bindIp = ByteArray(4)
                    input.readFully(bindIp)
                    val bindPort = input.readUnsignedShort()

                    DatagramSocket().use { clientUdp ->
                        val targetPort = echo.localPort
                        val header = byteArrayOf(
                            0, 0, 0, 1,
                            127, 0, 0, 1,
                            ((targetPort ushr 8) and 0xff).toByte(),
                            (targetPort and 0xff).toByte(),
                        )
                        val payload = "ping".toByteArray()
                        val framed = header + payload
                        clientUdp.soTimeout = 3_000
                        val relay = InetSocketAddress("127.0.0.1", bindPort)
                        fun assertRoundTrip() {
                            clientUdp.send(DatagramPacket(framed, framed.size, relay))
                            val packet = DatagramPacket(ByteArray(2048), 2048)
                            echo.receive(packet)
                            echo.send(packet)
                            val reply = DatagramPacket(ByteArray(2048), 2048)
                            clientUdp.receive(reply)
                            assertTrue(reply.length > 10)
                            assertArrayEquals(payload, reply.data.copyOfRange(10, reply.length))
                        }
                        assertRoundTrip()
                        // The peer must stay connected beyond its 10 s handshake deadline.
                        control.soTimeout = 12_000
                        assertThrows(SocketTimeoutException::class.java) { input.read() }
                        assertRoundTrip()
                    }
                }
            }
        }
    }

    @Test
    fun collapsesIpv4MappedAddressInUdpHeader() {
        val mapped = InetAddress.getByName("::ffff:203.0.113.9")
        val header = SocksSplitProxy.encodeSocksUdpHeader(mapped, 443)
        assertEquals(SocksSplitProxy.ATYP_IPV4.toInt(), header[3].toInt() and 0xff)
        assertEquals(4 + 4 + 2, header.size)
        assertArrayEquals(byteArrayOf(203.toByte(), 0, 113, 9), header.copyOfRange(4, 8))
        assertEquals(443, ((header[8].toInt() and 0xff) shl 8) or (header[9].toInt() and 0xff))
    }

    @Test
    fun closesExtraClientsWhenSessionCapIsFull() {
        SocksSplitProxy(pipelineSocksPort = 1).use { proxy ->
            val held = ArrayList<Socket>(SocksSplitProxy.MAX_SESSIONS)
            try {
                repeat(SocksSplitProxy.MAX_SESSIONS) {
                    val client = Socket()
                    client.tcpNoDelay = true
                    client.connect(InetSocketAddress("127.0.0.1", proxy.port), 2_000)
                    client.soTimeout = 5_000
                    held.add(client)
                }
                // Give accept loop time to acquire every session slot.
                Thread.sleep(200)

                Socket().use { extra ->
                    extra.tcpNoDelay = true
                    extra.connect(InetSocketAddress("127.0.0.1", proxy.port), 2_000)
                    extra.soTimeout = 1_000
                    // Cap full: proxy accepts then immediately closes without a worker.
                    val read = runCatching { extra.getInputStream().read() }.getOrDefault(-1)
                    assertEquals(-1, read)
                }
            } finally {
                held.forEach { runCatching { it.close() } }
            }
        }
    }
}

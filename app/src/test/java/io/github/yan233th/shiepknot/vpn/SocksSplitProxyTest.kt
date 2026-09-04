package io.github.yan233th.shiepknot.vpn

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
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
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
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
    fun udpAssociateDirectRoundTrip() {
        // Echo UDP server on loopback.
        DatagramSocket(0, InetAddress.getByName("127.0.0.1")).use { echo ->
            val executor = Executors.newSingleThreadExecutor()
            executor.execute {
                val buffer = ByteArray(2048)
                val packet = DatagramPacket(buffer, buffer.size)
                echo.receive(packet)
                echo.send(DatagramPacket(packet.data, packet.offset, packet.length, packet.socketAddress))
            }

            SocksSplitProxy(pipelineSocksPort = 1).use { proxy ->
                // pipeline port unused for pure UDP associate path
                Socket("127.0.0.1", proxy.port).use { control ->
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
                        clientUdp.send(
                            DatagramPacket(
                                framed,
                                framed.size,
                                InetSocketAddress("127.0.0.1", bindPort),
                            ),
                        )
                        val replyBuffer = ByteArray(2048)
                        val reply = DatagramPacket(replyBuffer, replyBuffer.size)
                        clientUdp.soTimeout = 3000
                        clientUdp.receive(reply)
                        // SOCKS UDP header + payload
                        assertTrue(reply.length > 10)
                        val body = reply.data.copyOfRange(reply.offset + 10, reply.offset + reply.length)
                        assertArrayEquals(payload, body)
                    }
                }
            }
            executor.shutdownNow()
            executor.awaitTermination(1, TimeUnit.SECONDS)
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

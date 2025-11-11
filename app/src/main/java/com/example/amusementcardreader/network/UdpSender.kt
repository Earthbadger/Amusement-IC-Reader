package com.example.amusementcardreader.network

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException

object UdpSender {
    const val TAG = "UdpSender"
    const val SEGATOOLS_DEFAULT_PORT = 5364

    // MODIFIED: Default host for Segatools to use UDP Broadcast.
    var segatoolsHost: String = "255.255.255.255"

    suspend fun sendPacket(
        host: String = segatoolsHost,
        port: Int = SEGATOOLS_DEFAULT_PORT,
        data: ByteArray
    ): Pair<Boolean, String> {
        return withContext(Dispatchers.IO) {
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket()
                // IMPORTANT: Enable broadcasting on the socket
                socket.broadcast = true

                val address = InetAddress.getByName(host) // For "255.255.255.255"
                val packet = DatagramPacket(data, data.size, address, port)

                socket.send(packet)
                Log.i(
                    TAG,
                    "UDP Broadcast packet sent to $host:$port, length ${data.size}: ${
                        data.joinToString("") { "%02x".format(it) }
                    }"
                )
                // ACK handling for broadcast is tricky, as the response would be unicast.
                // For now, assuming success if send doesn't throw.
                Pair(true, "UDP Broadcast Packet sent successfully to $host:$port.")

            } catch (e: Exception) {
                Log.e(TAG, "Error sending UDP broadcast packet to $host:$port", e)
                Pair(false, "Error sending UDP broadcast packet: ${e.localizedMessage}")
            } finally {
                socket?.close()
            }
        }
    }
}

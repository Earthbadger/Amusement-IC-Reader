package com.example.amusementcardreader.network

import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder

object SegApiPacketBuilder {
    const val TAG = "SegApiPacketBuilder"

    // MODIFIED: Default Group and Device ID based on your working test client
    private const val DEFAULT_SENDER_GROUP_ID: Byte = 1
    private const val DEFAULT_SENDER_DEVICE_ID: Byte = 99 // This app's device ID

    // Packet IDs (from documentation)
    const val PACKET_ID_TEST_BUTTON: Byte = 0x16.toByte() // New
    const val PACKET_ID_READ_FELICA: Byte = 0x19.toByte()
    const val PACKET_ID_READ_AIME_MIFARE: Byte = 0x1A.toByte()

    /**
     * Creates a "Test Button" (0x16) packet.
     * @param groupId The Group ID this packet belongs to.
     * @param deviceId The Device ID of the sender (this app).
     */
    fun createTestButtonPacket(groupId: Byte = DEFAULT_SENDER_GROUP_ID, deviceId: Byte = DEFAULT_SENDER_DEVICE_ID): ByteArray {
        val payload = ByteArray(0) // No payload for Test Button
        return buildPacket(PACKET_ID_TEST_BUTTON, groupId, deviceId, payload)
    }

    fun createReadFeliCaPacket(cardIdHex: String, groupId: Byte = DEFAULT_SENDER_GROUP_ID, deviceId: Byte = DEFAULT_SENDER_DEVICE_ID): ByteArray? {
        if (cardIdHex.length != 16) {
            Log.e(TAG, "Invalid FeliCa ID length for packet 0x19. Expected 16 hex chars, got ${cardIdHex.length}")
            return null
        }
        val payload = hexStringToByteArray(cardIdHex)
        if (payload.size != 8) {
            Log.e(TAG, "FeliCa ID payload conversion error. Expected 8 bytes, got ${payload.size}")
            return null
        }
        return buildPacket(PACKET_ID_READ_FELICA, groupId, deviceId, payload)
    }

    fun createReadAimeMifarePacket(cardIdHex: String, groupId: Byte = DEFAULT_SENDER_GROUP_ID, deviceId: Byte = DEFAULT_SENDER_DEVICE_ID): ByteArray? {
        if (cardIdHex.length > 32 || cardIdHex.length % 2 != 0) {
            Log.e(TAG, "Invalid Aime/MIFARE ID length for packet 0x1A. Max 32 hex chars, even length, got ${cardIdHex.length}")
            return null
        }
        val payload = hexStringToByteArray(cardIdHex)
        return buildPacket(PACKET_ID_READ_AIME_MIFARE, groupId, deviceId, payload)
    }

    private fun buildPacket(packetId: Byte, groupId: Byte, deviceId: Byte, payload: ByteArray): ByteArray {
        val payloadLength = payload.size.toByte()
        val bufferSize = 4 + payload.size
        val buffer = ByteBuffer.allocate(bufferSize)
        buffer.order(ByteOrder.BIG_ENDIAN)
        buffer.put(packetId)
        buffer.put(groupId)
        buffer.put(deviceId)
        buffer.put(payloadLength)
        buffer.put(payload)
        return buffer.array()
    }

    private fun hexStringToByteArray(hex: String): ByteArray {
        val cleanHex = hex.replace(" ", "")
        check(cleanHex.length % 2 == 0) { "Hex string must have an even length" }
        return ByteArray(cleanHex.length / 2) { i ->
            cleanHex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }
}

package com.example.amusementcardreader.network

import android.util.Log
import com.google.gson.Gson
import com.google.gson.JsonSyntaxException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.io.IOException
import java.nio.charset.StandardCharsets

// Data classes matching the SpiceTools API documentation
data class MySpiceRequest(
    val id: Long,
    val module: String,
    val function: String,
    val params: List<Any>
)

data class MySpiceResponse(
    val id: Long,
    val errors: List<String>,
    val data: Any?
)

object Spice2xApiClient {
    private const val TAG = "Spice2xApiClient"
    const val DEFAULT_PORT = 1337 // Default to the port you usually use
    private const val TIMEOUT_MS = 10000 // Timeout for connection and reads

    var host: String = "127.0.0.1"
        private set
    var port: Int = DEFAULT_PORT
        private set

    private val gson = Gson()

    fun updateTarget(newHost: String, newPort: Int? = null) {
        host = newHost.trim().ifBlank { "127.0.0.1" }
        port = newPort ?: this.port
        Log.i(TAG, "Spice2X API target updated to: $host:$port")
    }

    suspend fun sendCardInsertRequest(playerIndex: Int, cardId: String): Pair<MySpiceResponse?, String> {
        val requestId = System.currentTimeMillis() % 100000 // Simple example for ID
        val request = MySpiceRequest(
            id = requestId,
            module = "card",
            function = "insert",
            params = listOf(playerIndex, cardId)
        )
        return sendRequest(request)
    }

    /**
     * testConnection now sends a specific card.insert request for testing,
     * matching the example provided by the user.
     */
    suspend fun testConnection(): Pair<MySpiceResponse?, String> {
        // Using the specific card insert request for the test button
        val testRequestId = 1L // Match the ID from your example
        val testPlayerIndex = 0
        val testCardId = "E004010000000000"

        val request = MySpiceRequest(
            id = testRequestId,
            module = "card",
            function = "insert",
            params = listOf(testPlayerIndex, testCardId)
        )
        Log.d(TAG, "Attempting TEST connection by sending card.insert ($testCardId for P$testPlayerIndex) to $host:$port")
        return sendRequest(request)
    }

    private suspend fun sendRequest(request: MySpiceRequest): Pair<MySpiceResponse?, String> {
        return withContext(Dispatchers.IO) {
            var clientSocket: Socket? = null
            val logPrefix = "Spice2X ($host:$port) [ID: ${request.id}]"

            try {
                Log.d(TAG, "$logPrefix: Attempting to connect for ${request.module}.${request.function}...")
                clientSocket = Socket()
                clientSocket.connect(InetSocketAddress(host, port), TIMEOUT_MS)
                clientSocket.soTimeout = TIMEOUT_MS // Set read timeout
                Log.d(TAG, "$logPrefix: Connected for ${request.module}.${request.function}.")

                val outputStream: OutputStream = clientSocket.getOutputStream()
                val inputStream: InputStream = clientSocket.getInputStream()

                val jsonRequest = gson.toJson(request)
                Log.d(TAG, "$logPrefix: Sending: $jsonRequest")

                // Write JSON string UTF-8 encoded
                outputStream.write(jsonRequest.toByteArray(StandardCharsets.UTF_8))
                // Write NULL terminator (0x00)
                outputStream.write(0)
                outputStream.flush()
                Log.d(TAG, "$logPrefix: Sent JSON with NULL terminator.")

                // Read response until NULL terminator
                val responseBuffer = mutableListOf<Byte>()
                var byteRead: Int
                Log.d(TAG, "$logPrefix: Reading response...")
                while (inputStream.read().also { byteRead = it } != 0) { // Read until 0x00
                    if (byteRead == -1) { // End of stream before NULL terminator
                        Log.w(TAG, "$logPrefix: End of stream reached before NULL terminator.")
                        return@withContext Pair(null, "Error: Connection closed by server prematurely.")
                    }
                    responseBuffer.add(byteRead.toByte())
                }
                val responseJson = String(responseBuffer.toByteArray(), StandardCharsets.UTF_8)
                Log.d(TAG, "$logPrefix: Received JSON: $responseJson")

                if (responseJson.isNotBlank()) {
                    try {
                        val spiceResponse = gson.fromJson(responseJson, MySpiceResponse::class.java)

                        if (spiceResponse.errors.isNotEmpty()) {
                            val errorsString = spiceResponse.errors.joinToString("; ")
                            Log.w(TAG, "$logPrefix: Server returned errors for ${request.module}.${request.function}: $errorsString. Full response: $responseJson")
                            Pair(spiceResponse, "Server error(s): $errorsString")
                        } else {
                            Log.i(TAG, "$logPrefix: Success for ${request.module}.${request.function}. Response data: ${spiceResponse.data}")
                            Pair(spiceResponse, "Success")
                        }
                    } catch (e: JsonSyntaxException) {
                        Log.e(TAG, "$logPrefix: JSON parsing error for ${request.module}.${request.function}: ${e.message}. Response was: $responseJson", e)
                        Pair(null, "Error: Invalid JSON response from server.")
                    }
                } else {
                    Log.w(TAG, "$logPrefix: Empty response from server for ${request.module}.${request.function}.")
                    Pair(null, "Error: Empty response from server.")
                }
            } catch (e: SocketTimeoutException) {
                Log.e(TAG, "$logPrefix: Connection/Read timed out for ${request.module}.${request.function}: ${e.message}", e)
                Pair(null, "Error: Connection to $host:$port timed out.")
            } catch (e: IOException) {
                Log.e(TAG, "$logPrefix: Communication I/O error for ${request.module}.${request.function}: ${e.message}", e)
                Pair(null, "Error: Could not connect to $host:$port. (${e.javaClass.simpleName})")
            } catch (e: Exception) {
                Log.e(TAG, "$logPrefix: Unexpected communication error for ${request.module}.${request.function}: ${e.message}", e)
                Pair(null, "Error: An unexpected issue occurred. ${e.localizedMessage}")
            } finally {
                try {
                    clientSocket?.close()
                    Log.d(TAG, "$logPrefix: Socket closed for ${request.module}.${request.function}.")
                } catch (e: IOException) {
                    Log.e(TAG, "$logPrefix: Error closing socket resources for ${request.module}.${request.function}: ${e.message}", e)
                }
            }
        }
    }
}

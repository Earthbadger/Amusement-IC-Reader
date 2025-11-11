package com.example.amusementcardreader

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.NfcA
import android.nfc.tech.NfcF
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.amusementcardreader.network.BsnkCardLookupResponse
import com.example.amusementcardreader.network.RetrofitClient
import com.example.amusementcardreader.network.SegApiPacketBuilder
import com.example.amusementcardreader.network.Spice2xApiClient
import com.example.amusementcardreader.network.UdpSender
// MySpiceResponse is used as the type of responseObject
import com.example.amusementcardreader.network.MySpiceResponse

import com.google.android.material.card.MaterialCardView
import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    private var nfcAdapter: NfcAdapter? = null
    private lateinit var nfcStatusTextView: TextView
    private lateinit var cardIdTextView: TextView
    private lateinit var apiResponseContainer: LinearLayout
    private lateinit var progressBar: ProgressBar
    private lateinit var resultsScrollView: ScrollView
    private lateinit var mainCardTypeImageView: ImageView
    private lateinit var modeSpinner: Spinner
    private lateinit var sendTestButton: Button
    private lateinit var settingsButton: Button
    private lateinit var testSpice2xConnectionButton: Button

    private var pendingIntent: PendingIntent? = null
    private var intentFiltersArray: Array<IntentFilter>? = null
    private var techListsArray: Array<Array<String>>? = null

    private val gson: Gson by lazy { Gson() }

    enum class OperatingMode {
        IDENTIFIER,
        SEGATOOLS,
        SPICE2X
    }
    private var currentMode: OperatingMode = OperatingMode.IDENTIFIER

    private val PREFS_NAME = "AmusementCardReaderPrefs"
    private val KEY_SPICE2X_HOST = "spice2x_host_ip"
    private val KEY_SPICE2X_PORT = "spice2x_port"
    private lateinit var sharedPreferences: SharedPreferences

    companion object {
        const val TAG = "NFC_DEBUG"
        const val API_TAG = "API_CALL"
        const val CARD_IMAGE_DEBUG_TAG = "CardImageDebug"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        nfcStatusTextView = findViewById(R.id.nfcStatusTextView)
        cardIdTextView = findViewById(R.id.cardIdTextView)
        apiResponseContainer = findViewById(R.id.apiResponseContainer)
        progressBar = findViewById(R.id.progressBar)
        resultsScrollView = findViewById(R.id.resultsScrollView)
        mainCardTypeImageView = findViewById(R.id.mainCardTypeImageView)
        modeSpinner = findViewById(R.id.modeSpinner)
        sendTestButton = findViewById(R.id.sendTestButton)
        settingsButton = findViewById(R.id.settingsButton)
        testSpice2xConnectionButton = findViewById(R.id.testSpice2xConnectionButton)

        sharedPreferences = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedHost = sharedPreferences.getString(KEY_SPICE2X_HOST, "127.0.0.1") ?: "127.0.0.1"
        val savedPort = sharedPreferences.getInt(KEY_SPICE2X_PORT, Spice2xApiClient.DEFAULT_PORT)
        Spice2xApiClient.updateTarget(savedHost, savedPort)
        Log.d(TAG, "Initial Spice2X target set to: ${Spice2xApiClient.host}:${Spice2xApiClient.port}")

        settingsButton.setOnClickListener {
            showSettingsDialog()
        }

        testSpice2xConnectionButton.setOnClickListener {
            performSpice2xConnectionTest()
        }

        val modes = arrayOf("Card Identifier", "Segatools (Broadcast)", "Spice2x (TCP)")
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, modes)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        modeSpinner.adapter = adapter
        modeSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>, view: View?, position: Int, id: Long) {
                currentMode = when (position) {
                    0 -> OperatingMode.IDENTIFIER
                    1 -> OperatingMode.SEGATOOLS
                    2 -> OperatingMode.SPICE2X
                    else -> OperatingMode.IDENTIFIER
                }
                apiResponseContainer.removeAllViews()
                mainCardTypeImageView.visibility = View.GONE
                resultsScrollView.visibility = View.GONE
                cardIdTextView.text = "Card ID will appear here"
                nfcStatusTextView.text = "NFC Ready. Tap card for ${modes[position]}."
                Log.d(TAG, "Operating mode switched to: $currentMode")

                sendTestButton.visibility = if (currentMode == OperatingMode.SEGATOOLS) View.VISIBLE else View.GONE
                testSpice2xConnectionButton.visibility = if (currentMode == OperatingMode.SPICE2X) View.VISIBLE else View.GONE
            }
            override fun onNothingSelected(parent: AdapterView<*>) {}
        }
        sendTestButton.visibility = if (currentMode == OperatingMode.SEGATOOLS) View.VISIBLE else View.GONE
        testSpice2xConnectionButton.visibility = if (currentMode == OperatingMode.SPICE2X) View.VISIBLE else View.GONE


        nfcAdapter = NfcAdapter.getDefaultAdapter(this)
        if (nfcAdapter == null) {
            nfcStatusTextView.text = "NFC is NOT supported"
            Toast.makeText(this, "NFC is not supported.", Toast.LENGTH_LONG).show()
            modeSpinner.isEnabled = false
            sendTestButton.isEnabled = false
            settingsButton.isEnabled = false
            testSpice2xConnectionButton.isEnabled = false
            return
        }

        if (nfcAdapter?.isEnabled == false) {
            nfcStatusTextView.text = "NFC is Disabled. Enable in Settings."
        } else {
            nfcStatusTextView.text = "NFC Ready. Tap card for ${modes[modeSpinner.selectedItemPosition]}."
        }

        val intentNFC = Intent(this, javaClass).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        pendingIntent = PendingIntent.getActivity(this, 0, intentNFC, flags)
        val techIntentFilter = IntentFilter(NfcAdapter.ACTION_TECH_DISCOVERED)
        intentFiltersArray = arrayOf(techIntentFilter)
        techListsArray = arrayOf(arrayOf(NfcF::class.java.name), arrayOf(NfcA::class.java.name))
    }

    private fun showSettingsDialog() {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_settings, null)
        val spiceHostEditText = dialogView.findViewById<EditText>(R.id.spiceHostEditText)
        val spicePortEditText = dialogView.findViewById<EditText>(R.id.spicePortEditText)

        spiceHostEditText.setText(Spice2xApiClient.host)
        spicePortEditText.setText(Spice2xApiClient.port.toString())

        AlertDialog.Builder(this)
            .setTitle("Spice2X Server Settings")
            .setView(dialogView)
            .setPositiveButton("Save") { dialog, _ ->
                val newHost = spiceHostEditText.text.toString().trim()
                val newPortStr = spicePortEditText.text.toString().trim()
                var newPort: Int? = null
                var isPortValid = true

                if (newPortStr.isNotBlank()) {
                    try {
                        newPort = newPortStr.toInt()
                        if (newPort !in 1..65535) {
                            Toast.makeText(this, "Port must be between 1 and 65535.", Toast.LENGTH_SHORT).show()
                            isPortValid = false
                        }
                    } catch (e: NumberFormatException) {
                        Toast.makeText(this, "Invalid port number format.", Toast.LENGTH_SHORT).show()
                        isPortValid = false
                    }
                } else {
                    newPort = Spice2xApiClient.DEFAULT_PORT
                    Log.d(TAG, "Port field was blank, defaulting to $newPort")
                }

                if (newHost.isNotBlank() && isPortValid && newPort != null) {
                    Spice2xApiClient.updateTarget(newHost, newPort)
                    sharedPreferences.edit()
                        .putString(KEY_SPICE2X_HOST, newHost)
                        .putInt(KEY_SPICE2X_PORT, newPort)
                        .apply()
                    Toast.makeText(this, "Spice2X target updated to: $newHost:$newPort", Toast.LENGTH_SHORT).show()
                    Log.d(TAG, "Spice2X target updated via dialog to: $newHost:$newPort")
                    dialog.dismiss()
                } else if (newHost.isBlank()) {
                    Toast.makeText(this, "Host IP cannot be empty.", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel") { dialog, _ ->
                dialog.dismiss()
            }
            .show()
    }

    private fun performSpice2xConnectionTest() {
        if (currentMode != OperatingMode.SPICE2X) {
            Toast.makeText(this, "Switch to Spice2X mode to test connection.", Toast.LENGTH_SHORT).show()
            return
        }

        nfcStatusTextView.text = "Testing Spice2X connection to ${Spice2xApiClient.host}:${Spice2xApiClient.port}..."
        progressBar.visibility = View.VISIBLE
        apiResponseContainer.removeAllViews()
        mainCardTypeImageView.visibility = View.GONE
        resultsScrollView.visibility = View.GONE

        CoroutineScope(Dispatchers.IO).launch {
            val (responseObject, message) = Spice2xApiClient.testConnection()

            withContext(Dispatchers.Main) {
                progressBar.visibility = View.GONE
                val title = "Spice2X Connection Test"

                val isConnectionOkay = !message.startsWith("Error: Connection to") &&
                        !message.startsWith("Error: Could not connect to") &&
                        !message.startsWith("Error: An unexpected issue occurred") &&
                        !message.startsWith("Error: Connection closed by server prematurely") && // Added this check
                        !message.startsWith("Error: Invalid JSON response from server") && // Added this check
                        responseObject != null

                if (isConnectionOkay && responseObject != null) { // responseObject check is a bit redundant due to above but safe
                    if (responseObject.errors.isNotEmpty()) {
                        val errorsString = responseObject.errors.joinToString("; ")
                        nfcStatusTextView.text = "Spice2X Test: Server Error(s)"
                        addMessageCard(title, "Connected to ${Spice2xApiClient.host}:${Spice2xApiClient.port}\nServer reported error(s): $errorsString", "error_spice")
                        Log.w(API_TAG, "Spice2X Connection Test - Server Reachable but reported errors: $errorsString. Full Response: $responseObject")
                    } else {
                        val responseData = responseObject.data?.toString() ?: "No specific data in response."
                        nfcStatusTextView.text = "Spice2X Test: Connection OK"
                        addMessageCard(title, "Successfully connected to ${Spice2xApiClient.host}:${Spice2xApiClient.port}\nServer Response Data: $responseData", "info_spice")
                        Log.i(API_TAG, "Spice2X Connection Test - Server Reachable. Message: $message. Response Data: $responseData. Full Response: $responseObject")
                    }
                } else {
                    nfcStatusTextView.text = "Spice2X Test: FAILED"
                    addMessageCard(title, "Failed to connect or get valid response from ${Spice2xApiClient.host}:${Spice2xApiClient.port}\nDetails: $message", "error_spice")
                    Log.e(API_TAG, "Spice2X Connection Test Error: $message. Raw Response Object if any: $responseObject")
                }
                resultsScrollView.visibility = View.VISIBLE
            }
        }
    }


    override fun onResume() {
        super.onResume()
        nfcAdapter?.enableForegroundDispatch(this, pendingIntent, intentFiltersArray, techListsArray)
        Log.d(TAG, "Foreground dispatch enabled")
        if (nfcAdapter?.isEnabled == true) {
            val currentModeName = modeSpinner.selectedItem?.toString() ?: currentMode.name
            nfcStatusTextView.text = "NFC Ready. Tap card for $currentModeName."
        } else if (nfcAdapter != null) {
            nfcStatusTextView.text = "NFC is Disabled. Enable in Settings."
        }
    }

    override fun onPause() {
        super.onPause()
        nfcAdapter?.disableForegroundDispatch(this)
        Log.d(TAG, "Foreground dispatch disabled")
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        Log.d(TAG, "onNewIntent triggered! Action: ${intent.action}")

        if (NfcAdapter.ACTION_TECH_DISCOVERED == intent.action && intent.hasExtra(NfcAdapter.EXTRA_TAG)) {
            val currentModeName = modeSpinner.selectedItem?.toString() ?: currentMode.name
            Toast.makeText(this, "NFC Tag Discovered for $currentModeName!", Toast.LENGTH_SHORT).show()

            val tag: Tag? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(NfcAdapter.EXTRA_TAG, Tag::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(NfcAdapter.EXTRA_TAG)
            }

            apiResponseContainer.removeAllViews()
            mainCardTypeImageView.visibility = View.GONE
            resultsScrollView.visibility = View.GONE

            if (tag != null) {
                processNfcTag(tag)
            } else {
                cardIdTextView.text = "Error: Tag not found"
                nfcStatusTextView.text = "Error: Tag not found"
                progressBar.visibility = View.GONE
            }
        }
    }

    private fun processNfcTag(tag: Tag) {
        cardIdTextView.text = "Processing..."
        progressBar.visibility = View.VISIBLE

        val tagIdBytes = tag.id
        val tagIdHex = tagIdBytes.joinToString("") { "%02x".format(it) }.uppercase()

        Log.d(TAG, "Tag technologies: ${tag.techList.joinToString(", ")}")
        Log.d(TAG, "Current mode for processing: $currentMode, Card ID from tag: $tagIdHex")

        runOnUiThread {
            cardIdTextView.text = tagIdHex
            var techType = "Unknown Tech"
            if (tag.techList.any { it == NfcF::class.java.name }) techType = "FeliCa-based"
            else if (tag.techList.any { it == NfcA::class.java.name }) techType = "NfcA-based"
            nfcStatusTextView.text = "Card Scanned ($techType). Mode: $currentMode"
        }

        when (currentMode) {
            OperatingMode.IDENTIFIER -> {
                CoroutineScope(Dispatchers.IO).launch {
                    callBsnkApiAndDisplay(tagIdHex)
                }
            }
            OperatingMode.SEGATOOLS -> {
                val isFeliCa = tag.techList.any { it == NfcF::class.java.name }
                val packetData: ByteArray? = if (isFeliCa && tagIdHex.length == 16) {
                    Log.d(TAG, "Segatools: FeliCa, creating 0x19 packet.")
                    SegApiPacketBuilder.createReadFeliCaPacket(tagIdHex)
                } else if (tag.techList.any { it == NfcA::class.java.name }) {
                    Log.d(TAG, "Segatools: NfcA, creating 0x1A packet with UID: $tagIdHex.")
                    SegApiPacketBuilder.createReadAimeMifarePacket(tagIdHex)
                } else {
                    Log.w(TAG, "Card type not FeliCa or NfcA for Segatools packet.")
                    null
                }

                if (packetData != null) {
                    CoroutineScope(Dispatchers.IO).launch {
                        callSegatoolsUdp(packetData, "Card: $tagIdHex")
                    }
                } else {
                    runOnUiThread {
                        progressBar.visibility = View.GONE
                        addMessageCard("Segatools Error", "Could not build packet for $tagIdHex", "error_segatools_packet")
                        resultsScrollView.visibility = View.VISIBLE
                        nfcStatusTextView.text = "Segatools: Packet error for $tagIdHex"
                    }
                }
            }
            OperatingMode.SPICE2X -> {
                if (tagIdHex.length == 16) { // Common length for FeliCa IDm
                    CoroutineScope(Dispatchers.IO).launch {
                        callSpice2xApi(playerIndex = 0, cardIdForSpice = tagIdHex)
                    }
                } else {
                    val errorMsg = "Spice2x: Card ID '$tagIdHex' is not the expected 16-char hex format."
                    Log.e(TAG, errorMsg)
                    runOnUiThread {
                        progressBar.visibility = View.GONE
                        addMessageCard("Spice2x Error", errorMsg, "error_spice_format")
                        resultsScrollView.visibility = View.VISIBLE
                        nfcStatusTextView.text = "Spice2x: ID Format Error"
                    }
                }
            }
        }
    }

    private suspend fun callBsnkApiAndDisplay(cardId: String) {
        withContext(Dispatchers.Main) {
            nfcStatusTextView.text = "Looking up card with bsnk.me..."
            progressBar.visibility = View.VISIBLE
        }
        try {
            val response = RetrofitClient.instance.lookupCard(cardId)
            if (response.isSuccessful && response.body() != null) {
                val bsnkData = response.body()!!
                withContext(Dispatchers.Main) {
                    progressBar.visibility = View.GONE
                    nfcStatusTextView.text = "Card Info Received (bsnk.me)"
                    updateMainCardImage(bsnkData)
                    displayApiResponse(bsnkData)
                    resultsScrollView.visibility = View.VISIBLE
                }
            } else {
                Log.e(API_TAG, "BSNK API Error or empty body: ${response.code()} - ${response.message()} - ${response.errorBody()?.string()}")
                withContext(Dispatchers.Main) {
                    progressBar.visibility = View.GONE
                    addMessageCard("BSNK API Error", "Failed to fetch details. Code: ${response.code()}", "error_bsnk")
                    resultsScrollView.visibility = View.VISIBLE
                    nfcStatusTextView.text = "Error fetching from bsnk.me"
                }
            }
        } catch (e: Exception) {
            Log.e(API_TAG, "BSNK API Call Exception for $cardId", e)
            withContext(Dispatchers.Main) {
                progressBar.visibility = View.GONE
                addMessageCard("Network Error (BSNK)", "Failed to connect to bsnk.me: ${e.localizedMessage}", "error_network")
                resultsScrollView.visibility = View.VISIBLE
                nfcStatusTextView.text = "Network Error (bsnk.me)"
            }
        }
    }

    private suspend fun callSegatoolsUdp(packetData: ByteArray, logMessagePrefix: String) {
        Log.d(API_TAG, "$logMessagePrefix - Attempting to send UDP packet to Segatools")
        withContext(Dispatchers.Main) {
            apiResponseContainer.removeAllViews()
            mainCardTypeImageView.visibility = View.GONE
            resultsScrollView.visibility = View.GONE
            nfcStatusTextView.text = "Sending to Segatools (UDP Broadcast)..."
            progressBar.visibility = View.VISIBLE
        }

        val (success, message) = UdpSender.sendPacket(data = packetData)

        withContext(Dispatchers.Main) {
            progressBar.visibility = View.GONE
            val messageTitle = "Segatools UDP (Broadcast)"
            if (success) {
                Log.i(API_TAG, "$logMessagePrefix - Segatools UDP Send Success: $message")
                nfcStatusTextView.text = "$logMessagePrefix: Sent to Segatools"
                addMessageCard(messageTitle, "$logMessagePrefix: Packet Sent.\n$message", "info_segatools")
            } else {
                Log.e(API_TAG, "$logMessagePrefix - Segatools UDP Send Error: $message")
                nfcStatusTextView.text = "$logMessagePrefix: Send Error"
                addMessageCard(messageTitle, "$logMessagePrefix: Error: $message\nIs Segatools running & firewall allowing UDP on port ${UdpSender.SEGATOOLS_DEFAULT_PORT}?", "error_segatools")
            }
            resultsScrollView.visibility = View.VISIBLE
        }
    }

    private fun sendSegatoolsTestButtonCommand() {
        if (currentMode != OperatingMode.SEGATOOLS) {
            Toast.makeText(this, "Switch to Segatools mode to send Test command.", Toast.LENGTH_SHORT).show()
            return
        }
        val packetData = SegApiPacketBuilder.createTestButtonPacket()
        CoroutineScope(Dispatchers.IO).launch {
            callSegatoolsUdp(packetData, "Test Button (0x16)")
        }
    }

    private suspend fun callSpice2xApi(playerIndex: Int, cardIdForSpice: String) {
        withContext(Dispatchers.Main) {
            nfcStatusTextView.text = "Sending to Spice2x (P${playerIndex + 1}) at ${Spice2xApiClient.host}:${Spice2xApiClient.port}..."
            progressBar.visibility = View.VISIBLE
        }

        val (responseObject, message) = Spice2xApiClient.sendCardInsertRequest(playerIndex, cardIdForSpice)

        withContext(Dispatchers.Main) {
            progressBar.visibility = View.GONE
            // Check if the overall operation was successful (connection + API call didn't report errors)
            val isApiCallSuccessful = responseObject != null && responseObject.errors.isNullOrEmpty() && message == "Success"

            if (isApiCallSuccessful) {
                val responseData = responseObject?.data // data can be null or any type
                Log.i(API_TAG, "Spice2x Success (P${playerIndex + 1}): Message: $message. Response Data: $responseData")
                nfcStatusTextView.text = "Spice2x: Card Insert OK (P${playerIndex + 1})"
                addMessageCard("Spice2x Success (P${playerIndex + 1})", "Card ID: $cardIdForSpice\nServer: $message\nData: ${responseData?.toString() ?: "N/A"}", "info_spice")
            } else {
                val errorDetails = if (responseObject != null && responseObject.errors.isNotEmpty()) {
                    responseObject.errors.joinToString("; ")
                } else {
                    message // Fallback to the general message from sendRequest (e.g., "Connection timed out", "Invalid JSON")
                }
                Log.e(API_TAG, "Spice2x Error (P${playerIndex + 1}): $errorDetails. Full Response Object: $responseObject")
                nfcStatusTextView.text = "Spice2x: Card Insert FAILED (P${playerIndex + 1})"
                addMessageCard("Spice2x Error (P${playerIndex + 1})", "Card ID: $cardIdForSpice\nDetails: $errorDetails", "error_spice")
            }
            resultsScrollView.visibility = View.VISIBLE
        }
    }

    private fun updateMainCardImage(data: BsnkCardLookupResponse) {
        if (currentMode != OperatingMode.IDENTIFIER) {
            mainCardTypeImageView.visibility = View.GONE
            return
        }
        var imageKeyForMainDisplay: String? = null
        val idsLowercaseKeys = data.ids?.keys?.map { it.lowercase() } ?: emptyList()
        var aiccCompanyForImage: String? = null
        try {
            if (data.info != null && data.info.isJsonObject) {
                val infoObject = data.info.asJsonObject
                if (infoObject.has("aicc") && infoObject.get("aicc").isJsonObject) {
                    val aiccObject = infoObject.getAsJsonObject("aicc")
                    if (aiccObject.has("company") && aiccObject.get("company").isJsonPrimitive) {
                        aiccCompanyForImage = aiccObject.get("company")?.asString?.lowercase()
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(CARD_IMAGE_DEBUG_TAG, "Error extracting company for image from AICC info: ${e.localizedMessage}", e)
        }

        Log.d(CARD_IMAGE_DEBUG_TAG, "updateMainCardImage - Raw Type: ${data.type}, AICC Company: $aiccCompanyForImage, ID Keys: $idsLowercaseKeys")

        imageKeyForMainDisplay = when {
            aiccCompanyForImage == "sega" -> "sega"
            aiccCompanyForImage == "bandai namco amusement" || aiccCompanyForImage == "bandai" || aiccCompanyForImage == "namco" || aiccCompanyForImage == "bng" -> "bng"
            aiccCompanyForImage == "konami" -> "konami"
            idsLowercaseKeys.contains("sega") -> "sega"
            idsLowercaseKeys.any { it == "bng" || it == "bandai" || it == "namco" || it == "banapassport" || it == "banapass" } -> "bng"
            idsLowercaseKeys.contains("konami") -> "konami"
            idsLowercaseKeys.any { it == "aicc" || it == "0008" } -> "card_type"
            data.type?.lowercase() == "felica" || data.type?.lowercase() == "idm" -> "felica"
            data.type?.lowercase() == "mifare" -> "mifare"
            else -> data.type?.lowercase()
        }

        Log.d(CARD_IMAGE_DEBUG_TAG, "UpdateMainCardImage - Determined Image Key: $imageKeyForMainDisplay")

        val imageResId = when (imageKeyForMainDisplay) {
            "sega" -> R.drawable.aime_card_front
            "bng" -> R.drawable.aime_card_front
            "konami" -> R.drawable.aime_card_front
            "felica" -> R.drawable.aime_card_front
            "mifare" -> R.drawable.ic_amusement_ic_logo
            "card_type" -> R.drawable.ic_amusement_ic_logo
            else -> null
        }
        if (imageResId != null) {
            try {
                mainCardTypeImageView.setImageResource(imageResId)
                mainCardTypeImageView.visibility = View.VISIBLE
            } catch (e: Exception) {
                Log.e(CARD_IMAGE_DEBUG_TAG, "Error setting image resource for $imageKeyForMainDisplay: ${e.localizedMessage}", e)
                mainCardTypeImageView.visibility = View.GONE
            }
        } else {
            mainCardTypeImageView.visibility = View.GONE
        }
    }

    private fun displayApiResponse(data: BsnkCardLookupResponse) {
        if (currentMode != OperatingMode.IDENTIFIER) return
        apiResponseContainer.removeAllViews()
        val inflater = LayoutInflater.from(this)
        var userFriendlyCardType: String? = null
        var cardTypeIconKey: String = "card_type"
        val idsLowercaseKeys = data.ids?.keys?.map { it.lowercase() } ?: emptyList()
        var aiccCompany: String? = null
        try {
            if (data.info != null && data.info.isJsonObject) {
                val infoObject = data.info.asJsonObject
                if (infoObject.has("aicc") && infoObject.get("aicc").isJsonObject) {
                    val aiccObject = infoObject.getAsJsonObject("aicc")
                    if (aiccObject.has("company") && aiccObject.get("company").isJsonPrimitive) {
                        aiccCompany = aiccObject.get("company")?.asString?.lowercase()
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(API_TAG, "Error extracting company from AICC info for display: ${e.localizedMessage}", e)
        }

        when {
            aiccCompany == "sega" -> { userFriendlyCardType = if (idsLowercaseKeys.any { it == "bng" || it == "banapassport" }) "Aime / Banapassport" else "Aime Card"; cardTypeIconKey = "sega" }
            aiccCompany == "bandai namco amusement" || aiccCompany == "bandai" || aiccCompany == "namco" || aiccCompany == "bng" -> { userFriendlyCardType = "Banapassport"; cardTypeIconKey = "bng" }
            aiccCompany == "konami" -> { userFriendlyCardType = "e-Amusement Pass"; cardTypeIconKey = "konami" }
            idsLowercaseKeys.contains("sega") -> { userFriendlyCardType = "Aime Card (from ID)"; cardTypeIconKey = "sega" }
            idsLowercaseKeys.any { it == "bng" || it == "bandai" || it == "namco" || it == "banapassport" || it == "banapass" } -> { userFriendlyCardType = "Banapassport (from ID)"; cardTypeIconKey = "bng" }
            idsLowercaseKeys.contains("konami") -> { userFriendlyCardType = if (idsLowercaseKeys.any { it == "aicc" || it == "0008" }) "Amusement IC (Konami ID)" else "e-Amusement Pass (from ID)"; cardTypeIconKey = if (idsLowercaseKeys.any { it == "aicc" || it == "0008" }) "card_type" else "konami" }
            idsLowercaseKeys.any { it == "aicc" || it == "0008" } -> { userFriendlyCardType = "Amusement IC (Generic)"; cardTypeIconKey = "card_type" }
            else -> {
                userFriendlyCardType = data.type?.let {
                    when (it.lowercase()) {
                        "idm" -> "FeliCa (Generic IDm)"
                        "felica" -> "FeliCa Card"
                        "mifare" -> "MIFARE Card"
                        else -> it.replaceFirstChar { char -> if (char.isLowerCase()) char.titlecase() else char.toString() }
                    }
                }
                cardTypeIconKey = data.type?.lowercase() ?: "generic_card"
            }
        }
        userFriendlyCardType?.let { type -> addInfoCard(inflater, "Card Type", type, cardTypeIconKey) }

        if (!data.errors.isNullOrEmpty()) {
            val errorMessages = data.errors.joinToString("\n") { itemsList ->
                try {
                    if (itemsList.size >= 2) "${itemsList[0]}: ${itemsList[1]}" else itemsList.joinToString(": ")
                } catch (e: Exception) {
                    Log.e(API_TAG, "Error parsing bsnk.me error item: $itemsList", e)
                    "Error parsing notice"
                }
            }
            addInfoCard(inflater, "bsnk.me Notice(s)", errorMessages, "error_bsnk")
        }
        data.ids?.takeIf { it.isNotEmpty() }?.forEach { (idType, idValue) ->
            addInfoCard(inflater, idType.toDisplayCase(), idValue.formatAsSpacedGroups(), idType.lowercase())
        }

        if (data.info != null && data.info.isJsonObject) {
            data.info.asJsonObject.entrySet()?.forEach { entry ->
                val infoKey = entry.key
                val infoJsonElement = entry.value
                val prettyJson = gson.newBuilder().setPrettyPrinting().create().toJson(infoJsonElement)
                addInfoCard(inflater, "Info: ${infoKey.uppercase()}", prettyJson, "info_${infoKey.lowercase()}")
            }
        }
    }

    private fun addInfoCard(inflater: LayoutInflater, title: String, value: String, iconKey: String?) {
        val cardView = inflater.inflate(R.layout.item_id_card, apiResponseContainer, false) as MaterialCardView
        val titleTextView = cardView.findViewById<TextView>(R.id.cardInfoTypeTextView)
        val valueTextView = cardView.findViewById<TextView>(R.id.cardInfoValueTextView)
        val iconImageView = cardView.findViewById<ImageView>(R.id.itemIconImageView)
        titleTextView.text = title
        valueTextView.text = value
        val iconResId = when (iconKey?.lowercase()) {
            "sega" -> R.drawable.aime_card_front
            "bng" -> R.drawable.aime_card_front
            "konami" -> R.drawable.aime_card_front
            "felica", "idm" -> R.drawable.aime_card_front
            "mifare" -> R.drawable.ic_amusement_ic_logo
            "card_type", "aicc", "0008" -> R.drawable.ic_amusement_ic_logo
            "error", "error_bsnk", "error_network", "error_segatools", "error_segatools_packet", "error_spice", "error_spice_format" -> R.drawable.ic_error_icon // Ensure ic_error_icon exists
            "info_common", "info_aicc", "info_idm", "info_pmm", "info_cardid", "info_felica", "info_segatools", "info_spice", "info" -> R.drawable.ic_info_icon // Ensure ic_info_icon exists
            else -> R.drawable.ic_amusement_ic_logo
        }
        try {
            iconImageView.setImageResource(iconResId)
            iconImageView.visibility = View.VISIBLE
        } catch (e: Exception) {
            Log.w(TAG, "Could not set icon resource for key '$iconKey' (ID: $iconResId): ${e.localizedMessage}")
            iconImageView.visibility = View.GONE
        }
        apiResponseContainer.addView(cardView)
    }

    private fun addMessageCard(title: String, message: String, iconKey: String?) {
        addInfoCard(LayoutInflater.from(this), title, message, iconKey)
    }

    private fun String.formatAsSpacedGroups(groupSize: Int = 4, separator: String = " "): String {
        if (this.isBlank()) return this
        return this.chunked(groupSize).joinToString(separator)
    }

    private fun String.toDisplayCase(): String {
        if (this.isBlank()) return this
        return when (this.lowercase()) {
            "idm" -> "IDm (FeliCa)"
            "aicc" -> "AICC (Amusement IC)"
            "0008" -> "System Code (Amusement IC)"
            "konami" -> "Konami ID"
            "eamusement" -> "e-Amusement ID"
            "bng", "bandai", "namco", "banapassport", "banapass" -> "Banapassport ID"
            "sega" -> "Aime ID"
            "felica" -> "FeliCa ID"
            "mifare" -> "MIFARE UID"
            else -> this.replace("_", " ").split(" ")
                .joinToString(" ") { it.replaceFirstChar { char -> if (char.isLowerCase()) char.titlecase() else char.toString() } }
        }
    }
}

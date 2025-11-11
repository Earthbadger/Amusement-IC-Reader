package com.example.amusementcardreader.network

import com.google.gson.JsonElement

// Request structure for Spice2x
data class Spice2xRequest(
    val id: Long,
    val module: String,
    val function: String,
    val params: List<Any>
)

// Response structure from Spice2x
data class Spice2xResponse(
    val id: Long,
    val errors: List<String>,
    val data: JsonElement // Using JsonElement for flexibility in parsing response data
)

// While not directly serialized, this helps structure parameters for card.insert
data class CardInsertParams(
    val playerIndex: Int, // 0 for P1, 1 for P2
    val cardId: String    // Expected to be a 16-character hex string
)


package com.example.amusementcardreader.network

import com.google.gson.JsonElement
import com.google.gson.annotations.SerializedName

/**
 * Data class representing the expected JSON response structure from the card.bsnk.me API.
 */
data class BsnkCardLookupResponse(
    @SerializedName("type") // e.g., "felica", "mifare", "aicc" - General type
    val type: String?,

    @SerializedName("ids") // A map of different ID types found for the card
    val ids: Map<String, String>?, // Example: {"sega": "...", "konami": "...", "aicc": "..."}

    @SerializedName("info") // Contains more detailed, potentially nested, information
    val info: JsonElement?, // Using JsonElement for flexibility, or define specific nested data classes

    @SerializedName("errors") // A list of error/notice messages from the API
    val errors: List<List<String>>? // Example: [["code", "message"], ["warning", "details"]]
)

// You can define more specific data classes for parts of the 'info' object if needed
// For example, if 'info' contains an 'aicc' object:
// data class AiccInfo(
//    @SerializedName("company")
//    val company: String?,
//    @SerializedName("card_id_printed")
//    val cardIdPrinted: String?,
//    // ... other AICC specific fields
// )
//
// And then in BsnkCardLookupResponse, 'info' could potentially be more typed if 'aicc' is always present,
// or you'd parse 'info' as JsonElement and then selectively convert parts of it.
// For simplicity and based on how MainActivity was using it (casting to JsonObject and getting "company"),
// JsonElement for 'info' is a flexible starting point.

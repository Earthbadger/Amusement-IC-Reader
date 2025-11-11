package com.example.amusementcardreader.network

import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path // Changed from @Query to @Path

interface BsnkApiService {

    /**
     * Looks up card information from the bsnk.me API.
     * API Documentation: GET /card/{card}
     */
    @GET("card/{card_id_param}") // Use a distinct parameter name for the path segment
    suspend fun lookupCard(
        @Path("card_id_param") cardId: String // This 'cardId' (method param) will be injected into {card_id_param}
    ): Response<BsnkCardLookupResponse>
}


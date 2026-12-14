package com.phonedoctor.plus.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ImeiLookupResult(val modelMatch: String)

/** Sends the IMEI only to the configured Phone Doctor server; provider keys stay server-side. */
object ImeiLookup {
    suspend fun lookup(
        server: String,
        token: String?,
        imei: String,
        detectedModel: String,
        detectedManufacturer: String,
    ): Result<ImeiLookupResult> = withContext(Dispatchers.IO) {
        if (!PhysicalAssessmentStore.isValidImei(imei)) {
            return@withContext Result.failure(Exception("IMEI checksum is invalid"))
        }
        runCatching {
            val response = Api.lookupImeiModel(server, token, imei, detectedModel, detectedManufacturer)
            ImeiLookupResult(response.modelMatch)
        }
    }
}

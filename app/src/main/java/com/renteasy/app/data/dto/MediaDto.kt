package com.renteasy.app.data.dto

/** Request body for `POST /media/upload-url`. */
data class MediaUploadUrlRequest(
    val kind: String,
    val contentType: String,
    val sizeBytes: Long,
    val propertyId: String? = null
)

/** Request body for `POST /media/finalize`. */
data class MediaFinalizeRequest(
    val objectKey: String,
    val propertyId: String? = null
)

/** Request body for `POST /verifications/upload-url`. */
data class VerificationUploadUrlRequest(
    val slot: String,
    val contentType: String,
    val sizeBytes: Long
)

/** Request body for `POST /verifications/finalize`. */
data class VerificationFinalizeRequest(
    val objectKey: String,
    val slot: String
)

/** Response data for both `/media/upload-url` and `/verifications/upload-url`. */
data class SignedUploadDto(
    val uploadUrl: String? = null,
    val method: String? = null,
    val objectKey: String? = null,
    val publicUrl: String? = null,
    val expiresInSeconds: Long? = null
)

/** Response data for `POST /media/finalize`. */
data class MediaFinalizeDto(
    val objectKey: String? = null,
    val publicUrl: String? = null
)

/** Response data for `POST /verifications/finalize`. */
data class VerificationFinalizeDto(
    val objectKey: String? = null,
    val status: String? = null
)

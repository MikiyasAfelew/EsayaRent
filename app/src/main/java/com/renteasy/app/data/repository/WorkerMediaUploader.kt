package com.renteasy.app.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.renteasy.app.data.api.MediaApi
import com.renteasy.app.data.dto.MediaFinalizeRequest
import com.renteasy.app.data.dto.MediaUploadUrlRequest
import com.renteasy.app.data.dto.VerificationFinalizeRequest
import com.renteasy.app.data.dto.VerificationUploadUrlRequest
import com.renteasy.app.data.network.IdTokenProvider
import com.renteasy.app.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Uploads public media (avatars, property photos) and private verification documents
 * to Supabase Storage through the Cloudflare Worker's signed-URL endpoints.
 *
 * No new images are written as Base64 in Firestore or sent to Firebase Storage.
 */
@Singleton
class WorkerMediaUploader @Inject constructor(
    private val mediaApi: MediaApi,
    private val okHttpClient: OkHttpClient,
    private val tokenProvider: IdTokenProvider,
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    /**
     * Uploads a user avatar, finalizes it via the Worker (which updates `users/{uid}.avatarUrl`),
     * and returns the public HTTPS URL.
     */
    suspend fun uploadAvatar(uriString: String): String = withContext(ioDispatcher) {
        val token = requireBearerToken()
        val payload = prepareImagePayload(Uri.parse(uriString), maxDimension = 1024, jpegQuality = 85)

        val uploadEnvelope = mediaApi.createMediaUploadUrl(
            authorization = token,
            request = MediaUploadUrlRequest(
                kind = "AVATAR",
                contentType = payload.contentType,
                sizeBytes = payload.bytes.size.toLong(),
                propertyId = null
            )
        )
        val uploadData = uploadEnvelope.data
            ?.takeIf { uploadEnvelope.ok }
            ?: throw Exception(uploadEnvelope.error?.message ?: "Failed to prepare avatar upload.")
        val uploadUrl = uploadData.uploadUrl?.takeIf { it.isNotBlank() }
            ?: throw Exception("Worker did not return a signed upload URL.")
        val objectKey = uploadData.objectKey?.takeIf { it.isNotBlank() }
            ?: throw Exception("Worker did not return an object key.")

        putBytes(uploadUrl, payload.bytes, payload.contentType)

        val finalizeEnvelope = mediaApi.finalizeMedia(
            authorization = token,
            request = MediaFinalizeRequest(objectKey = objectKey, propertyId = null)
        )
        val publicUrl = finalizeEnvelope.data?.publicUrl
            ?.takeIf { finalizeEnvelope.ok && it.isNotBlank() }
            ?: throw Exception(finalizeEnvelope.error?.message ?: "Failed to finalize avatar upload.")
        publicUrl
    }

    /**
     * Uploads a photo for an **existing** Firestore property owned by the signed-in user.
     * The Worker appends the returned public URL to `properties/{propertyId}.images`.
     */
    suspend fun uploadPropertyPhoto(propertyId: String, uriString: String): String =
        withContext(ioDispatcher) {
            val token = requireBearerToken()
            val payload = prepareImagePayload(Uri.parse(uriString), maxDimension = 1600, jpegQuality = 82)

            val uploadEnvelope = mediaApi.createMediaUploadUrl(
                authorization = token,
                request = MediaUploadUrlRequest(
                    kind = "PROPERTY_PHOTO",
                    contentType = payload.contentType,
                    sizeBytes = payload.bytes.size.toLong(),
                    propertyId = propertyId
                )
            )
            val uploadData = uploadEnvelope.data
                ?.takeIf { uploadEnvelope.ok }
                ?: throw Exception(uploadEnvelope.error?.message ?: "Failed to prepare photo upload.")
            val uploadUrl = uploadData.uploadUrl?.takeIf { it.isNotBlank() }
                ?: throw Exception("Worker did not return a signed upload URL.")
            val objectKey = uploadData.objectKey?.takeIf { it.isNotBlank() }
                ?: throw Exception("Worker did not return an object key.")

            putBytes(uploadUrl, payload.bytes, payload.contentType)

            val finalizeEnvelope = mediaApi.finalizeMedia(
                authorization = token,
                request = MediaFinalizeRequest(objectKey = objectKey, propertyId = propertyId)
            )
            val publicUrl = finalizeEnvelope.data?.publicUrl
                ?.takeIf { finalizeEnvelope.ok && it.isNotBlank() }
                ?: throw Exception(finalizeEnvelope.error?.message ?: "Failed to finalize photo upload.")
            publicUrl
        }

    /**
     * Uploads a private verification document (`ID_FRONT`, `ID_BACK`, `SELFIE`, `OWNERSHIP_PROOF`)
     * to Supabase's private bucket via the Worker. Returns the stored private `objectKey`.
     */
    suspend fun uploadVerificationDocument(slot: String, uri: Uri): String =
        withContext(ioDispatcher) {
            val token = requireBearerToken()
            val payload = prepareImagePayload(uri, maxDimension = 1600, jpegQuality = 85)

            val uploadEnvelope = mediaApi.createVerificationUploadUrl(
                authorization = token,
                request = VerificationUploadUrlRequest(
                    slot = slot,
                    contentType = payload.contentType,
                    sizeBytes = payload.bytes.size.toLong()
                )
            )
            val uploadData = uploadEnvelope.data
                ?.takeIf { uploadEnvelope.ok }
                ?: throw Exception(uploadEnvelope.error?.message ?: "Failed to prepare document upload.")
            val uploadUrl = uploadData.uploadUrl?.takeIf { it.isNotBlank() }
                ?: throw Exception("Worker did not return a signed upload URL.")
            val objectKey = uploadData.objectKey?.takeIf { it.isNotBlank() }
                ?: throw Exception("Worker did not return an object key.")

            putBytes(uploadUrl, payload.bytes, payload.contentType)

            val finalizeEnvelope = mediaApi.finalizeVerification(
                authorization = token,
                request = VerificationFinalizeRequest(objectKey = objectKey, slot = slot)
            )
            if (!finalizeEnvelope.ok) {
                throw Exception(finalizeEnvelope.error?.message ?: "Failed to finalize document upload.")
            }
            finalizeEnvelope.data?.objectKey?.takeIf { it.isNotBlank() } ?: objectKey
        }

    private suspend fun requireBearerToken(): String {
        val token = tokenProvider.idToken()?.takeIf { it.isNotBlank() }
            ?: throw Exception("Please sign in to upload images.")
        return "Bearer $token"
    }

    private fun putBytes(uploadUrl: String, bytes: ByteArray, contentType: String) {
        if (!uploadUrl.startsWith("https://", ignoreCase = true)) {
            throw Exception("Upload URL must use HTTPS.")
        }
        val request = Request.Builder()
            .url(uploadUrl)
            .put(bytes.toRequestBody(contentType.toMediaType()))
            .header("Content-Type", contentType)
            .build()
        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw Exception("Image upload failed (HTTP ${response.code}).")
            }
        }
    }

    private fun prepareImagePayload(
        uri: Uri,
        maxDimension: Int,
        jpegQuality: Int
    ): ImagePayload {
        val resolver = context.contentResolver
        val rawMime = resolver.getType(uri)?.lowercase()
        val rawBytes = resolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw Exception("Cannot read selected image.")

        // Keep original bytes if already a supported type and within the Worker's 5 MiB limit.
        if (rawMime in ALLOWED_CONTENT_TYPES && rawBytes.size <= MAX_UPLOAD_BYTES) {
            return ImagePayload(bytes = rawBytes, contentType = rawMime!!)
        }

        // Otherwise downsample and re-encode as JPEG so it fits within 5 MiB and allowed MIME types.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        val inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDimension)
        val decoded = BitmapFactory.decodeByteArray(
            rawBytes,
            0,
            rawBytes.size,
            BitmapFactory.Options().apply { this.inSampleSize = inSampleSize }
        ) ?: throw Exception("Failed to decode selected image.")

        val scaled = if (decoded.width > maxDimension || decoded.height > maxDimension) {
            val scale = maxDimension.toFloat() / maxOf(decoded.width, decoded.height)
            Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * scale).toInt().coerceAtLeast(1),
                (decoded.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else {
            decoded
        }

        var quality = jpegQuality
        var output: ByteArray
        do {
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, baos)
            output = baos.toByteArray()
            quality -= 10
        } while (output.size > MAX_UPLOAD_BYTES && quality >= 30)

        if (output.size > MAX_UPLOAD_BYTES) {
            throw Exception("Selected image is too large to upload.")
        }
        return ImagePayload(bytes = output, contentType = "image/jpeg")
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxDimension: Int): Int {
        var inSampleSize = 1
        if (width > maxDimension || height > maxDimension) {
            val halfWidth = width / 2
            val halfHeight = height / 2
            while ((halfWidth / inSampleSize) >= maxDimension &&
                (halfHeight / inSampleSize) >= maxDimension
            ) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }

    private data class ImagePayload(
        val bytes: ByteArray,
        val contentType: String
    )

    private companion object {
        const val MAX_UPLOAD_BYTES = 5 * 1024 * 1024
        val ALLOWED_CONTENT_TYPES = setOf("image/jpeg", "image/png", "image/webp")
    }
}

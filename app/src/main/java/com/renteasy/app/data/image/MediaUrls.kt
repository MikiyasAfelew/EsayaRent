package com.renteasy.app.data.image

/**
 * Centralized rules for classifying image strings.
 *
 * The app only writes remote URLs from Supabase. Legacy Base64 strings may still be read from
 * Firestore until the migration completes, but they must never be treated as uploadable images.
 */
object MediaUrls {
    fun isRemoteUrl(value: String): Boolean =
        value.startsWith("https://", ignoreCase = true) ||
            value.startsWith("http://", ignoreCase = true)

    fun isLegacyBase64(value: String): Boolean =
        value.startsWith("data:image/", ignoreCase = true)

    fun isLocalUri(value: String): Boolean =
        value.startsWith("content://", ignoreCase = true) ||
            value.startsWith("file://", ignoreCase = true) ||
            value.startsWith("file:/", ignoreCase = true)
}

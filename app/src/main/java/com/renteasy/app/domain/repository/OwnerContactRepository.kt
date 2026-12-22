package com.renteasy.app.domain.repository

/**
 * Looks up owner contact details outside the public property documents.
 *
 * Phone numbers must never be written to `properties/{id}` because those
 * documents are readable by guests. The implementation is expected to read a
 * Firestore location that is protected by server-side security rules.
 */
interface OwnerContactRepository {

    /**
     * Returns the owner's phone for an authenticated caller, or null when the
     * caller is a guest, the owner has no phone, or access is denied.
     */
    suspend fun getOwnerPhone(ownerId: String): Result<String?>

    /**
     * Removes the legacy `ownerPhone` field from properties owned by the
     * signed-in user. Older app versions wrote the phone into the public
     * property document, so this is a best-effort, idempotent cleanup.
     */
    suspend fun removeLegacyOwnerPhoneFields(): Result<Int>
}

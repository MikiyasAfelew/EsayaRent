package com.renteasy.app.data.network

import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/** Supplies the Firebase ID token sent as `Authorization: Bearer <token>` to the Worker. */
interface IdTokenProvider {
    suspend fun idToken(forceRefresh: Boolean = false): String?
}

@Singleton
class FirebaseIdTokenProvider @Inject constructor(
    private val auth: FirebaseAuth
) : IdTokenProvider {
    override suspend fun idToken(forceRefresh: Boolean): String? {
        val user = auth.currentUser ?: return null
        return user.getIdToken(forceRefresh).await().token
    }
}

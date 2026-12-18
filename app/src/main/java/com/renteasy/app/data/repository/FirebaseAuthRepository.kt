package com.renteasy.app.data.repository

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.renteasy.app.domain.model.User
import com.google.firebase.auth.FirebaseAuth.AuthStateListener
import com.renteasy.app.domain.model.UserVerificationLevel
import com.renteasy.app.domain.repository.AuthRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FirebaseAuthRepository @Inject constructor(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
    private val mediaUploader: WorkerMediaUploader,
    @ApplicationContext private val context: Context
) : AuthRepository {

    private val _currentUser = MutableStateFlow<User?>(null)
    override val currentUser: StateFlow<User?> = _currentUser.asStateFlow()
    
    override val hasUserSession: Boolean
        get() = auth.currentUser != null

    private var userListenerRegistration: com.google.firebase.firestore.ListenerRegistration? = null

    @Volatile
    private var isSignUpInProgress = false

    init {
        auth.addAuthStateListener { firebaseAuth ->
            // Do not sign out the newly created user while signUp is writing the
            // profile and sending the verification email.
            if (isSignUpInProgress) return@addAuthStateListener

            val firebaseUser = firebaseAuth.currentUser
            if (firebaseUser == null) {
                userListenerRegistration?.remove()
                userListenerRegistration = null
                _currentUser.value = null
            } else {
                if (firebaseUser.isEmailVerified) {
                    fetchUserDetails(firebaseUser.uid)
                } else {
                    auth.signOut()
                    userListenerRegistration?.remove()
                    userListenerRegistration = null
                    _currentUser.value = null
                }
            }
        }
    }

    private fun fetchUserDetails(uid: String) {
        userListenerRegistration?.remove()
        userListenerRegistration = firestore.collection("users").document(uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                if (snapshot != null && snapshot.exists()) {
                    try {
                        val levelStr = snapshot.getString("verificationLevel") ?: "BASIC"
                        val level = try { 
                            UserVerificationLevel.valueOf(levelStr) 
                        } catch (e: Exception) { 
                            UserVerificationLevel.BASIC 
                        }

                        val user = User(
                            id = uid,
                            fullName = snapshot.getString("fullName") ?: "Unknown",
                            email = snapshot.getString("email"),
                            phone = snapshot.getString("phone") ?: "",
                            location = snapshot.getString("location"),
                            avatarUrl = snapshot.getString("avatarUrl"),
                            isOwner = snapshot.getBoolean("isOwner") ?: false,
                            isAdmin = snapshot.getBoolean("isAdmin") ?: false,
                            verificationLevel = level
                        )
                        _currentUser.value = user
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
            }
    }


    override suspend fun signIn(email: String, password: String): Result<Unit> {
        return try {
            val result = auth.signInWithEmailAndPassword(email, password).await()
            val user = result.user
            if (user != null && !user.isEmailVerified) {
                // Sign out immediately if email is not verified
                auth.signOut()
                return Result.failure(Exception("EMAIL_NOT_VERIFIED"))
            }
            Result.success(Unit)
        } catch (e: FirebaseAuthInvalidUserException) {
            Result.failure(Exception("USER_NOT_FOUND"))
        } catch (e: FirebaseAuthInvalidCredentialsException) {
            Result.failure(Exception("WRONG_PASSWORD"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun signUp(
        fullName: String,
        email: String,
        phone: String,
        password: String,
        isOwner: Boolean
    ): Result<Unit> {
        return try {
            isSignUpInProgress = true
            val cleanName = fullName.trim()
            val cleanEmail = email.trim()
            val cleanPhone = phone.trim()

            val result = auth.createUserWithEmailAndPassword(cleanEmail, password).await()
            val firebaseUser = result.user ?: throw Exception("User creation failed")

            val userMap = hashMapOf(
                "fullName" to cleanName,
                "email" to cleanEmail,
                "phone" to cleanPhone,
                "isOwner" to isOwner,
                "verificationLevel" to "BASIC",
                "joinedAt" to System.currentTimeMillis()
            )

            try {
                // Send the verification email before writing the profile so a failure
                // can cleanly roll back the Auth account without leaving a profile.
                sendVerificationEmailWithRetry(firebaseUser)
                firestore.collection("users").document(firebaseUser.uid).set(userMap).await()
            } catch (setupError: Exception) {
                // Roll back the new Auth account so a failed signup never leaves an
                // orphan account that blocks retrying with the same email.
                try {
                    firebaseUser.delete().await()
                } catch (deleteError: Exception) {
                    android.util.Log.w("FirebaseAuthRepo", "Could not roll back Auth user: ${deleteError.message}")
                }
                throw setupError
            }

            // Sign out so the unverified user cannot enter the app.
            auth.signOut()
            _currentUser.value = null

            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(Exception(signUpErrorMessage(e), e))
        } finally {
            isSignUpInProgress = false
        }
    }

    private suspend fun sendVerificationEmailWithRetry(user: FirebaseUser) {
        var lastError: Exception? = null
        repeat(3) { attempt ->
            try {
                user.sendEmailVerification().await()
                return
            } catch (e: Exception) {
                lastError = e
                if (attempt < 2) delay(1000L * (attempt + 1))
            }
        }
        throw lastError ?: Exception("Failed to send verification email")
    }

    private fun signUpErrorMessage(error: Exception): String {
        return when (error) {
            is FirebaseAuthUserCollisionException ->
                "This email is already registered. Try signing in instead."
            is FirebaseAuthWeakPasswordException ->
                "Password is too weak. Use at least 6 characters."
            is FirebaseAuthInvalidCredentialsException ->
                "Please enter a valid email address."
            is FirebaseNetworkException ->
                "Network error. Check your internet connection and try again."
            is FirebaseFirestoreException ->
                "Could not save your profile. Check your connection and try again."
            else -> error.message ?: "Registration failed. Please try again."
        }
    }

    override suspend fun sendPasswordResetEmail(email: String): Result<Unit> {
        return try {
            auth.sendPasswordResetEmail(email).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun sendEmailVerification(): Result<Unit> {
        return try {
            auth.currentUser?.sendEmailVerification()?.await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun isEmailVerified(): Boolean {
        auth.currentUser?.reload()?.await()
        return auth.currentUser?.isEmailVerified ?: false
    }

    override suspend fun signOut() {
        auth.signOut()
    }

    override suspend fun updateProfile(fullName: String, phone: String, location: String): Result<Unit> {
        return try {
            val user = auth.currentUser ?: throw Exception("User not authenticated")
            val updates = mapOf<String, Any>(
                "fullName" to fullName,
                "phone" to phone,
                "location" to location
            )
            firestore.collection("users").document(user.uid).update(updates).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun uploadAvatar(uri: String): Result<String> {
        return try {
            auth.currentUser ?: throw Exception("User not authenticated")
            // Upload to Supabase Storage via the Worker, which also updates users/{uid}.avatarUrl.
            val finalUrl = mediaUploader.uploadAvatar(uri)
            Result.success(finalUrl)
        } catch (e: Exception) {
            android.util.Log.e("FirebaseAuthRepo", "Avatar upload failed: ${e.message}", e)
            Result.failure(e)
        }
    }

    override suspend fun updateVerificationLevel(level: com.renteasy.app.domain.model.UserVerificationLevel): Result<Unit> {
        return try {
            val user = auth.currentUser ?: throw Exception("User not authenticated")
            val updates = mapOf<String, Any>(
                "verificationLevel" to level.name
            )
            firestore.collection("users").document(user.uid).update(updates).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

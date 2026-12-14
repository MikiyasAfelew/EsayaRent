package com.renteasy.app.data.session

import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Minimal session contract used by local stores that must be scoped to a signed-in user. */
interface SessionProvider {
    val userId: StateFlow<String?>
}

@Singleton
class FirebaseSessionProvider @Inject constructor(
    private val auth: FirebaseAuth
) : SessionProvider {

    private val _userId = MutableStateFlow(auth.currentUser?.uid)
    override val userId: StateFlow<String?> = _userId.asStateFlow()

    init {
        auth.addAuthStateListener { firebaseAuth ->
            _userId.value = firebaseAuth.currentUser?.uid
        }
    }
}

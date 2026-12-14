package com.renteasy.app.data

import com.renteasy.app.data.local.FavoriteDao
import com.renteasy.app.data.local.FavoriteEntity
import com.renteasy.app.data.session.SessionProvider
import com.renteasy.app.di.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Room-backed favourites, scoped to the signed-in user.
 *
 * Favourites survive restarts while the user stays signed in and are cleared on logout so
 * another account on the same device can never see them.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class FavoritesManager @Inject constructor(
    private val favoriteDao: FavoriteDao,
    private val sessionProvider: SessionProvider,
    @IoDispatcher ioDispatcher: CoroutineDispatcher
) {
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val toggleMutex = Mutex()

    val favoriteIds: StateFlow<Set<String>> = sessionProvider.userId
        .flatMapLatest { userId ->
            if (userId == null) {
                flowOf(emptyList())
            } else {
                favoriteDao.observeIds(userId)
            }
        }
        .map { it.toSet() }
        .stateIn(scope, SharingStarted.Eagerly, emptySet())

    init {
        scope.launch {
            var previousUserId: String? = null
            var hasResolvedSession = false
            sessionProvider.userId.collect { userId ->
                // FirebaseAuth.currentUser can be null for a moment while a persisted
                // session is restored. Only a real signed-in -> signed-out transition
                // must wipe favourites, so the very first emission is never treated as
                // a logout.
                if (hasResolvedSession && previousUserId != null && userId == null) {
                    favoriteDao.clearAll()
                }
                previousUserId = userId
                hasResolvedSession = true
            }
        }
    }

    suspend fun toggleFavorite(propertyId: String) {
        val userId = sessionProvider.userId.value ?: return
        toggleMutex.withLock {
            if (favoriteDao.isFavorite(userId, propertyId)) {
                favoriteDao.delete(userId, propertyId)
            } else {
                favoriteDao.insert(FavoriteEntity(propertyId = propertyId, userId = userId))
            }
        }
    }
}

package com.renteasy.app.di

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.ktx.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase
import com.renteasy.app.data.repository.FirebaseAuthRepository
import com.renteasy.app.data.repository.FirebasePropertyRepository
import com.renteasy.app.data.repository.FirebaseBookingRepository
import com.renteasy.app.data.repository.FirebaseOwnerContactRepository
import com.renteasy.app.data.network.ConnectivityNetworkMonitor
import com.renteasy.app.data.network.FirebaseIdTokenProvider
import com.renteasy.app.data.network.IdTokenProvider
import com.renteasy.app.data.network.NetworkMonitor
import com.renteasy.app.data.repository.WorkerPaymentRepository
import com.renteasy.app.data.repository.WorkerReviewRepository
import com.renteasy.app.data.session.FirebaseSessionProvider
import com.renteasy.app.data.session.PendingPaymentStore
import com.renteasy.app.data.session.SessionProvider
import com.renteasy.app.data.session.SharedPrefsPendingPaymentStore
import com.renteasy.app.domain.repository.BookingRepository
import com.renteasy.app.domain.repository.AuthRepository
import com.renteasy.app.domain.repository.OwnerContactRepository
import com.renteasy.app.domain.repository.PaymentRepository
import com.renteasy.app.domain.repository.PropertyRepository
import com.renteasy.app.domain.repository.ReviewRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindAuthRepository(
        firebaseAuthRepository: FirebaseAuthRepository
    ): AuthRepository

    @Binds
    @Singleton
    abstract fun bindPropertyRepository(
        firebasePropertyRepository: FirebasePropertyRepository
    ): PropertyRepository

    @Binds
    @Singleton
    abstract fun bindBookingRepository(
        firebaseBookingRepository: FirebaseBookingRepository
    ): BookingRepository

    @Binds
    @Singleton
    abstract fun bindOwnerContactRepository(
        firebaseOwnerContactRepository: FirebaseOwnerContactRepository
    ): OwnerContactRepository

    @Binds
    @Singleton
    abstract fun bindSessionProvider(
        firebaseSessionProvider: FirebaseSessionProvider
    ): SessionProvider

    @Binds
    @Singleton
    abstract fun bindNetworkMonitor(
        connectivityNetworkMonitor: ConnectivityNetworkMonitor
    ): NetworkMonitor

    @Binds
    @Singleton
    abstract fun bindPaymentRepository(
        workerPaymentRepository: WorkerPaymentRepository
    ): PaymentRepository

    @Binds
    @Singleton
    abstract fun bindReviewRepository(
        workerReviewRepository: WorkerReviewRepository
    ): ReviewRepository

    @Binds
    @Singleton
    abstract fun bindPendingPaymentStore(
        sharedPrefsPendingPaymentStore: SharedPrefsPendingPaymentStore
    ): PendingPaymentStore

    @Binds
    @Singleton
    abstract fun bindIdTokenProvider(
        firebaseIdTokenProvider: FirebaseIdTokenProvider
    ): IdTokenProvider
}

@Module
@InstallIn(SingletonComponent::class)
object FirebaseModule {

    @Provides
    @Singleton
    fun provideFirebaseAuth(): FirebaseAuth = Firebase.auth

    @Provides
    @Singleton
    fun provideFirebaseFirestore(): FirebaseFirestore = Firebase.firestore

    @Provides
    @IoDispatcher
    fun provideIoDispatcher(): CoroutineDispatcher = Dispatchers.IO
}

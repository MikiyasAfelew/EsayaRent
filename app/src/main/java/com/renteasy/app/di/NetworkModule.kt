package com.renteasy.app.di

import com.renteasy.app.data.api.AdminApiService
import com.renteasy.app.data.api.ChapaApiService
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideChapaApiService(): ChapaApiService {
        val retrofit = Retrofit.Builder()
            .baseUrl("https://api.chapa.co/")
            .addConverterFactory(GsonConverterFactory.create())
            .build()

        return retrofit.create(ChapaApiService::class.java)
    }

    @Provides
    @Singleton
    fun provideAdminApiService(): AdminApiService {
        val retrofit = Retrofit.Builder()
            .baseUrl("https://renteasy-worker.workers.dev/")
            .addConverterFactory(GsonConverterFactory.create())
            .build()

        return retrofit.create(AdminApiService::class.java)
    }
}

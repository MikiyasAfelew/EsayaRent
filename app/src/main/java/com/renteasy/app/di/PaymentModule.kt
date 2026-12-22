package com.renteasy.app.di

import com.google.gson.Gson
import com.renteasy.app.BuildConfig
import com.renteasy.app.data.api.BookingStatusApi
import com.renteasy.app.data.api.ListingPaymentApi
import com.renteasy.app.data.api.MediaApi
import com.renteasy.app.data.api.MessagesApi
import com.renteasy.app.data.api.PaymentApi
import com.renteasy.app.data.api.ReviewApi
import com.renteasy.app.domain.model.PaymentPollingConfig
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object PaymentModule {

    @Provides
    @Singleton
    fun providePaymentPollingConfig(): PaymentPollingConfig = PaymentPollingConfig()

    @Provides
    @Singleton
    fun provideGson(): Gson = Gson()

    @Provides
    @Singleton
    fun providePaymentHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    @Provides
    @Singleton
    fun providePaymentRetrofit(client: OkHttpClient): Retrofit {
        val rawBaseUrl = BuildConfig.PAYMENT_API_BASE_URL.trim()
        val baseUrl = if (rawBaseUrl.endsWith("/")) rawBaseUrl else "$rawBaseUrl/"
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
    }

    @Provides
    @Singleton
    fun providePaymentApi(retrofit: Retrofit): PaymentApi = retrofit.create(PaymentApi::class.java)

    @Provides
    @Singleton
    fun provideReviewApi(retrofit: Retrofit): ReviewApi = retrofit.create(ReviewApi::class.java)

    @Provides
    @Singleton
    fun provideBookingStatusApi(retrofit: Retrofit): BookingStatusApi =
        retrofit.create(BookingStatusApi::class.java)

    @Provides
    @Singleton
    fun provideMediaApi(retrofit: Retrofit): MediaApi = retrofit.create(MediaApi::class.java)

    @Provides
    @Singleton
    fun provideListingPaymentApi(retrofit: Retrofit): ListingPaymentApi =
        retrofit.create(ListingPaymentApi::class.java)

    @Provides
    @Singleton
    fun provideMessagesApi(retrofit: Retrofit): MessagesApi =
        retrofit.create(MessagesApi::class.java)
}

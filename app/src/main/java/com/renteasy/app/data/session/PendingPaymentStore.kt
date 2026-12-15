package com.renteasy.app.data.session

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The minimum needed to resume payment verification after the process is killed.
 * It is only a hint: the Worker/Firestore remain the source of truth.
 */
data class PendingPayment(
    val txRef: String,
    val propertyId: String,
    val userId: String,
    val expectedAmount: Int,
    val currency: String,
    val createdAt: Long = System.currentTimeMillis()
)

interface PendingPaymentStore {
    fun get(): PendingPayment?
    fun save(pending: PendingPayment)
    fun clear()
}

@Singleton
class SharedPrefsPendingPaymentStore @Inject constructor(
    @ApplicationContext context: Context
) : PendingPaymentStore {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun get(): PendingPayment? {
        val txRef = prefs.getString(KEY_TX_REF, null)?.takeIf { it.isNotBlank() } ?: return null
        val propertyId = prefs.getString(KEY_PROPERTY_ID, null)?.takeIf { it.isNotBlank() } ?: return null
        val userId = prefs.getString(KEY_USER_ID, null)?.takeIf { it.isNotBlank() } ?: return null
        return PendingPayment(
            txRef = txRef,
            propertyId = propertyId,
            userId = userId,
            expectedAmount = prefs.getInt(KEY_AMOUNT, 0),
            currency = prefs.getString(KEY_CURRENCY, "ETB") ?: "ETB",
            createdAt = prefs.getLong(KEY_CREATED_AT, 0L)
        )
    }

    override fun save(pending: PendingPayment) {
        prefs.edit()
            .putString(KEY_TX_REF, pending.txRef)
            .putString(KEY_PROPERTY_ID, pending.propertyId)
            .putString(KEY_USER_ID, pending.userId)
            .putInt(KEY_AMOUNT, pending.expectedAmount)
            .putString(KEY_CURRENCY, pending.currency)
            .putLong(KEY_CREATED_AT, pending.createdAt)
            .apply()
    }

    override fun clear() {
        prefs.edit().clear().apply()
    }

    private companion object {
        const val PREFS_NAME = "renteasy_pending_payment"
        const val KEY_TX_REF = "tx_ref"
        const val KEY_PROPERTY_ID = "property_id"
        const val KEY_USER_ID = "user_id"
        const val KEY_AMOUNT = "amount"
        const val KEY_CURRENCY = "currency"
        const val KEY_CREATED_AT = "created_at"
    }
}

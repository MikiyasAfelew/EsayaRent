package com.renteasy.app.ui.components

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.renteasy.app.domain.model.Property
import java.util.Locale

/**
 * External intents used by visible controls.
 *
 * These helpers only ever open the system dialer or a share chooser. They never
 * request the CALL_PHONE permission and never place a call automatically.
 */
object IntentUtils {

    const val PROPERTY_WEB_LINK_PREFIX = "https://renteasy.app/p/"
    const val PROPERTY_APP_LINK_PREFIX = "renteasy://property/"

    fun propertyWebLink(propertyId: String): String =
        PROPERTY_WEB_LINK_PREFIX + Uri.encode(propertyId)

    fun propertyAppLink(propertyId: String): String =
        PROPERTY_APP_LINK_PREFIX + Uri.encode(propertyId)

    /**
     * Opens the dialer with [phone] pre-filled.
     *
     * Returns false without starting anything when the number is blank or when
     * no dialer is installed, so callers can hide or disable the action.
     */
    fun dial(context: Context, phone: String?): Boolean {
        val number = phone?.trim().orEmpty()
        if (number.isEmpty()) return false

        val intent = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))
        return startExternalActivity(context, intent) {
            Toast.makeText(context, "No dialer app available", Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Opens the Android share chooser with the property title, district, price,
     * and its public deep link.
     */
    fun shareProperty(context: Context, property: Property): Boolean {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, property.title)
            putExtra(Intent.EXTRA_TEXT, buildShareMessage(property))
        }
        val chooser = Intent.createChooser(sendIntent, "Share property")
        return startExternalActivity(context, chooser) {
            Toast.makeText(context, "No app available to share this property", Toast.LENGTH_SHORT).show()
        }
    }

    internal fun buildShareMessage(property: Property): String {
        val district = property.district.ifBlank { property.location }
        val currency = property.currency.ifBlank { "ETB" }
        val price = String.format(Locale.US, "%,d", property.pricePerMonth)
        return buildString {
            appendLine(property.title)
            appendLine("$district · $currency $price/month")
            append(propertyWebLink(property.id))
        }
    }

    private fun startExternalActivity(
        context: Context,
        intent: Intent,
        onUnavailable: () -> Unit
    ): Boolean {
        // A LocalContext is usually an Activity, but tests and application
        // contexts need NEW_TASK before they may start an Activity.
        val launchIntent = if (context is Activity) {
            intent
        } else {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return try {
            context.startActivity(launchIntent)
            true
        } catch (e: ActivityNotFoundException) {
            onUnavailable()
            false
        }
    }
}

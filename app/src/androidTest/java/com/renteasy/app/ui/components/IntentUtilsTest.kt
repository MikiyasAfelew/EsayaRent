package com.renteasy.app.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intended
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.espresso.intent.matcher.IntentMatchers.hasData
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.renteasy.app.domain.model.Property
import com.renteasy.app.domain.model.PropertyCategory
import org.hamcrest.CoreMatchers.allOf
import org.hamcrest.Description
import org.hamcrest.Matcher
import org.hamcrest.TypeSafeMatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class IntentUtilsTest {

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val property = Property(
        id = "prop_123",
        title = "Sunny 2BR Apartment",
        location = "Bole, Addis Ababa",
        district = "Bole",
        pricePerMonth = 25_000,
        images = listOf("https://example.com/property.jpg"),
        category = PropertyCategory.APARTMENT
    )

    @Before
    fun setUp() {
        Intents.init()
    }

    @After
    fun tearDown() {
        Intents.release()
    }

    @Test
    fun dial_opensDialerWithCorrectNumber() {
        val phone = "+251 911 234 567"

        assertTrue(IntentUtils.dial(context, phone))

        intended(allOf(hasAction(Intent.ACTION_DIAL), hasData(Uri.fromParts("tel", phone, null))))
    }

    @Test
    fun dial_returnsFalseWhenNumberIsBlank() {
        assertFalse(IntentUtils.dial(context, "   "))
        assertFalse(IntentUtils.dial(context, null))
    }

    @Test
    fun shareProperty_opensChooserWithTitleDistrictPriceAndDeepLink() {
        assertTrue(IntentUtils.shareProperty(context, property))

        intended(isPropertyShareChooser(property))
    }

    @Test
    fun propertyLinks_useBothSupportedForms() {
        assertEquals("https://renteasy.app/p/prop_123", IntentUtils.propertyWebLink("prop_123"))
        assertEquals("renteasy://property/prop_123", IntentUtils.propertyAppLink("prop_123"))
    }

    private fun isPropertyShareChooser(expected: Property): Matcher<Intent> =
        object : TypeSafeMatcher<Intent>() {
            override fun describeTo(description: Description) {
                description.appendText(
                    "chooser wrapping an ACTION_SEND text/plain intent for ${expected.title}"
                )
            }

            override fun matchesSafely(intent: Intent): Boolean {
                if (intent.action != Intent.ACTION_CHOOSER) return false

                @Suppress("DEPRECATION")
                val sendIntent = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                    ?: return false
                if (sendIntent.action != Intent.ACTION_SEND || sendIntent.type != "text/plain") {
                    return false
                }

                val subject = sendIntent.getStringExtra(Intent.EXTRA_SUBJECT)
                val body = sendIntent.getStringExtra(Intent.EXTRA_TEXT) ?: return false
                return subject == expected.title &&
                    body.contains(expected.title) &&
                    body.contains(expected.district) &&
                    body.contains("25,000") &&
                    body.contains(IntentUtils.propertyWebLink(expected.id))
            }
        }
}

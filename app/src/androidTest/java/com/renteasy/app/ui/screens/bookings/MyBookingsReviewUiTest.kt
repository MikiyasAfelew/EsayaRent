package com.renteasy.app.ui.screens.bookings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.renteasy.app.domain.model.Booking
import com.renteasy.app.domain.model.BookingStatus
import com.renteasy.app.ui.theme.RentEasyTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Compose coverage for the A5 review entry point and dialog states: eligible, ineligible,
 * duplicate, error, loading and success.
 */
@RunWith(AndroidJUnit4::class)
class MyBookingsReviewUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val booking = Booking(
        id = "booking-1",
        propertyId = "property-1",
        propertyTitle = "Bole Villa",
        propertyImageUrl = "",
        userId = "user-1",
        ownerId = "owner-1",
        startDate = 1_700_000_000_000L,
        endDate = 1_702_000_000_000L,
        totalPrice = 45_000,
        status = BookingStatus.COMPLETED
    )

    @Test
    fun eligibleBookingShowsTheReviewAction() {
        var reviewClicks = 0
        composeRule.setContent {
            RentEasyTheme {
                BookingCard(
                    booking = booking,
                    canReview = true,
                    isReviewed = false,
                    onCancelClick = {},
                    onReviewClick = { reviewClicks++ },
                    onContactOwner = { _, _, _, _, _ -> }
                )
            }
        }

        composeRule.onNodeWithText("Rate Property & Stay").assertIsDisplayed()
        composeRule.onNodeWithTag("review_action_booking-1").performClick()
        composeRule.runOnIdle { assertTrue(reviewClicks == 1) }
    }

    @Test
    fun ineligibleBookingHidesTheReviewAction() {
        composeRule.setContent {
            RentEasyTheme {
                BookingCard(
                    booking = booking,
                    canReview = false,
                    isReviewed = false,
                    onCancelClick = {},
                    onReviewClick = {},
                    onContactOwner = { _, _, _, _, _ -> }
                )
            }
        }

        composeRule.onNodeWithTag("review_action_booking-1").assertDoesNotExist()
        composeRule.onNodeWithText("Rate Property & Stay").assertDoesNotExist()
    }

    @Test
    fun reviewedBookingDisablesTheAction() {
        composeRule.setContent {
            RentEasyTheme {
                BookingCard(
                    booking = booking,
                    canReview = true,
                    isReviewed = true,
                    onCancelClick = {},
                    onReviewClick = {},
                    onContactOwner = { _, _, _, _, _ -> }
                )
            }
        }

        composeRule.onNodeWithText("Review Submitted").assertIsDisplayed()
        composeRule.onNodeWithTag("review_action_booking-1").assertIsNotEnabled()
    }

    @Test
    fun duplicateDialogExplainsTheReviewAlreadyExists() {
        composeRule.setContent {
            RentEasyTheme {
                RatingDialog(
                    state = ReviewDialogState(
                        bookingId = booking.id,
                        propertyId = booking.propertyId,
                        propertyTitle = booking.propertyTitle,
                        isDuplicate = true,
                        error = "You've already submitted a review for this stay."
                    ),
                    onRatingSelected = {},
                    onCommentChanged = {},
                    onSubmit = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText("You've already submitted a review for this stay.")
            .assertIsDisplayed()
        composeRule.onNodeWithText("Close").assertIsDisplayed()
        composeRule.onNodeWithTag("review_submit").assertDoesNotExist()
    }

    @Test
    fun errorDialogShowsTheServerMessageAndAllowsRetry() {
        var submitted = false
        composeRule.setContent {
            RentEasyTheme {
                RatingDialog(
                    state = ReviewDialogState(
                        bookingId = booking.id,
                        propertyId = booking.propertyId,
                        propertyTitle = booking.propertyTitle,
                        rating = 4,
                        error = "We couldn't reach the review service. Check your connection and try again."
                    ),
                    onRatingSelected = {},
                    onCommentChanged = {},
                    onSubmit = { submitted = true },
                    onDismiss = {}
                )
            }
        }

        composeRule
            .onNodeWithText("We couldn't reach the review service. Check your connection and try again.")
            .assertIsDisplayed()
        composeRule.onNodeWithTag("review_submit").performClick()
        composeRule.runOnIdle { assertTrue(submitted) }
    }

    @Test
    fun submittingDialogDisablesDismissalAndInput() {
        composeRule.setContent {
            RentEasyTheme {
                RatingDialog(
                    state = ReviewDialogState(
                        bookingId = booking.id,
                        propertyId = booking.propertyId,
                        propertyTitle = booking.propertyTitle,
                        isSubmitting = true
                    ),
                    onRatingSelected = {},
                    onCommentChanged = {},
                    onSubmit = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText("Submitting review...").assertIsDisplayed()
        composeRule.onNodeWithTag("review_submit").assertIsNotEnabled()
        composeRule.onNodeWithTag("review_comment").assertIsNotEnabled()
    }

    @Test
    fun successDialogThanksTheRenterWithoutAResubmitAction() {
        var dismissed = false
        composeRule.setContent {
            RentEasyTheme {
                RatingDialog(
                    state = ReviewDialogState(
                        bookingId = booking.id,
                        propertyId = booking.propertyId,
                        propertyTitle = booking.propertyTitle,
                        isSuccess = true
                    ),
                    onRatingSelected = {},
                    onCommentChanged = {},
                    onSubmit = {},
                    onDismiss = { dismissed = true }
                )
            }
        }

        composeRule.onNodeWithText("Your verified review is now live on the listing.")
            .assertIsDisplayed()
        composeRule.onNodeWithTag("review_submit").assertDoesNotExist()
        composeRule.onNodeWithText("Done").performClick()
        composeRule.runOnIdle { assertTrue(dismissed) }
    }
}

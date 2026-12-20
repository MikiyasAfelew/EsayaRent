package com.renteasy.app.ui.screens.owner.payment

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renteasy.app.ui.theme.VerifiedGreen

/** Opens the Worker-issued Chapa URL without putting browser handling in the screen. */
@Composable
fun rememberListingCheckoutOpener(onFailure: (String) -> Unit): (String) -> Unit {
    val context = LocalContext.current
    val failure = rememberUpdatedState(onFailure)

    return remember(context) {
        { url: String ->
            try {
                CustomTabsIntent.Builder()
                    .setShowTitle(true)
                    .build()
                    .launchUrl(context, Uri.parse(url))
            } catch (_: ActivityNotFoundException) {
                failure.value("No browser is available. Install a browser to pay with Chapa.")
            } catch (_: Exception) {
                failure.value("Could not open the payment page. Please try again.")
            }
        }
    }
}

@Composable
fun PayListingFeeButton(
    isBusy: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
        enabled = !isBusy,
        modifier = modifier.height(44.dp),
        shape = RoundedCornerShape(10.dp)
    ) {
        Text(
            text = if (isBusy) "Paying..." else "Pay 3% Fee",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun ListingPaymentStatusCard(
    state: ListingPaymentUiState,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (state.phase == ListingPaymentPhase.IDLE) return

    val color = when (state.phase) {
        ListingPaymentPhase.SUCCESS -> VerifiedGreen
        ListingPaymentPhase.ERROR -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.primary
    }

    Surface(
        color = color.copy(alpha = 0.08f),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (state.isBusy) {
                CircularProgressIndicator(
                    color = color,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(20.dp)
                )
            } else {
                Icon(
                    imageVector = if (state.phase == ListingPaymentPhase.SUCCESS) {
                        Icons.Rounded.CheckCircle
                    } else {
                        Icons.Rounded.Info
                    },
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(Modifier.width(10.dp))

            Column(Modifier.weight(1f)) {
                Text(
                    text = state.statusText(),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = color
                )
                if (state.amountEtb > 0 && state.phase != ListingPaymentPhase.ERROR) {
                    Text(
                        text = "Amount: ${state.amountEtb} ETB",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (state.phase == ListingPaymentPhase.ERROR) {
                TextButton(onClick = onRetry) {
                    Text("Check again")
                }
            }
        }
    }
}

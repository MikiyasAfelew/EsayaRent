package com.renteasy.app.ui.screens.owner

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renteasy.app.domain.model.Property
import com.renteasy.app.ui.theme.VerifiedGreen
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

private const val FEE_RATE = 0.03

@Composable
fun ListingPaymentBadge(
    paymentStatus: String,
    feePaidTotal: Int,
    modifier: Modifier = Modifier
) {
    val (label, color) = when (paymentStatus.uppercase()) {
        "PAID" -> "Fee Paid ($feePaidTotal ETB)" to VerifiedGreen
        "INITIATED" -> "Payment Pending" to Color(0xFFFFC107)
        "REFUNDED" -> "Refunded" to Color(0xFF64748B)
        else -> "Unpaid Draft" to Color(0xFFEF4444)
    }
    Surface(
        color = color.copy(alpha = 0.12f),
        shape = RoundedCornerShape(8.dp),
        modifier = modifier
    ) {
        Text(
            text = label,
            color = color,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun AdminCommentBanner(comment: String, modifier: Modifier = Modifier) {
    Surface(
        color = Color(0xFFFFF7ED),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, Color(0xFFF97316).copy(alpha = 0.4f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                Icons.Rounded.Feedback,
                contentDescription = null,
                tint = Color(0xFFF97316),
                modifier = Modifier.size(18.dp).padding(top = 2.dp)
            )
            Spacer(Modifier.width(8.dp))
            Column {
                Text(
                    "Admin Adjustment Note",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFC2410C)
                )
                Text(comment, fontSize = 12.sp, color = Color(0xFF7C2D12))
            }
        }
    }
}

@Composable
fun AdjustPriceDialog(
    property: Property,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    var priceText by remember { mutableStateOf(property.pricePerMonth.toString()) }
    val newPrice = priceText.toIntOrNull() ?: 0
    val basePrice = if (property.paidForPrice > 0) property.paidForPrice else property.pricePerMonth
    val diff = newPrice - basePrice
    val isPaid = property.listingPaymentStatus.equals("PAID", ignoreCase = true)

    val previewText = when {
        newPrice <= 0 -> "Enter a valid monthly price greater than 0."
        !isPaid -> "Unpaid listing — new one-time 3% fee will be ${ceil(newPrice * FEE_RATE).toInt().coerceAtLeast(1)} ETB."
        diff > 0 -> "Price increase (+$diff ETB): additional 3% fee = ${ceil(diff * FEE_RATE).toInt().coerceAtLeast(1)} ETB via Chapa."
        diff < 0 -> {
            val refund = floor(abs(diff) * FEE_RATE).toInt().coerceAtMost(property.listingFeePaidTotal)
            "Price decrease ($diff ETB): estimated refund = $refund ETB."
        }
        else -> "No change from current price."
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Adjust Listing Price", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(property.title, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = priceText,
                    onValueChange = { priceText = it.filter { c -> c.isDigit() } },
                    label = { Text("New Monthly Price (ETB)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(previewText, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(newPrice) },
                enabled = newPrice > 0 && diff != 0
            ) {
                Text(if (isPaid && diff > 0) "Pay Delta & Update" else "Update Price")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun CancelListingDialog(
    property: Property,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Cancel, null, tint = MaterialTheme.colorScheme.error) },
        title = { Text("Cancel Listing?", fontWeight = FontWeight.Bold) },
        text = {
            val refundNote = if (property.listingFeePaidTotal > 0) {
                "Your remaining listing fee of ${property.listingFeePaidTotal} ETB will be recorded as refunded."
            } else {
                "No listing fee was paid for this listing."
            }
            Text("Cancel \"${property.title}\"? $refundNote")
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) {
                Text("Cancel & Refund", color = Color.White, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Keep Listing") }
        }
    )
}

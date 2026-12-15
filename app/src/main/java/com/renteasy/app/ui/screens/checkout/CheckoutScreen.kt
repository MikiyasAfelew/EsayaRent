package com.renteasy.app.ui.screens.checkout

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.renteasy.app.ui.theme.ChapaGreen
import com.renteasy.app.ui.theme.ErrorRed
import com.renteasy.app.ui.theme.VerifiedGreen
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CheckoutScreen(
    propertyId: String?,
    onBack: () -> Unit,
    onViewBookings: () -> Unit = {},
    resumeTxRef: String? = null,
    viewModel: CheckoutViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(propertyId, resumeTxRef) {
        viewModel.onScreenStarted(propertyId, resumeTxRef)
    }

    // Opens the Worker-issued Chapa checkout URL in Chrome Custom Tabs.
    LaunchedEffect(uiState.phase, uiState.checkoutUrl) {
        if (uiState.phase != CheckoutPhase.OPENING_CHECKOUT) return@LaunchedEffect
        val url = uiState.checkoutUrl
        if (url.isNullOrBlank()) {
            viewModel.onCheckoutLaunchFailed()
            return@LaunchedEffect
        }
        try {
            CustomTabsIntent.Builder()
                .setShowTitle(true)
                .build()
                .launchUrl(context, Uri.parse(url))
            viewModel.onCheckoutLaunched()
        } catch (e: ActivityNotFoundException) {
            viewModel.onCheckoutLaunchFailed()
        } catch (e: Exception) {
            viewModel.onCheckoutLaunchFailed()
        }
    }

    // Returning from Custom Tabs (or any resume while a payment is pending) triggers verification.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.onAppResumed()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = if (propertyId == null) "Verify Payment" else "Secure Checkout",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        enabled = !uiState.isProcessing
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (propertyId == null) {
                PaymentReturnContent(
                    uiState = uiState,
                    onRetry = viewModel::retry,
                    onStartNew = viewModel::startNewCheckout,
                    onStopWaiting = viewModel::stopWaiting,
                    onViewBookings = onViewBookings,
                    onBack = onBack
                )
            } else if (uiState.isLoading && uiState.property == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            } else if (uiState.property != null) {
                CheckoutPropertyContent(
                    uiState = uiState,
                    viewModel = viewModel,
                    onRetry = viewModel::retry,
                    onStartNew = viewModel::startNewCheckout,
                    onStopWaiting = viewModel::stopWaiting,
                    onVerifyNow = viewModel::verifyNow,
                    onViewBookings = onViewBookings,
                    onBack = onBack
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Rounded.Error,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = uiState.error ?: "Property not found",
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CheckoutPropertyContent(
    uiState: CheckoutUiState,
    viewModel: CheckoutViewModel,
    onRetry: () -> Unit,
    onStartNew: () -> Unit,
    onStopWaiting: () -> Unit,
    onVerifyNow: () -> Unit,
    onViewBookings: () -> Unit,
    onBack: () -> Unit
) {
    val property = uiState.property ?: return
    var showStartPicker by remember { mutableStateOf(false) }
    var showEndPicker by remember { mutableStateOf(false) }

    val showStatusPanel = uiState.phase == CheckoutPhase.VERIFYING ||
        uiState.phase == CheckoutPhase.SUCCESS ||
        uiState.phase == CheckoutPhase.FAILED ||
        uiState.phase == CheckoutPhase.CANCELLED ||
        uiState.phase == CheckoutPhase.TIMEOUT

    Column(modifier = Modifier.fillMaxSize()) {
        if (showStatusPanel) {
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp)) {
                CheckoutStatusPanel(
                    uiState = uiState,
                    onRetry = onRetry,
                    onStartNew = onStartNew,
                    onStopWaiting = onStopWaiting,
                    onViewBookings = onViewBookings,
                    onBack = onBack
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item {
                BookingSummaryCard(
                    title = property.title,
                    imageUrl = property.images.firstOrNull() ?: "",
                    dateRange = "${formatDisplayDate(uiState.startDate)} – ${formatDisplayDate(uiState.endDate)}"
                )
            }

            item {
                RentalDatesCard(
                    startDate = uiState.startDate,
                    endDate = uiState.endDate,
                    enabled = uiState.canEditBooking,
                    onPickStart = { showStartPicker = true },
                    onPickEnd = { showEndPicker = true }
                )
            }

            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            "Paying as",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            uiState.fullName.ifBlank { "RentEasy renter" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        if (uiState.email.isNotBlank()) {
                            Text(
                                uiState.email,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (uiState.phone.isNotBlank()) {
                            Text(
                                uiState.phone,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item {
                CostBreakdownSection(
                    monthlyRent = property.pricePerMonth,
                    totalAmount = uiState.totalAmount
                )
            }

            item {
                Text(
                    "The final amount is calculated and verified by the payment server. " +
                        "Your booking is only marked as paid after the Worker confirms the payment.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            item {
                SecurityBadges()
            }
        }

        if (uiState.phase == CheckoutPhase.IDLE ||
            uiState.phase == CheckoutPhase.CREATING_INTENT ||
            uiState.phase == CheckoutPhase.OPENING_CHECKOUT ||
            uiState.phase == CheckoutPhase.AWAITING_PAYMENT
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(20.dp).navigationBarsPadding()) {
                    when (uiState.phase) {
                        CheckoutPhase.AWAITING_PAYMENT -> {
                            Text(
                                "Complete the payment in the browser, then return here. We'll verify it with the server.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                            )
                            OutlinedButton(
                                onClick = onVerifyNow,
                                modifier = Modifier.fillMaxWidth().height(56.dp),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Text("I've completed payment", fontWeight = FontWeight.Bold)
                            }
                        }

                        else -> {
                            if (!uiState.isOnline) {
                                Text(
                                    text = "You're offline. Payment is unavailable until the connection returns.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 12.sp,
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                    textAlign = TextAlign.Center
                                )
                            }
                            Button(
                                onClick = viewModel::startCheckout,
                                modifier = Modifier.fillMaxWidth().height(64.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = ChapaGreen),
                                shape = RoundedCornerShape(16.dp),
                                enabled = uiState.isOnline &&
                                    !uiState.isProcessing &&
                                    uiState.phase != CheckoutPhase.OPENING_CHECKOUT &&
                                    uiState.fullName.isNotBlank() &&
                                    uiState.email.isNotBlank()
                            ) {
                                if (uiState.phase == CheckoutPhase.CREATING_INTENT ||
                                    uiState.phase == CheckoutPhase.OPENING_CHECKOUT
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        CircularProgressIndicator(
                                            color = Color.White,
                                            modifier = Modifier.size(22.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Text(
                                            if (uiState.phase == CheckoutPhase.CREATING_INTENT) {
                                                "Creating secure payment…"
                                            } else {
                                                "Opening secure checkout…"
                                            },
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 16.sp,
                                            color = Color.White
                                        )
                                    }
                                } else {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.Payments, contentDescription = null, tint = Color.White)
                                        Spacer(Modifier.width(12.dp))
                                        Text(
                                            "Pay with Chapa",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 18.sp,
                                            color = Color.White
                                        )
                                    }
                                }
                            }

                            if (uiState.error != null) {
                                Text(
                                    text = uiState.error,
                                    color = MaterialTheme.colorScheme.error,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(top = 8.dp).fillMaxWidth(),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showStartPicker) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = uiState.startDate)
        DatePickerDialog(
            onDismissRequest = { showStartPicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let(viewModel::updateStartDate)
                        showStartPicker = false
                    }
                ) { Text("Select") }
            },
            dismissButton = {
                TextButton(onClick = { showStartPicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }

    if (showEndPicker) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = uiState.endDate)
        DatePickerDialog(
            onDismissRequest = { showEndPicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let(viewModel::updateEndDate)
                        showEndPicker = false
                    }
                ) { Text("Select") }
            },
            dismissButton = {
                TextButton(onClick = { showEndPicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

@Composable
private fun PaymentReturnContent(
    uiState: CheckoutUiState,
    onRetry: () -> Unit,
    onStartNew: () -> Unit,
    onStopWaiting: () -> Unit,
    onViewBookings: () -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        when (uiState.phase) {
            CheckoutPhase.IDLE -> {
                StatusIconCard(
                    icon = Icons.Rounded.Info,
                    tint = MaterialTheme.colorScheme.primary,
                    title = "No payment to verify",
                    body = "There is no pending payment on this device. Open your bookings to see the latest status."
                )
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = onViewBookings,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("View my bookings", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }

            else -> CheckoutStatusPanel(
                uiState = uiState,
                onRetry = onRetry,
                onStartNew = onStartNew,
                onStopWaiting = onStopWaiting,
                onViewBookings = onViewBookings,
                onBack = onBack
            )
        }
    }
}

@Composable
private fun CheckoutStatusPanel(
    uiState: CheckoutUiState,
    onRetry: () -> Unit,
    onStartNew: () -> Unit,
    onStopWaiting: () -> Unit,
    onViewBookings: () -> Unit,
    onBack: () -> Unit
) {
    when (uiState.phase) {
        CheckoutPhase.VERIFYING,
        CheckoutPhase.OPENING_CHECKOUT,
        CheckoutPhase.AWAITING_PAYMENT -> {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(44.dp),
                        strokeWidth = 4.dp
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "Verifying payment…",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "We're waiting for the payment provider to confirm. This usually takes a few seconds.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    if (!uiState.txRef.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Reference: ${uiState.txRef}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    TextButton(onClick = onStopWaiting) {
                        Text("Stop waiting")
                    }
                }
            }
        }

        CheckoutPhase.SUCCESS -> {
            StatusIconCard(
                icon = Icons.Rounded.CheckCircle,
                tint = VerifiedGreen,
                title = "Payment confirmed",
                body = "${paymentStatusLabel(uiState.payment?.status)}. Your booking is confirmed and paid.",
                reference = uiState.txRef
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = onViewBookings,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = VerifiedGreen),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("View my bookings", color = Color.White, fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = onBack) {
                Text("Back")
            }
        }

        CheckoutPhase.FAILED -> {
            StatusIconCard(
                icon = Icons.Rounded.Error,
                tint = ErrorRed,
                title = "Payment not completed",
                body = uiState.error ?: "The payment could not be verified. You have not been marked as paid.",
                reference = uiState.txRef
            )
            if (uiState.reconciliationMessage != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    uiState.reconciliationMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
            Spacer(Modifier.height(16.dp))
            if (uiState.retryable) {
                Button(
                    onClick = onRetry,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(
                        when {
                            uiState.checkoutUrl != null -> "Open payment page again"
                            uiState.txRef != null -> "Check payment again"
                            else -> "Try again"
                        },
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            } else if (uiState.reconciliationMessage == null) {
                Button(
                    onClick = onStartNew,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Start a new checkout", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
            if (!uiState.txRef.isNullOrBlank()) {
                TextButton(onClick = onViewBookings) {
                    Text("View my bookings")
                }
            }
        }

        CheckoutPhase.CANCELLED -> {
            StatusIconCard(
                icon = Icons.Rounded.Info,
                tint = MaterialTheme.colorScheme.primary,
                title = "Payment cancelled",
                body = PAYMENT_CANCELLED_MESSAGE,
                reference = uiState.txRef
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = onStartNew,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("Try again", color = Color.White, fontWeight = FontWeight.Bold)
            }
            TextButton(onClick = onViewBookings) {
                Text("View my bookings")
            }
        }

        CheckoutPhase.TIMEOUT -> {
            StatusIconCard(
                icon = Icons.Rounded.Schedule,
                tint = MaterialTheme.colorScheme.primary,
                title = "Verification delayed",
                body = uiState.reconciliationMessage ?: PAYMENT_RECONCILIATION_MESSAGE,
                reference = uiState.txRef
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = onRetry,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("Check again", color = Color.White, fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = onViewBookings,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("View my bookings")
            }
        }

        CheckoutPhase.IDLE,
        CheckoutPhase.CREATING_INTENT -> Unit
    }
}

@Composable
private fun StatusIconCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    title: String,
    body: String,
    reference: String? = null
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(color = tint.copy(alpha = 0.12f), shape = CircleShape, modifier = Modifier.size(64.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(36.dp))
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (!reference.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "Reference: $reference",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun BookingSummaryCard(title: String, imageUrl: String, dateRange: String) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            com.renteasy.app.ui.components.RentEasyImage(
                model = imageUrl,
                contentDescription = null,
                modifier = Modifier.size(80.dp).clip(RoundedCornerShape(12.dp)),
                contentScale = ContentScale.Crop
            )
            Spacer(Modifier.width(16.dp))
            Column {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.CalendarToday,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        dateRange,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun RentalDatesCard(
    startDate: Long,
    endDate: Long,
    enabled: Boolean,
    onPickStart: () -> Unit,
    onPickEnd: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                "Rental period",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                DateField(
                    label = "Check-in",
                    dateMillis = startDate,
                    enabled = enabled,
                    onClick = onPickStart,
                    modifier = Modifier.weight(1f)
                )
                DateField(
                    label = "Check-out",
                    dateMillis = endDate,
                    enabled = enabled,
                    onClick = onPickEnd,
                    modifier = Modifier.weight(1f)
                )
            }
            if (!enabled) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "Dates are locked while payment is in progress.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun DateField(
    label: String,
    dateMillis: Long,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.clickable(enabled = enabled, onClick = onClick),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            1.dp,
            if (enabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            else MaterialTheme.colorScheme.outline
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Text(
                formatDisplayDate(dateMillis),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun CostBreakdownSection(monthlyRent: Int, totalAmount: Int) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            CostRow("Rent per Month", "$monthlyRent ETB")
            CostRow("Estimated total", "$totalAmount ETB")
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(vertical = 12.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "Total due",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "$totalAmount ETB",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun CostRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Text(
            value,
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun SecurityBadges() {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        Icon(
            Icons.Rounded.Security,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            "SECURED BY CHAPA · VERIFIED SERVER-SIDE",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun formatDisplayDate(epochMillis: Long): String {
    val formatter = SimpleDateFormat("MMM d, yyyy", Locale.US)
    formatter.timeZone = TimeZone.getTimeZone("UTC")
    return formatter.format(Date(epochMillis))
}

package com.renteasy.app.ui.screens.owner

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.renteasy.app.domain.model.Property
import com.renteasy.app.ui.screens.owner.payment.ListingPaymentPhase
import com.renteasy.app.ui.screens.owner.payment.ListingPaymentStatusCard
import com.renteasy.app.ui.screens.owner.payment.ListingPaymentViewModel
import com.renteasy.app.ui.screens.owner.payment.PayListingFeeButton
import com.renteasy.app.ui.screens.owner.payment.rememberListingCheckoutOpener
import com.renteasy.app.domain.model.PropertyStatus
import com.renteasy.app.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyListingsScreen(
    onNavigateBack: () -> Unit,
    onAddProperty: () -> Unit,
    viewModel: OwnerDashboardViewModel = hiltViewModel(),
    paymentViewModel: ListingPaymentViewModel = hiltViewModel(),
    managementViewModel: ListingManagementViewModel = hiltViewModel()
) {
    val properties by viewModel.ownerProperties.collectAsState()
    val paymentState by paymentViewModel.state.collectAsState()
    val managementMessage by managementViewModel.message.collectAsState()
    val isManagementBusy by managementViewModel.isBusy.collectAsState()
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("All", "Approved", "Pending")

    // Dialog states
    var propertyToDelete by remember { mutableStateOf<Property?>(null) }
    var propertyToEdit by remember { mutableStateOf<Property?>(null) }
    var propertyToAdjustPrice by remember { mutableStateOf<Property?>(null) }
    var propertyToCancel by remember { mutableStateOf<Property?>(null) }
    var snackMessage by remember { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    val openCheckout = rememberListingCheckoutOpener { message ->
        snackMessage = message
        paymentViewModel.reportCheckoutFailure(message)
    }

    LaunchedEffect(snackMessage) {
        snackMessage?.let {
            snackbarHostState.showSnackbar(it)
            snackMessage = null
        }
    }

    LaunchedEffect(paymentState.message) {
        paymentState.message?.let {
            snackMessage = it
            paymentViewModel.consumeMessage()
        }
    }

    LaunchedEffect(managementMessage) {
        managementMessage?.let {
            snackMessage = it
            managementViewModel.clearMessage()
        }
    }

    val filteredProperties = when (selectedTab) {
        1 -> properties.filter {
            it.status == PropertyStatus.APPROVED || it.status == PropertyStatus.AVAILABLE
        }
        2 -> properties.filter {
            it.status == PropertyStatus.DRAFT ||
                it.status == PropertyStatus.PENDING ||
                it.status == PropertyStatus.PENDING_REVIEW ||
                it.status == PropertyStatus.CHANGES_REQUESTED
        }
        else -> properties
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column {
                CenterAlignedTopAppBar(
                    title = {
                        Text(
                            "My Listings",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onNavigateBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = MaterialTheme.colorScheme.onBackground)
                        }
                    },
                    actions = {
                        IconButton(onClick = onAddProperty) {
                            Icon(Icons.Rounded.Add, contentDescription = "Add property", tint = MaterialTheme.colorScheme.primary)
                        }
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = MaterialTheme.colorScheme.background)
                )

                ScrollableTabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = MaterialTheme.colorScheme.background,
                    contentColor = MaterialTheme.colorScheme.primary,
                    edgePadding = 20.dp,
                    divider = {},
                    indicator = {}
                ) {
                    tabs.forEachIndexed { index, title ->
                        Tab(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            modifier = Modifier.padding(bottom = 8.dp)
                        ) {
                            Surface(
                                color = if (selectedTab == index) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(12.dp),
                                border = if (selectedTab == index) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    title,
                                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selectedTab == index) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { padding ->
        if (properties.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.HomeWork, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(64.dp))
                    Spacer(Modifier.height(16.dp))
                    Text("No listings yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = onAddProperty) {
                        Text("Add your first property", color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (paymentState.phase != ListingPaymentPhase.IDLE) {
                    item {
                        ListingPaymentStatusCard(
                            state = paymentState,
                            onRetry = { paymentViewModel.retry(openCheckout) }
                        )
                    }
                }

                items(filteredProperties, key = { it.id }) { property ->
                    ListingCard(
                        property = property,
                        onPay = { selected -> paymentViewModel.pay(selected.id, openCheckout) },
                        isPaymentBusy = paymentState.isBusyFor(property.id) || isManagementBusy,
                        isPaymentDone = paymentState.phase == ListingPaymentPhase.SUCCESS &&
                            paymentState.propertyId == property.id,
                        onEdit = { selected -> propertyToEdit = selected },
                        onAdjustPrice = { selected -> propertyToAdjustPrice = selected },
                        onResubmit = { selected -> managementViewModel.resubmitAfterChanges(selected.id) },
                        onCancel = { selected -> propertyToCancel = selected },
                        onDelete = { selected -> propertyToDelete = selected }
                    )
                }
            }
        }
    }

    // ─── Delete Confirmation Dialog ───────────────────────────────────────
    propertyToDelete?.let { prop ->
        AlertDialog(
            onDismissRequest = { propertyToDelete = null },
            icon = { Icon(Icons.Rounded.DeleteForever, null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Delete Listing?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Are you sure you want to permanently delete \"${prop.title}\"? This action cannot be undone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteProperty(prop.id) { success ->
                            snackMessage = if (success) "\"${prop.title}\" deleted successfully." else "Failed to delete listing."
                        }
                        propertyToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Delete", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { propertyToDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // ─── Edit Listing Dialog ──────────────────────────────────────────────
    propertyToEdit?.let { prop ->
        EditListingDialog(
            property = prop,
            onDismiss = { propertyToEdit = null },
            onSave = { updated ->
                viewModel.updateProperty(updated) { success ->
                    if (success) {
                        snackMessage = "Listing updated successfully!"
                        propertyToEdit = null
                    } else {
                        snackMessage = "Failed to update listing."
                    }
                }
            }
        )
    }

    // ─── Adjust Price Dialog ──────────────────────────────────────────────
    propertyToAdjustPrice?.let { prop ->
        AdjustPriceDialog(
            property = prop,
            onDismiss = { propertyToAdjustPrice = null },
            onConfirm = { newPrice ->
                propertyToAdjustPrice = null
                managementViewModel.adjustPrice(
                    propertyId = prop.id,
                    newPrice = newPrice,
                    onCheckoutRequired = { txRef, checkoutUrl, deltaFee ->
                        openCheckout(checkoutUrl)
                        paymentViewModel.trackPayment(prop.id, txRef, deltaFee)
                    },
                    onCompleted = { _ -> }
                )
            }
        )
    }

    // ─── Cancel Listing Dialog ────────────────────────────────────────────
    propertyToCancel?.let { prop ->
        CancelListingDialog(
            property = prop,
            onDismiss = { propertyToCancel = null },
            onConfirm = {
                propertyToCancel = null
                managementViewModel.cancelListing(prop.id)
            }
        )
    }
}

// ─── Edit Listing Dialog ──────────────────────────────────────────────────────
@Composable
fun EditListingDialog(
    property: Property,
    onDismiss: () -> Unit,
    onSave: (Property) -> Unit
) {
    var title by remember { mutableStateOf(property.title) }
    var location by remember { mutableStateOf(property.location) }
    var price by remember { mutableStateOf(property.pricePerMonth.toString()) }
    var description by remember { mutableStateOf(property.description) }
    var bedrooms by remember { mutableStateOf(property.bedrooms.toString()) }
    var bathrooms by remember { mutableStateOf(property.bathrooms.toString()) }
    val isPaid = property.listingPaymentStatus.equals("PAID", ignoreCase = true)
    val canSave = title.isNotBlank() && location.isNotBlank() && (isPaid || price.isNotBlank())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Edit, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Edit Listing", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Property Title") },
                    leadingIcon = { Icon(Icons.Rounded.Home, null) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true
                )
                OutlinedTextField(
                    value = location,
                    onValueChange = { location = it },
                    label = { Text("Location") },
                    leadingIcon = { Icon(Icons.Rounded.LocationOn, null) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true
                )
                OutlinedTextField(
                    value = price,
                    onValueChange = { if (!isPaid) price = it.filter { c -> c.isDigit() } },
                    enabled = !isPaid,
                    label = { Text("Price per Month (ETB)") },
                    supportingText = if (isPaid) {
                        { Text("Use Adjust Price to change price on a paid listing.") }
                    } else null,
                    leadingIcon = { Icon(Icons.Rounded.Payments, null) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = bedrooms,
                        onValueChange = { bedrooms = it.filter { c -> c.isDigit() } },
                        label = { Text("Beds") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = bathrooms,
                        onValueChange = { bathrooms = it.filter { c -> c.isDigit() } },
                        label = { Text("Baths") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        singleLine = true
                    )
                }
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description") },
                    modifier = Modifier.fillMaxWidth().height(120.dp),
                    shape = RoundedCornerShape(12.dp)
                )
                if (!canSave) {
                    Text(
                        "Title, location and price are required to save.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val updated = property.copy(
                        title = title.trim(),
                        location = location.trim(),
                        pricePerMonth = if (isPaid) property.pricePerMonth else (price.toIntOrNull() ?: property.pricePerMonth),
                        description = description.trim(),
                        bedrooms = bedrooms.toIntOrNull() ?: property.bedrooms,
                        bathrooms = bathrooms.toIntOrNull() ?: property.bathrooms
                    )
                    onSave(updated)
                },
                enabled = canSave,
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Rounded.Save, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Save Changes", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

// ─── Listing Card ─────────────────────────────────────────────────────────────
@Composable
fun ListingCard(
    property: Property,
    onPay: (Property) -> Unit,
    isPaymentBusy: Boolean,
    isPaymentDone: Boolean,
    onEdit: (Property) -> Unit,
    onAdjustPrice: (Property) -> Unit,
    onResubmit: (Property) -> Unit,
    onCancel: (Property) -> Unit,
    onDelete: (Property) -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            com.renteasy.app.ui.components.RentEasyImage(
                model = property.images.firstOrNull(),
                contentDescription = null,
                modifier = Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(12.dp)),
                contentScale = ContentScale.Crop
            )
            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    property.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                val statusColor = when (property.status) {
                    PropertyStatus.APPROVED, PropertyStatus.AVAILABLE -> VerifiedGreen
                    PropertyStatus.DRAFT, PropertyStatus.PENDING, PropertyStatus.PENDING_REVIEW -> MaterialTheme.colorScheme.primary
                    PropertyStatus.CHANGES_REQUESTED -> Color(0xFFD97706)
                    else -> MaterialTheme.colorScheme.error
                }
                Surface(
                    color = statusColor.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = when (property.status) {
                                PropertyStatus.APPROVED, PropertyStatus.AVAILABLE -> Icons.Rounded.CheckCircle
                                PropertyStatus.DRAFT, PropertyStatus.PENDING, PropertyStatus.PENDING_REVIEW -> Icons.Rounded.HourglassEmpty
                                PropertyStatus.CHANGES_REQUESTED -> Icons.Rounded.Edit
                                else -> Icons.Rounded.Cancel
                            },
                            contentDescription = null,
                            tint = statusColor,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(property.status.name, style = MaterialTheme.typography.labelSmall, color = statusColor)
                    }
                }
                Spacer(Modifier.width(6.dp))
                ListingPaymentBadge(property.listingPaymentStatus, property.listingFeePaidTotal)
            }

            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.LocationOn, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(property.location, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Payments, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("${property.pricePerMonth} ETB / Month", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Bed, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("${property.bedrooms} bed · ${property.bathrooms} bath", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            property.adminComment?.takeIf { it.isNotBlank() }?.let { comment ->
                Spacer(Modifier.height(8.dp))
                AdminCommentBanner(comment)
            }

            Spacer(Modifier.height(16.dp))

            // ─── Action Rows ──────────────────────────────────────────────
            val isFeePaid = isPaymentDone ||
                property.listingPaymentStatus.equals("PAID", ignoreCase = true)
            val canDelete = property.status == PropertyStatus.DRAFT ||
                property.status == PropertyStatus.PENDING
            val canAdjustPrice = property.status != PropertyStatus.CANCELLED &&
                property.status != PropertyStatus.REJECTED &&
                property.status != PropertyStatus.RENTED
            val canResubmit = property.status == PropertyStatus.CHANGES_REQUESTED
            val canCancel = property.status == PropertyStatus.PENDING_REVIEW ||
                property.status == PropertyStatus.CHANGES_REQUESTED ||
                property.status == PropertyStatus.APPROVED ||
                property.status == PropertyStatus.AVAILABLE

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Edit Button
                Button(
                    onClick = { onEdit(property) },
                    modifier = Modifier.weight(1f).height(44.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Edit", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }

                // Listing fee is the only owner-side publish action; approval belongs to admin.
                if (!isFeePaid &&
                    property.status != PropertyStatus.CANCELLED &&
                    property.status != PropertyStatus.REJECTED
                ) {
                    PayListingFeeButton(
                        isBusy = isPaymentBusy,
                        onClick = { onPay(property) },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Delete Button (only for statuses allowed by Firestore rules)
                if (canDelete) {
                    Surface(
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.1f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(44.dp).width(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            IconButton(onClick = { onDelete(property) }, modifier = Modifier.fillMaxSize()) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete listing", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

            if (canAdjustPrice || canResubmit || canCancel) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (canAdjustPrice) {
                        OutlinedButton(
                            onClick = { onAdjustPrice(property) },
                            enabled = !isPaymentBusy,
                            modifier = Modifier.weight(1f).height(40.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Adjust Price", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (canResubmit) {
                        Button(
                            onClick = { onResubmit(property) },
                            enabled = !isPaymentBusy,
                            modifier = Modifier.weight(1f).height(40.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Resubmit", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (canCancel) {
                        OutlinedButton(
                            onClick = { onCancel(property) },
                            enabled = !isPaymentBusy,
                            modifier = Modifier.weight(1f).height(40.dp),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) {
                            Text("Cancel", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

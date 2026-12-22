package com.renteasy.app.ui.screens.alerts

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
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
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

data class PriceAlert(
    val id: String,
    val district: String,
    val maxPrice: Int,
    val isEnabled: Boolean
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PriceAlertsScreen(
    onNavigateBack: () -> Unit
) {
    val uid = remember { FirebaseAuth.getInstance().currentUser?.uid }
    val firestore = remember { FirebaseFirestore.getInstance() }
    val alertsRef = remember(uid) {
        uid?.let { firestore.collection("users").document(it).collection("price_alerts") }
    }

    var alerts by remember { mutableStateOf<List<PriceAlert>>(emptyList()) }
    var isLoading by remember { mutableStateOf(uid != null) }

    DisposableEffect(alertsRef) {
        if (alertsRef == null) {
            alerts = emptyList()
            isLoading = false
            onDispose {}
        } else {
            val registration = alertsRef.addSnapshotListener { snapshot, _ ->
                isLoading = false
                if (snapshot != null) {
                    alerts = snapshot.documents.mapNotNull { doc ->
                        val district = doc.getString("district")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                        val maxPrice = doc.getLong("maxPrice")?.toInt() ?: return@mapNotNull null
                        val isEnabled = doc.getBoolean("isEnabled") ?: true
                        PriceAlert(
                            id = doc.id,
                            district = district,
                            maxPrice = maxPrice,
                            isEnabled = isEnabled
                        )
                    }
                }
            }
            onDispose { registration.remove() }
        }
    }

    var showCreateDialog by remember { mutableStateOf(false) }
    var inputDistrict by remember { mutableStateOf("") }
    var inputMaxPrice by remember { mutableStateOf("") }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Price Alerts", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = MaterialTheme.colorScheme.onBackground)
                    }
                },
                actions = {
                    IconButton(onClick = { showCreateDialog = true }) {
                        Icon(Icons.Rounded.AddAlert, null, tint = MaterialTheme.colorScheme.primary)
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { padding ->
        if (uid == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text(
                    "Sign in to create and manage price alerts.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else if (isLoading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (alerts.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                    Icon(Icons.Rounded.NotificationsNone, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(64.dp))
                    Spacer(Modifier.height(16.dp))
                    Text("No alerts set", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text("Create an alert to get notified when properties matching your budget list in your favorite districts.", color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center, fontSize = 14.sp)
                    Spacer(Modifier.height(24.dp))
                    Button(onClick = { showCreateDialog = true }) {
                        Text("Create Price Alert")
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(alerts, key = { it.id }) { alert ->
                    AlertRow(
                        alert = alert,
                        onToggle = { isEnabled ->
                            alertsRef?.document(alert.id)?.update("isEnabled", isEnabled)
                        },
                        onDelete = {
                            alertsRef?.document(alert.id)?.delete()
                        }
                    )
                }
            }
        }

        if (showCreateDialog) {
            AlertDialog(
                onDismissRequest = { showCreateDialog = false },
                title = { Text("New Price Alert", fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text("Get notified when properties are listed under your budget.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                        OutlinedTextField(
                            value = inputDistrict,
                            onValueChange = { inputDistrict = it },
                            label = { Text("Sub-city / District") },
                            placeholder = { Text("e.g. Bole, Yeka") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )
                        OutlinedTextField(
                            value = inputMaxPrice,
                            onValueChange = { inputMaxPrice = it },
                            label = { Text("Max Monthly Budget (ETB)") },
                            placeholder = { Text("e.g. 20000") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val price = inputMaxPrice.toIntOrNull() ?: 0
                            if (inputDistrict.isNotBlank() && price > 0 && alertsRef != null) {
                                val id = java.util.UUID.randomUUID().toString()
                                alertsRef.document(id).set(
                                    mapOf(
                                        "district" to inputDistrict.trim(),
                                        "maxPrice" to price,
                                        "isEnabled" to true,
                                        "createdAt" to System.currentTimeMillis()
                                    )
                                )
                                showCreateDialog = false
                                inputDistrict = ""
                                inputMaxPrice = ""
                            }
                        },
                        enabled = inputDistrict.isNotBlank() && inputMaxPrice.isNotBlank()
                    ) {
                        Text("Create")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showCreateDialog = false }) {
                        Text("Cancel")
                    }
                }
            )
        }
    }
}

@Composable
fun AlertRow(
    alert: PriceAlert,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            if (alert.isEnabled) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsOff,
                            contentDescription = null,
                            tint = if (alert.isEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(alert.district, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Bold)
                    Text("Under ${alert.maxPrice} ETB/mo", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(
                    checked = alert.isEnabled,
                    onToggle,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = MaterialTheme.colorScheme.primary
                    )
                )
                Spacer(Modifier.width(8.dp))
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete Alert", tint = Color(0xFFEF4444))
                }
            }
        }
    }
}

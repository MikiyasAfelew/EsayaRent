package com.renteasy.app.ui.screens.profile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddCard
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renteasy.app.ui.theme.TelebirrBlue

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaymentMethodsScreen(onBack: () -> Unit) {
    var selectedId by remember { mutableStateOf("telebirr") }
    var extraMethods by remember { mutableStateOf<List<Triple<String, String, String>>>(emptyList()) }
    var showAddDialog by remember { mutableStateOf(false) }
    var newMethodType by remember { mutableStateOf("Telebirr") }
    var newMethodDetails by remember { mutableStateOf("") }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Payment Methods", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, tint = MaterialTheme.colorScheme.onBackground)
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(20.dp)
        ) {
            item {
                Text(
                    text = "Saved Methods",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(16.dp))
            }

            item {
                PaymentMethodCard(
                    title = "Telebirr Account",
                    subtitle = "+251 91 **** 234",
                    isDefault = selectedId == "telebirr",
                    onClick = { selectedId = "telebirr" },
                    iconContent = {
                        Surface(color = TelebirrBlue, shape = RoundedCornerShape(8.dp), modifier = Modifier.size(40.dp)) {
                            Text("t", modifier = Modifier.wrapContentSize(Alignment.Center), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 24.sp)
                        }
                    }
                )
                Spacer(Modifier.height(16.dp))
            }

            item {
                PaymentMethodCard(
                    title = "CBE Birr",
                    subtitle = "Account ending in 4321",
                    isDefault = selectedId == "cbe",
                    onClick = { selectedId = "cbe" },
                    iconContent = {
                        Surface(color = Color(0xFF6B21A8), shape = RoundedCornerShape(8.dp), modifier = Modifier.size(40.dp)) {
                            Text("C", modifier = Modifier.wrapContentSize(Alignment.Center), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        }
                    }
                )
                Spacer(Modifier.height(16.dp))
            }

            extraMethods.forEach { (id, title, details) ->
                item(key = id) {
                    PaymentMethodCard(
                        title = title,
                        subtitle = details,
                        isDefault = selectedId == id,
                        onClick = { selectedId = id },
                        iconContent = {
                            Surface(color = MaterialTheme.colorScheme.primary, shape = RoundedCornerShape(8.dp), modifier = Modifier.size(40.dp)) {
                                Icon(Icons.Outlined.CreditCard, contentDescription = null, tint = Color.White, modifier = Modifier.padding(8.dp))
                            }
                        }
                    )
                    Spacer(Modifier.height(16.dp))
                }
            }

            item {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showAddDialog = true },
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Icon(Icons.Outlined.AddCard, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Text("Add New Payment Method", color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        if (showAddDialog) {
            AlertDialog(
                onDismissRequest = { showAddDialog = false },
                title = { Text("Add Payment Method", fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Telebirr", "CBE Birr", "Chapa Card").forEach { type ->
                                FilterChip(
                                    selected = newMethodType == type,
                                    onClick = { newMethodType = type },
                                    label = { Text(type, fontSize = 12.sp) }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = newMethodDetails,
                            onValueChange = { newMethodDetails = it },
                            label = { Text("Phone or Account Number") },
                            placeholder = { Text("+251 9...") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(
                        enabled = newMethodDetails.isNotBlank(),
                        onClick = {
                            val id = java.util.UUID.randomUUID().toString()
                            extraMethods = extraMethods + Triple(id, newMethodType, newMethodDetails.trim())
                            selectedId = id
                            newMethodDetails = ""
                            showAddDialog = false
                        }
                    ) {
                        Text("Add")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showAddDialog = false }) {
                        Text("Cancel")
                    }
                }
            )
        }
    }
}

@Composable
fun PaymentMethodCard(
    title: String,
    subtitle: String,
    isDefault: Boolean,
    onClick: () -> Unit = {},
    iconContent: @Composable () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .border(
                width = if (isDefault) 1.dp else 0.dp,
                color = if (isDefault) MaterialTheme.colorScheme.primary else Color.Transparent,
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            iconContent()
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    if (isDefault) {
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text("DEFAULT", modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (isDefault) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

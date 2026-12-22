package com.renteasy.app.ui.screens.admin

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.renteasy.app.data.repository.VerificationRequest

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminVerificationScreen(
    onBack: () -> Unit,
    viewModel: AdminViewModel
) {
    val uiState by viewModel.uiState.collectAsState()
    var selectedVerification by remember { mutableStateOf<VerificationRequest?>(null) }
    var viewingDocumentUrl by remember { mutableStateOf<String?>(null) }
    var viewingDocumentTitle by remember { mutableStateOf("") }
    var showRejectDialog by remember { mutableStateOf(false) }
    var rejectionReason by remember { mutableStateOf("") }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Identity Verifications", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (uiState.isLoading && uiState.verifications.isEmpty()) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            } else if (uiState.verifications.isEmpty()) {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Outlined.VerifiedUser, null, modifier = Modifier.size(64.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(12.dp))
                    Text("No pending verifications", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(uiState.verifications) { req ->
                        VerificationItemCard(
                            request = req,
                            onReviewClick = { selectedVerification = req }
                        )
                    }
                }
            }
        }
    }

    // Detail & Moderation Dialog
    if (selectedVerification != null) {
        val req = selectedVerification!!
        AlertDialog(
            onDismissRequest = { selectedVerification = null },
            title = { Text("Review Verification: ${req.userName}", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Email: ${req.userEmail}")
                    Text("Role: ${if (req.isOwner) "Property Owner" else "Renter"}")
                    Text("Status: ${req.status}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)

                    Spacer(Modifier.height(4.dp))
                    Text("Uploaded Documents (Secured):", fontWeight = FontWeight.Bold)

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!req.idFrontUrl.isNullOrBlank()) {
                            Button(onClick = {
                                viewingDocumentUrl = req.idFrontUrl
                                viewingDocumentTitle = "National ID (Front)"
                            }, modifier = Modifier.weight(1f)) {
                                Text("ID Front")
                            }
                        }
                        if (!req.idBackUrl.isNullOrBlank()) {
                            Button(onClick = {
                                viewingDocumentUrl = req.idBackUrl
                                viewingDocumentTitle = "National ID (Back)"
                            }, modifier = Modifier.weight(1f)) {
                                Text("ID Back")
                            }
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!req.selfieUrl.isNullOrBlank()) {
                            Button(onClick = {
                                viewingDocumentUrl = req.selfieUrl
                                viewingDocumentTitle = "Liveness Selfie"
                            }, modifier = Modifier.weight(1f)) {
                                Text("Selfie")
                            }
                        }
                        if (req.isOwner && !req.ownershipProofUrl.isNullOrBlank()) {
                            Button(onClick = {
                                viewingDocumentUrl = req.ownershipProofUrl
                                viewingDocumentTitle = "Ownership Proof"
                            }, modifier = Modifier.weight(1f)) {
                                Text("Proof")
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            viewModel.decideVerification(req.userId, true, null) {
                                selectedVerification = null
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981))
                    ) {
                        Icon(Icons.Rounded.Check, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Approve")
                    }
                    Button(
                        onClick = { showRejectDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
                    ) {
                        Icon(Icons.Rounded.Close, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reject")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedVerification = null }) {
                    Text("Close")
                }
            }
        )
    }

    // Rejection Reason Dialog
    if (showRejectDialog && selectedVerification != null) {
        AlertDialog(
            onDismissRequest = { showRejectDialog = false },
            title = { Text("Rejection Reason", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text("Please provide a reason for rejecting this verification request. This will be shown to the applicant.")
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = rejectionReason,
                        onValueChange = { rejectionReason = it },
                        label = { Text("Reason (e.g. Blurry ID document)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val req = selectedVerification!!
                        viewModel.decideVerification(req.userId, false, rejectionReason) {
                            showRejectDialog = false
                            selectedVerification = null
                            rejectionReason = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
                ) {
                    Text("Confirm Rejection")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRejectDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Secure Document Viewer Modal
    if (viewingDocumentUrl != null) {
        SecureDocumentViewerModal(
            imageUrl = viewingDocumentUrl,
            title = viewingDocumentTitle,
            onDismiss = { viewingDocumentUrl = null }
        )
    }
}

@Composable
fun VerificationItemCard(
    request: VerificationRequest,
    onReviewClick: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(request.userName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(2.dp))
                Text(request.userEmail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Surface(
                    color = if (request.isOwner) MaterialTheme.colorScheme.primary.copy(alpha = 0.1f) else MaterialTheme.colorScheme.secondary.copy(alpha = 0.1f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        if (request.isOwner) "PROPERTY OWNER" else "RENTER",
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (request.isOwner) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Button(onClick = onReviewClick) {
                Text("Review")
            }
        }
    }
}

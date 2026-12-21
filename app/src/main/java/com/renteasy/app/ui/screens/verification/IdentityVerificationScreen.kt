package com.renteasy.app.ui.screens.verification

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.renteasy.app.domain.model.UserVerificationLevel
import com.renteasy.app.ui.navigation.AuthViewModel
import com.renteasy.app.ui.theme.*
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IdentityVerificationScreen(
    onBack: () -> Unit,
    onVerificationSubmitted: () -> Unit,
    viewModel: AuthViewModel = hiltViewModel()
) {
    val currentUser by viewModel.currentUser.collectAsState()
    val isOwner = currentUser?.isOwner == true
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    // --- Step state (0=Info, 1=Documents, 2=Review) ---
    var currentStep by remember { mutableStateOf(0) }
    var isSubmitting by remember { mutableStateOf(false) }

    // --- Document image URIs ---
    var idFrontUri by remember { mutableStateOf<Uri?>(null) }
    var idBackUri by remember { mutableStateOf<Uri?>(null) }
    var ownershipUri by remember { mutableStateOf<Uri?>(null) }
    var licenseUri by remember { mutableStateOf<Uri?>(null) }
    var selfieUri by remember { mutableStateOf<Uri?>(null) }

    // Track which slot is being picked
    var pickingSlot by remember { mutableStateOf("") }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var linkedTelebirrPhone by remember(currentUser?.phoneNumber) {
        mutableStateOf(currentUser?.phoneNumber?.takeIf { it.isNotBlank() })
    }
    var showTelebirrDialog by remember { mutableStateOf(false) }
    var telebirrInput by remember(linkedTelebirrPhone) {
        mutableStateOf(linkedTelebirrPhone.orEmpty())
    }

    fun createCameraUri(): Uri? = try {
        val file = File(context.cacheDir, "liveness_selfie_${System.currentTimeMillis()}.jpg")
        if (!file.exists()) file.createNewFile()
        FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
    } catch (_: Exception) {
        null
    }

    // --- Launchers ---
    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) when (pickingSlot) {
            "id_front" -> idFrontUri = uri
            "id_back" -> idBackUri = uri
            "selfie" -> selfieUri = uri
            "ownership" -> ownershipUri = uri
            "license" -> licenseUri = uri
        }
        pickingSlot = ""
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        if (success && pendingCameraUri != null) {
            selfieUri = pendingCameraUri
        }
    }

    fun launchCameraCapture() {
        val uri = createCameraUri()
        if (uri == null) {
            pickingSlot = "selfie"
            galleryLauncher.launch("image/*")
            return
        }
        pendingCameraUri = uri
        try {
            cameraLauncher.launch(uri)
        } catch (_: Exception) {
            Toast.makeText(context, "Unable to open camera. Pick a selfie from gallery instead.", Toast.LENGTH_SHORT).show()
            pickingSlot = "selfie"
            galleryLauncher.launch("image/*")
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCameraCapture()
        } else {
            Toast.makeText(context, "Camera permission is required to take a selfie.", Toast.LENGTH_SHORT).show()
        }
    }

    // --- Computed progress ---
    val completedDocs = listOfNotNull(idFrontUri, idBackUri, selfieUri,
        if (isOwner) ownershipUri else Uri.EMPTY).count { it != Uri.EMPTY }
    val totalRequired = if (isOwner) 4 else 3
    val docsProgress = completedDocs.toFloat() / totalRequired
    val stepProgress = when (currentStep) {
        0 -> 0.33f
        1 -> 0.33f + (docsProgress * 0.34f)
        else -> 1f
    }
    val animatedProgress by animateFloatAsState(targetValue = stepProgress, animationSpec = tween(600), label = "progress")

    val stepLabels = listOf("Personal Info", "Documents", "Review & Submit")
    val screenTitle = when (currentStep) {
        0 -> if (isOwner) "Owner Verification" else "Renter Verification"
        1 -> "Upload Documents"
        else -> "Final Review"
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(screenTitle, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground) },
                navigationIcon = {
                    IconButton(onClick = { if (currentStep > 0) currentStep-- else onBack() }, enabled = !isSubmitting) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = MaterialTheme.colorScheme.onBackground)
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {

            // â”€â”€ Step Progress Bar â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        "STEP ${currentStep + 1} OF 3",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "${(animatedProgress * 100).toInt()}% Complete",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surface
                )
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    stepLabels.forEachIndexed { i, label ->
                        Text(
                            label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (i == currentStep) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = if (i == currentStep) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }

            // â”€â”€ Step Content â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                when (currentStep) {
                    // â”€â”€â”€ STEP 0: Why Verify / Info â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€
                    0 -> {
                        item {
                            Surface(
                                color = if (isOwner) Color(0xFF1A2744) else Color(0xFF1E1B4B),
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f), modifier = Modifier.size(72.dp)) {
                                        Icon(
                                            if (isOwner) Icons.Outlined.HomeWork else Icons.Outlined.Shield,
                                            null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(16.dp)
                                        )
                                    }
                                    Spacer(Modifier.height(16.dp))
                                    Text(
                                        if (isOwner) "Unlock Property Listing" else "Secure Your Booking",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        if (isOwner)
                                            "To list properties on RentEasy, owners must verify their identity and submit ownership documents. All listings are approved by our admin team before going live."
                                        else
                                            "Verification lets you book properties, sign digital leases, and chat securely with owners. Your data is encrypted and never shared.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                        item {
                            Text("What you'll need", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Bold)
                        }
                        item { InfoRequirementRow(Icons.Outlined.Badge, "National ID, Passport, or Kebele ID (front & back)") }
                        item { InfoRequirementRow(Icons.Outlined.Face, "A live selfie / liveness photo") }
                        if (isOwner) {
                            item { InfoRequirementRow(Icons.Outlined.Description, "Property ownership proof (title deed or lease agreement) â€” Required") }
                            item { InfoRequirementRow(Icons.Outlined.Work, "Business / Commercial license â€” Optional") }
                        }
                    }

                    // â”€â”€â”€ STEP 1: Document Uploads â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€
                    1 -> {
                        item {
                            Text(
                                "Upload your documents",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Tap any slot to choose a photo from your gallery.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        // National ID card
                        item {
                            DocumentCardWithPicker(
                                title = "National ID / Passport / Kebele ID",
                                isRequired = true,
                                icon = Icons.Outlined.Badge,
                                slots = listOf(
                                    "Front Side" to idFrontUri,
                                    "Back Side" to idBackUri
                                ),
                                onSlotClick = { slotLabel ->
                                    // Map display labels to storage keys
                                    pickingSlot = when (slotLabel) {
                                        "Front Side" -> "id_front"
                                        "Back Side" -> "id_back"
                                        else -> slotLabel
                                    }
                                    galleryLauncher.launch("image/*")
                                }
                            )
                        }

                        // Liveness selfie card
                        item {
                            LivenessCardFunctional(
                                selfieUri = selfieUri,
                                onTakePhoto = {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.CAMERA
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) {
                                        launchCameraCapture()
                                    } else {
                                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                    }
                                },
                                onPickFromGallery = {
                                    pickingSlot = "selfie"
                                    galleryLauncher.launch("image/*")
                                },
                                onRetake = { selfieUri = null }
                            )
                        }

                        // Owner-only documents
                        if (isOwner) {
                            item {
                                DocumentCardWithPicker(
                                    title = "Property Ownership Proof",
                                    isRequired = true,
                                    icon = Icons.Outlined.Description,
                                    slots = listOf("Title Deed / Lease Agreement" to ownershipUri),
                                    onSlotClick = {
                                        pickingSlot = "ownership"
                                        galleryLauncher.launch("image/*")
                                    }
                                )
                            }
                            item {
                                DocumentCardWithPicker(
                                    title = "Business / Commercial License",
                                    isRequired = false,
                                    icon = Icons.Outlined.Work,
                                    slots = listOf("Upload license document" to licenseUri),
                                    onSlotClick = {
                                        pickingSlot = "license"
                                        galleryLauncher.launch("image/*")
                                    }
                                )
                            }
                        }

                        // Telebirr optional link
                        item {
                            TelebirrQuickVerify(
                                linkedPhone = linkedTelebirrPhone,
                                onClick = { showTelebirrDialog = true }
                            )
                        }
                    }

                    // â”€â”€â”€ STEP 2: Review â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€
                    2 -> {
                        item {
                            Text("Review & Submit", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Bold)
                            Text(
                                if (isOwner) "Your documents will be reviewed by our admin team within 24 hours." else "Your identity documents are ready to submit.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        item { ReviewRow("National ID â€” Front", idFrontUri) }
                        item { ReviewRow("National ID â€” Back", idBackUri) }
                        item { ReviewRow("Liveness Selfie", selfieUri) }
                        if (isOwner) {
                            item { ReviewRow("Ownership Proof", ownershipUri) }
                            item { ReviewRow("Business License (optional)", licenseUri) }
                        }
                        item {
                            Surface(
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.Lock, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        "Your documents are encrypted end-to-end and only reviewed by authorized RentEasy staff.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // â”€â”€ Footer Buttons â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€
            val requiredComplete = idFrontUri != null && idBackUri != null && selfieUri != null &&
                (!isOwner || ownershipUri != null)

            Row(
                modifier = Modifier.fillMaxWidth().padding(20.dp).navigationBarsPadding(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (currentStep == 0) {
                    OutlinedButton(
                        onClick = onBack,
                        modifier = Modifier.weight(1f).height(54.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        shape = RoundedCornerShape(12.dp)
                    ) { Text("Cancel", color = MaterialTheme.colorScheme.onBackground) }
                }

                Button(
                    onClick = {
                        when (currentStep) {
                            0 -> currentStep = 1
                            1 -> if (requiredComplete) currentStep = 2
                            else -> scope.launch {
                                isSubmitting = true
                                try {
                                    // Upload private documents to Supabase Storage via the Worker.
                                    // The Worker owns verifications/{uid}: it writes every document
                                    // objectKey, display metadata, status and submittedAt, then sets
                                    // users/{uid}.verificationLevel. Both owner files are saved.
                                    idFrontUri?.let {
                                        viewModel.uploadVerificationDocument("ID_FRONT", it)
                                    }
                                    idBackUri?.let {
                                        viewModel.uploadVerificationDocument("ID_BACK", it)
                                    }
                                    selfieUri?.let {
                                        viewModel.uploadVerificationDocument("SELFIE", it)
                                    }
                                    if (isOwner) {
                                        ownershipUri?.let {
                                            viewModel.uploadVerificationDocument("OWNERSHIP_PROOF", it)
                                        }
                                        licenseUri?.let {
                                            viewModel.uploadVerificationDocument("BUSINESS_LICENSE", it)
                                        }
                                    }

                                    isSubmitting = false
                                    onVerificationSubmitted()
                                } catch (e: Exception) {
                                    android.util.Log.e("VerificationUpload", "Upload failed", e)
                                    isSubmitting = false
                                    android.widget.Toast.makeText(
                                        context,
                                        e.message ?: "Failed to upload verification documents. Please try again.",
                                        android.widget.Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                        }
                    },
                    modifier = Modifier.weight(1f).height(54.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    shape = RoundedCornerShape(12.dp),
                    enabled = !isSubmitting && (currentStep != 1 || requiredComplete)
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(24.dp))
                    } else {
                        Text(
                            when (currentStep) {
                                0 -> "Continue"
                                1 -> if (requiredComplete) "Review Submission" else "Upload Required Docs"
                                else -> if (isOwner) "Submit for Admin Review" else "Submit Verification"
                            },
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }

    if (showTelebirrDialog) {
        val cleaned = telebirrInput.filter { it.isDigit() || it == '+' }.trim()
        val isValidPhone = cleaned.length >= 9
        AlertDialog(
            onDismissRequest = { showTelebirrDialog = false },
            title = { Text("Link Telebirr Account", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Enter the mobile number registered with your Telebirr account.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = telebirrInput,
                        onValueChange = { telebirrInput = it },
                        label = { Text("Telebirr Phone Number") },
                        placeholder = { Text("+251 912 345 678") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = isValidPhone,
                    onClick = {
                        val uid = currentUser?.id
                        if (!uid.isNullOrBlank()) {
                            com.google.firebase.firestore.FirebaseFirestore.getInstance()
                                .collection("users")
                                .document(uid)
                                .update("phoneNumber", cleaned)
                        }
                        linkedTelebirrPhone = cleaned
                        showTelebirrDialog = false
                        Toast.makeText(context, "Telebirr account linked.", Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Text("Link Account")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTelebirrDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}


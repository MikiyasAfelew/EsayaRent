package com.renteasy.app.data.repository

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.renteasy.app.data.api.AdminApiService
import com.renteasy.app.data.api.AdminDecisionRequest
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

data class VerificationRequest(
    val userId: String,
    val userName: String,
    val userEmail: String,
    val isOwner: Boolean,
    val status: String,
    val idFrontUrl: String?,
    val idBackUrl: String?,
    val selfieUrl: String?,
    val ownershipProofUrl: String?,
    val businessLicenseUrl: String?,
    val submittedAt: Long
)

data class PropertyModerationItem(
    val id: String,
    val title: String,
    val district: String,
    val pricePerMonth: Double,
    val images: List<String>,
    val status: String,
    val ownerId: String
)

data class AuditLogItem(
    val id: String,
    val adminId: String,
    val action: String,
    val targetType: String,
    val targetId: String,
    val reason: String?,
    val createdAt: Long
)

@Singleton
class AdminRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val adminApiService: AdminApiService
) {
    suspend fun getPendingVerifications(): Result<List<VerificationRequest>> {
        return try {
            val snapshot = firestore.collection("verifications")
                .whereEqualTo("status", "PENDING_REVIEW")
                .get()
                .await()
            val list = snapshot.documents.map { doc ->
                VerificationRequest(
                    userId = doc.getString("userId") ?: doc.id,
                    userName = doc.getString("userName") ?: "Unknown",
                    userEmail = doc.getString("userEmail") ?: "",
                    isOwner = doc.getBoolean("isOwner") ?: false,
                    status = doc.getString("status") ?: "PENDING_REVIEW",
                    idFrontUrl = doc.getString("idFrontUrl"),
                    idBackUrl = doc.getString("idBackUrl"),
                    selfieUrl = doc.getString("selfieUrl"),
                    ownershipProofUrl = doc.getString("ownershipProofUrl"),
                    businessLicenseUrl = doc.getString("businessLicenseUrl"),
                    submittedAt = doc.getLong("submittedAt") ?: System.currentTimeMillis()
                )
            }
            Result.success(list)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getPendingProperties(): Result<List<PropertyModerationItem>> {
        return try {
            val snapshot = firestore.collection("properties")
                .whereEqualTo("status", "PENDING")
                .get()
                .await()
            val list = snapshot.documents.map { doc ->
                @Suppress("UNCHECKED_CAST")
                val images = doc.get("images") as? List<String> ?: emptyList()
                PropertyModerationItem(
                    id = doc.id,
                    title = doc.getString("title") ?: "",
                    district = doc.getString("district") ?: "",
                    pricePerMonth = doc.getDouble("pricePerMonth") ?: 0.0,
                    images = images,
                    status = doc.getString("status") ?: "PENDING",
                    ownerId = doc.getString("ownerId") ?: ""
                )
            }
            Result.success(list)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getAuditLogs(): Result<List<AuditLogItem>> {
        return try {
            val snapshot = firestore.collection("admin_audit_logs")
                .orderBy("createdAt", com.google.firebase.firestore.Query.Direction.DESCENDING)
                .limit(100)
                .get()
                .await()
            val list = snapshot.documents.map { doc ->
                AuditLogItem(
                    id = doc.id,
                    adminId = doc.getString("adminId") ?: "",
                    action = doc.getString("action") ?: "",
                    targetType = doc.getString("targetType") ?: "",
                    targetId = doc.getString("targetId") ?: "",
                    reason = doc.getString("reason"),
                    createdAt = doc.getLong("createdAt") ?: System.currentTimeMillis()
                )
            }
            Result.success(list)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun decideVerification(userId: String, approve: Boolean, reason: String?): Result<Unit> {
        return try {
            val user = auth.currentUser ?: throw Exception("User not authenticated")
            val tokenResult = user.getIdToken(false).await()
            val token = tokenResult.token ?: throw Exception("Missing ID token")

            val status = if (approve) "ID_VERIFIED" else "REJECTED"
            val request = AdminDecisionRequest(status = status, reason = reason)

            val response = adminApiService.decideVerification("Bearer $token", userId, request)
            if (response.isSuccessful) {
                Result.success(Unit)
            } else {
                val errorBody = response.errorBody()?.string() ?: "Admin decision failed"
                Result.failure(Exception(errorBody))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun decideProperty(propertyId: String, approve: Boolean, reason: String?): Result<Unit> {
        return try {
            val user = auth.currentUser ?: throw Exception("User not authenticated")
            val tokenResult = user.getIdToken(false).await()
            val token = tokenResult.token ?: throw Exception("Missing ID token")

            val status = if (approve) "ACTIVE" else "REJECTED"
            val request = AdminDecisionRequest(status = status, reason = reason)

            val response = adminApiService.decideProperty("Bearer $token", propertyId, request)
            if (response.isSuccessful) {
                Result.success(Unit)
            } else {
                val errorBody = response.errorBody()?.string() ?: "Property moderation failed"
                Result.failure(Exception(errorBody))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

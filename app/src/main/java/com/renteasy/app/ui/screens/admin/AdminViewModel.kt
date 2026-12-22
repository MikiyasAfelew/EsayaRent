package com.renteasy.app.ui.screens.admin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.renteasy.app.data.repository.AdminRepository
import com.renteasy.app.data.repository.AuditLogItem
import com.renteasy.app.data.repository.PropertyModerationItem
import com.renteasy.app.data.repository.VerificationRequest
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AdminUiState(
    val isLoading: Boolean = false,
    val verifications: List<VerificationRequest> = emptyList(),
    val properties: List<PropertyModerationItem> = emptyList(),
    val auditLogs: List<AuditLogItem> = emptyList(),
    val errorMessage: String? = null,
    val successMessage: String? = null
)

@HiltViewModel
class AdminViewModel @Inject constructor(
    private val adminRepository: AdminRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(AdminUiState())
    val uiState: StateFlow<AdminUiState> = _uiState.asStateFlow()

    init {
        loadAll()
    }

    fun loadAll() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
            val verResult = adminRepository.getPendingVerifications()
            val propResult = adminRepository.getPendingProperties()
            val auditResult = adminRepository.getAuditLogs()

            _uiState.value = _uiState.value.copy(
                isLoading = false,
                verifications = verResult.getOrDefault(emptyList()),
                properties = propResult.getOrDefault(emptyList()),
                auditLogs = auditResult.getOrDefault(emptyList()),
                errorMessage = listOfNotNull(
                    verResult.exceptionOrNull()?.message,
                    propResult.exceptionOrNull()?.message,
                    auditResult.exceptionOrNull()?.message
                ).joinToString("; ").ifBlank { null }
            )
        }
    }

    fun decideVerification(userId: String, approve: Boolean, reason: String?, onComplete: () -> Unit) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true)
            val result = adminRepository.decideVerification(userId, approve, reason)
            if (result.isSuccess) {
                _uiState.value = _uiState.value.copy(successMessage = if (approve) "Verification approved successfully" else "Verification rejected")
                loadAll()
                onComplete()
            } else {
                _uiState.value = _uiState.value.copy(isLoading = false, errorMessage = result.exceptionOrNull()?.message ?: "Action failed")
            }
        }
    }

    fun decideProperty(propertyId: String, approve: Boolean, reason: String?, onComplete: () -> Unit) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true)
            val result = adminRepository.decideProperty(propertyId, approve, reason)
            if (result.isSuccess) {
                _uiState.value = _uiState.value.copy(successMessage = if (approve) "Property approved successfully" else "Property rejected")
                loadAll()
                onComplete()
            } else {
                _uiState.value = _uiState.value.copy(isLoading = false, errorMessage = result.exceptionOrNull()?.message ?: "Action failed")
            }
        }
    }

    fun clearMessages() {
        _uiState.value = _uiState.value.copy(errorMessage = null, successMessage = null)
    }
}

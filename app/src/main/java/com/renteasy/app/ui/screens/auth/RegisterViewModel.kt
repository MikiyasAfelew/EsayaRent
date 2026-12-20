package com.renteasy.app.ui.screens.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.renteasy.app.domain.repository.AuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class RegisterViewModel @Inject constructor(
    private val repository: AuthRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<RegisterUiState>(RegisterUiState.Idle)
    val uiState = _uiState.asStateFlow()

    fun register(fullName: String, email: String, phone: String, pass: String, isOwner: Boolean, onSuccess: () -> Unit) {
        val cleanName = fullName.trim()
        val cleanEmail = email.trim()
        val cleanPhone = phone.trim()

        val validationError = validate(cleanName, cleanEmail, cleanPhone, pass)
        if (validationError != null) {
            _uiState.value = RegisterUiState.Error(validationError)
            return
        }

        viewModelScope.launch {
            _uiState.value = RegisterUiState.Loading
            repository.signUp(cleanName, cleanEmail, cleanPhone, pass, isOwner)
                .onSuccess {
                    _uiState.value = RegisterUiState.Success
                    onSuccess()
                }
                .onFailure { error ->
                    _uiState.value = RegisterUiState.Error(error.message ?: "Registration failed")
                }
        }
    }

    private fun validate(fullName: String, email: String, phone: String, pass: String): String? {
        if (fullName.isBlank()) return "Please enter your full name."
        if (!EMAIL_REGEX.matches(email)) return "Please enter a valid email address."
        if (!PHONE_REGEX.matches(phone) || phone.count { it.isDigit() } !in 7..15) {
            return "Please enter a valid phone number."
        }
        if (pass.length < 6) return "Password must be at least 6 characters."
        return null
    }

    companion object {
        private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
        private val PHONE_REGEX = Regex("^[+]?[0-9\\s()-]+$")
    }

    fun clearState() {
        _uiState.value = RegisterUiState.Idle
    }
}

sealed class RegisterUiState {
    object Idle : RegisterUiState()
    object Loading : RegisterUiState()
    object Success : RegisterUiState()
    data class Error(val message: String) : RegisterUiState()
}

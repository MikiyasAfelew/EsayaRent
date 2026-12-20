package com.renteasy.app.ui.screens.messages

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.renteasy.app.data.dto.AdminMessageDto
import com.renteasy.app.data.repository.WorkerMessagesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MessagesUiState(
    val isLoading: Boolean = true,
    val messages: List<AdminMessageDto> = emptyList(),
    val error: String? = null
)

@HiltViewModel
class MessagesViewModel @Inject constructor(
    private val repository: WorkerMessagesRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(MessagesUiState())
    val uiState: StateFlow<MessagesUiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            repository.getMyMessages()
                .onSuccess { messages ->
                    _uiState.value = MessagesUiState(isLoading = false, messages = messages)
                }
                .onFailure { error ->
                    _uiState.value = MessagesUiState(
                        isLoading = false,
                        messages = _uiState.value.messages,
                        error = error.message ?: "Could not load messages."
                    )
                }
        }
    }
}

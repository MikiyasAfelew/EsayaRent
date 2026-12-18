package com.renteasy.app.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.renteasy.app.data.network.NetworkMonitor
import com.renteasy.app.domain.model.Property
import com.renteasy.app.domain.model.PropertyCategory
import com.renteasy.app.domain.repository.PropertyRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.*
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repository: PropertyRepository,
    networkMonitor: NetworkMonitor
) : ViewModel() {

    private val _selectedCategory = MutableStateFlow<PropertyCategory?>(null)
    val selectedCategory = _selectedCategory.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery = _searchQuery.asStateFlow()

    private val _isLoading = MutableStateFlow(true)
    val isLoading = _isLoading.asStateFlow()

    val isOffline: StateFlow<Boolean> =
        combine(repository.isOffline, networkMonitor.isOnline) { repoOffline, online ->
            repoOffline || !online
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val lastSynced: StateFlow<Long?> = repository.lastSynced

    @OptIn(FlowPreview::class)
    val properties: StateFlow<List<Property>> = combine(
        repository.getProperties().onEach { _isLoading.value = false },
        _selectedCategory,
        _searchQuery.debounce(200).distinctUntilChanged()
    ) { list, category, query ->
        val byCategory = if (category == null) list else list.filter { it.category == category }
        if (query.isBlank()) byCategory
        else byCategory.filter {
            it.title.contains(query, ignoreCase = true) ||
                it.location.contains(query, ignoreCase = true) ||
                it.district.contains(query, ignoreCase = true) ||
                it.description.contains(query, ignoreCase = true)
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun selectCategory(category: PropertyCategory?) {
        _selectedCategory.value = category
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }
}

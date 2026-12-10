package io.github.ruffleess.kittu.ui

import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Done<T>(val value: T) : Load<T>
    data class Failed(val error: Throwable) : Load<Nothing>
}

class PageViewModel<T>(private val loader: suspend () -> T) : ViewModel() {
    private val _state = MutableStateFlow<Load<T>>(Load.Loading)
    val state: StateFlow<Load<T>> get() = _state

    init {
        load()
    }

    fun load() {
        _state.value = Load.Loading
        viewModelScope.launch {
            _state.value = runCatching { loader() }.fold({ Load.Done(it) }, { Load.Failed(it) })
        }
    }
}

@Composable
fun <T> rememberPage(key: String, loader: suspend () -> T): PageViewModel<T> =
    viewModel(key = key) { PageViewModel(loader) }

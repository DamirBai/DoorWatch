package com.dxmirby.doorwatch.presentation

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch

class DoorViewModel(application: Application) : AndroidViewModel(application) {
    private val store = SecureStore(application)
    private val repository = DoorRepository(store)

    var status by mutableStateOf("")
        private set

    var isLoading by mutableStateOf(false)
        private set

    fun refreshToken() {
        if (isLoading) return

        viewModelScope.launch {
            isLoading = true
            status = "Обновляю..."

            val result = repository.refreshToken()

            status = result.message
            isLoading = false
        }
    }

    fun openDoor() {
        if (isLoading) return

        viewModelScope.launch {
            isLoading = true
            status = "Открываю..."

            val result = repository.openDoor()

            status = result.message
            isLoading = false
        }
    }
}
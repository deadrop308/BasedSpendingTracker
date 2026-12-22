package com.vlad.basedspendingtracker.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.vlad.basedspendingtracker.data.repository.SpendingRepository

class MainViewModelFactory(
    private val repository: SpendingRepository,
    private val onDataChanged: () -> Unit = {}
) : ViewModelProvider.Factory {

    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(MainViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return MainViewModel(repository, onDataChanged) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}

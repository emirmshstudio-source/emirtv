package com.example.emirtv.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.emirtv.data.local.UserPreferences
import com.example.emirtv.data.repository.ChannelRepository
import com.example.emirtv.data.repository.MediaResumeStore
import com.example.emirtv.data.repository.UnavailableMediaResumeStore

class MainViewModelFactory(
    private val repository: ChannelRepository,
    private val preferences: UserPreferences? = null,
    private val mediaResumeStore: MediaResumeStore = UnavailableMediaResumeStore(),
    private val sourceTester: com.example.emirtv.player.StreamSourceTester? = null,
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(MainViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return MainViewModel(repository, preferences, mediaResumeStore = mediaResumeStore, sourceTester = sourceTester) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}

package com.personalorganizer.feature.training.builder

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personalorganizer.data.catalog.WorkoutTemplate
import com.personalorganizer.data.repo.WorkoutRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class WorkoutTemplatesViewModel(
    private val workouts: WorkoutRepository,
) : ViewModel() {
    private var creating = false
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    fun useTemplate(template: WorkoutTemplate, onCreated: () -> Unit) {
        if (creating) return
        creating = true
        _busy.value = true
        viewModelScope.launch {
            // Só a falha solta a trava: depois de onCreated(), a tela ainda aceita toques durante a saída.
            var done = false
            try {
                workouts.createFromTemplate(template)
                done = true
                onCreated()
            } finally {
                if (!done) {
                    creating = false
                    _busy.value = false
                }
            }
        }
    }
}

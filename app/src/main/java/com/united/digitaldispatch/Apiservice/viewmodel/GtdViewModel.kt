package com.united.digitaldispatch.GTDispatch.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.united.digitaldispatch.GTDispatch.models.GtdInsertRequest
import com.united.digitaldispatch.GTDispatch.repository.GtdRepository
import com.united.digitaldispatch.GTDispatch.repository.GtdResult
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

sealed class GtdEvent {
    data class HeaderCreated(val shipmentNo: String, val message: String) : GtdEvent()
    data class Error(val message: String) : GtdEvent()
    data class Synced(val count: Int) : GtdEvent()
}

class GtdViewModel(private val repo: GtdRepository) : ViewModel() {

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading

    private val _events = Channel<GtdEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    fun headers(org: String) = repo.observeHeaders(org)

    fun createHeader(req: GtdInsertRequest) = viewModelScope.launch {
        _loading.value = true
        when (val r = repo.createHeader(req)) {
            is GtdResult.Success -> _events.send(GtdEvent.HeaderCreated(r.data, r.message))
            is GtdResult.Error -> _events.send(GtdEvent.Error(r.message))
        }
        _loading.value = false
    }

    fun syncHeaders(org: String) = viewModelScope.launch {
        _loading.value = true
        when (val r = repo.syncHeaders(org)) {
            is GtdResult.Success -> _events.send(GtdEvent.Synced(r.data))
            is GtdResult.Error -> _events.send(GtdEvent.Error(r.message))
        }
        _loading.value = false
    }
}
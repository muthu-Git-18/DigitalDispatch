
package com.united.digitaldispatch.GTDispatch.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.united.digitaldispatch.GTDispatch.models.GtdInsertRequest
import com.united.digitaldispatch.GTDispatch.repository.GtdRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class GtdViewModel(
    private val repo: GtdRepository
) : ViewModel() {

    // ---------------------------------
    // CREATE GTD HEADER
    // ---------------------------------

    private val _createHeaderState =
        MutableStateFlow<CreateGtdHeaderState>(CreateGtdHeaderState.Idle)

    val createHeaderState: StateFlow<CreateGtdHeaderState> =
        _createHeaderState

    fun createHeader(req: GtdInsertRequest) {
        viewModelScope.launch {

            _createHeaderState.value = CreateGtdHeaderState.Loading

            _createHeaderState.value =
                when (val result = repo.createHeader(req)) {

                    is com.united.digitaldispatch.GTDispatch.repository.GtdResult.Success ->
                        CreateGtdHeaderState.Success(
                            result.data,
                            result.message
                        )

                    is com.united.digitaldispatch.GTDispatch.repository.GtdResult.Error ->
                        CreateGtdHeaderState.Error(result.message)
                }
        }
    }

    fun resetCreateHeaderState() {
        _createHeaderState.value = CreateGtdHeaderState.Idle
    }

    // ---------------------------------
    // GTD HEADER SYNC
    // ---------------------------------

    private val _syncHeadersState =
        MutableStateFlow<SyncGtdHeadersState>(SyncGtdHeadersState.Idle)

    val syncHeadersState: StateFlow<SyncGtdHeadersState> =
        _syncHeadersState

    fun syncHeaders(org: String) {
        viewModelScope.launch {

            _syncHeadersState.value = SyncGtdHeadersState.Loading

            _syncHeadersState.value =
                when (val result = repo.syncHeaders(org)) {

                    is com.united.digitaldispatch.GTDispatch.repository.GtdResult.Success ->
                        SyncGtdHeadersState.Success(result.data)

                    is com.united.digitaldispatch.GTDispatch.repository.GtdResult.Error ->
                        SyncGtdHeadersState.Error(result.message)
                }
        }
    }

    fun resetSyncHeadersState() {
        _syncHeadersState.value = SyncGtdHeadersState.Idle
    }

    // ---------------------------------
    // LOCAL GTD HEADERS
    // ---------------------------------

    private val _localHeaders =
        MutableStateFlow<
                List<com.united.digitaldispatch.data.local.entity.GtdDispatchHeaderEntity>
                >(emptyList())

    val localHeaders: StateFlow<
            List<com.united.digitaldispatch.data.local.entity.GtdDispatchHeaderEntity>
            > = _localHeaders

    fun loadLocalHeaders(org: String) {
        viewModelScope.launch {
            repo.observeHeaders(org).collect { headers ->
                _localHeaders.value = headers
            }
        }
    }
}

// ---------------------------------
// CREATE HEADER STATE
// ---------------------------------

sealed class CreateGtdHeaderState {
    object Idle : CreateGtdHeaderState()
    object Loading : CreateGtdHeaderState()

    data class Success(
        val shipmentNo: String,
        val message: String
    ) : CreateGtdHeaderState()

    data class Error(
        val message: String
    ) : CreateGtdHeaderState()
}

// ---------------------------------
// SYNC HEADER STATE
// ---------------------------------

sealed class SyncGtdHeadersState {
    object Idle : SyncGtdHeadersState()
    object Loading : SyncGtdHeadersState()

    data class Success(
        val count: Int
    ) : SyncGtdHeadersState()

    data class Error(
        val message: String
    ) : SyncGtdHeadersState()
}

package com.united.digitaldispatch.GTDispatch.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.united.digitaldispatch.GTDispatch.models.GtdInsertRequest
import com.united.digitaldispatch.GTDispatch.repository.GtdBaleCheck
import com.united.digitaldispatch.GTDispatch.repository.GtdRepository
import com.united.digitaldispatch.GTDispatch.repository.GtdResult
import com.united.digitaldispatch.data.local.entity.GtdDispatchDetailEntity
import com.united.digitaldispatch.data.local.entity.GtdDispatchHeaderEntity
import com.united.digitaldispatch.data.local.entity.GtdTransferDetailEntity
import com.united.digitaldispatch.data.local.entity.ItemMasterEntity
import kotlinx.coroutines.Job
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

    val createHeaderState: StateFlow<CreateGtdHeaderState> = _createHeaderState

    fun createHeader(req: GtdInsertRequest) {
        viewModelScope.launch {

            _createHeaderState.value = CreateGtdHeaderState.Loading

            _createHeaderState.value =
                when (val result = repo.createHeader(req)) {
                    is GtdResult.Success ->
                        CreateGtdHeaderState.Success(result.data, result.message)
                    is GtdResult.Error ->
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

    val syncHeadersState: StateFlow<SyncGtdHeadersState> = _syncHeadersState

    fun syncHeaders(org: String) {
        viewModelScope.launch {

            _syncHeadersState.value = SyncGtdHeadersState.Loading

            _syncHeadersState.value =
                when (val result = repo.syncHeaders(org)) {
                    is GtdResult.Success -> SyncGtdHeadersState.Success(result.data)
                    is GtdResult.Error -> SyncGtdHeadersState.Error(result.message)
                }
        }
    }

    fun resetSyncHeadersState() {
        _syncHeadersState.value = SyncGtdHeadersState.Idle
    }

    // ---------------------------------
    // LOCAL GTD HEADERS (list screen)
    // ---------------------------------

    private val _localHeaders =
        MutableStateFlow<List<GtdDispatchHeaderEntity>>(emptyList())

    val localHeaders: StateFlow<List<GtdDispatchHeaderEntity>> = _localHeaders

    private var localJob: Job? = null

    fun loadLocalHeaders(org: String) {
        localJob?.cancel()
        localJob = viewModelScope.launch {
            repo.observeHeaders(org).collect { headers ->
                _localHeaders.value = headers
            }
        }
    }

    // ---------------------------------
    // DETAILS SCREEN : HEADER
    // ---------------------------------

    private val _header = MutableStateFlow<GtdHeaderState>(GtdHeaderState.Loading)
    val header: StateFlow<GtdHeaderState> = _header

    fun loadHeader(shipmentNo: String) {
        viewModelScope.launch {
            _header.value = GtdHeaderState.Loading

            try {
                val header = repo.getHeader(shipmentNo)

                _header.value = if (header != null) {
                    GtdHeaderState.Loaded(header)
                } else {
                    GtdHeaderState.Missing
                }
            } catch (e: Exception) {
                _header.value = GtdHeaderState.Missing
            }
        }
    }

    // ---------------------------------
    // DETAILS SCREEN : BALE LISTS
    // ---------------------------------

    fun getGradeItem(
        itemCode: String,
        onResult: (ItemMasterEntity?) -> Unit
    ) {
        viewModelScope.launch {
            onResult(repo.getGradeItem(itemCode))
        }
    }

    private val _details = MutableStateFlow<List<GtdDispatchDetailEntity>>(emptyList())
    val details: StateFlow<List<GtdDispatchDetailEntity>> = _details

    private val _transfers = MutableStateFlow<List<GtdTransferDetailEntity>>(emptyList())
    val transfers: StateFlow<List<GtdTransferDetailEntity>> = _transfers



    private var detailsJob: Job? = null
    private var transfersJob: Job? = null

    fun loadDetails(shipmentNo: String, batchNo: String) {
        detailsJob?.cancel()
        transfersJob?.cancel()

        detailsJob = viewModelScope.launch {
            repo.observeDetails(shipmentNo).collect { _details.value = it }
        }
        transfersJob = viewModelScope.launch {
            repo.observeTransfers(batchNo).collect { _transfers.value = it }
        }
    }

    // ---------------------------------
    // DETAILS SCREEN : BALE CHECK
    // ---------------------------------

    private val _baleCheck = MutableStateFlow<GtdBaleCheck?>(null)
    val baleCheck: StateFlow<GtdBaleCheck?> = _baleCheck

    fun checkBale(shipmentNo: String, batchNo: String, baleNo: String) {
        viewModelScope.launch {
            _baleCheck.value = repo.checkBale(shipmentNo, batchNo, baleNo)
        }
    }

    fun resetBaleCheck() {
        _baleCheck.value = null
    }

    // ---------------------------------
    // DETAILS SCREEN : CLASSIFICATION GRADES
    // ---------------------------------

    private val _gradeOptions = MutableStateFlow<List<String>>(emptyList())
    val gradeOptions: StateFlow<List<String>> = _gradeOptions

    fun loadGradeOptions(baleNo: String) {
        if (baleNo.isBlank()) {
            _gradeOptions.value = emptyList()
            return
        }

        viewModelScope.launch {
            _gradeOptions.value = repo.getClassificationGrades(baleNo)
        }
    }

    // ---------------------------------
    // DETAILS SCREEN : SAVE / DELETE BALE
    // ---------------------------------

    fun saveBale(
        dispatch: GtdDispatchDetailEntity,
        transfer: GtdTransferDetailEntity?,
        batchNo: String,
        onDone: () -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            try {
                repo.saveBale(dispatch, transfer, batchNo)
                onDone()
            } catch (e: Exception) {
                onError(e.message ?: "Unable to save bale")
            }
        }
    }

    fun deleteBale(
        shipmentNo: String,
        batchNo: String,
        baleNo: String,
        onDone: () -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            try {
                repo.deleteBale(shipmentNo, batchNo, baleNo)
                onDone()
            } catch (e: Exception) {
                onError(e.message ?: "Unable to delete bale")
            }
        }
    }

    // ---------------------------------
// RETURN SYNC
// ---------------------------------

    private var pullJob: Job? = null

    fun pullChanges(
        shipmentNo: String,
        ownAndroidId: String,
        onDone: (GtdResult<Int>) -> Unit = {}
    ) {
        if (pullJob?.isActive == true) return

        pullJob = viewModelScope.launch {
            onDone(repo.pullGtdChanges(shipmentNo, ownAndroidId))
        }
    }
}

// ---------------------------------
// STATES
// ---------------------------------

sealed class CreateGtdHeaderState {
    object Idle : CreateGtdHeaderState()
    object Loading : CreateGtdHeaderState()
    data class Success(val shipmentNo: String, val message: String) : CreateGtdHeaderState()
    data class Error(val message: String) : CreateGtdHeaderState()
}

sealed class SyncGtdHeadersState {
    object Idle : SyncGtdHeadersState()
    object Loading : SyncGtdHeadersState()
    data class Success(val count: Int) : SyncGtdHeadersState()
    data class Error(val message: String) : SyncGtdHeadersState()
}

sealed class GtdHeaderState {
    object Loading : GtdHeaderState()
    data class Loaded(val header: GtdDispatchHeaderEntity) : GtdHeaderState()
    object Missing : GtdHeaderState()
}
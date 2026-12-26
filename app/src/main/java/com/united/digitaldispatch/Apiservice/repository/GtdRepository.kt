package com.united.digitaldispatch.GTDispatch.repository

import androidx.room.withTransaction
import com.google.gson.Gson
import android.os.Build
import android.util.Log
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.united.digitaldispatch.data.local.dao.StockDao
import com.united.digitaldispatch.data.local.dao.ItemMasterDao
import com.united.digitaldispatch.Apiservice.network.ApiService
import com.united.digitaldispatch.GTDispatch.models.GtdDispatchDto
import com.united.digitaldispatch.GTDispatch.models.GtdInsertRequest
import com.united.digitaldispatch.GTDispatch.models.GtdInsertResponse
import com.united.digitaldispatch.GTDispatch.models.GtdTransferDto
import com.united.digitaldispatch.data.local.AppDatabase
import com.united.digitaldispatch.data.local.dao.GTDDispatchDao
import com.united.digitaldispatch.GTDispatch.models.GtdDetailsUploadRequest
import com.united.digitaldispatch.GTDispatch.models.GtdDetailsUploadRecord
import com.united.digitaldispatch.GTDispatch.models.GtdDetailsUploadResponse
import com.united.digitaldispatch.Dispatch.models.UploadSummary
import com.united.digitaldispatch.GTDispatch.models.CompleteGTGradeTransferRequest
import com.united.digitaldispatch.GTDispatch.models.CompleteGtdDispatchRequest
import com.united.digitaldispatch.data.local.dao.GTDTransferDao
import com.united.digitaldispatch.data.local.entity.GtdCompletionStateEntity
import com.united.digitaldispatch.data.local.entity.GtdDispatchDetailEntity
import com.united.digitaldispatch.data.local.entity.GtdDispatchHeaderEntity
import com.united.digitaldispatch.data.local.entity.GtdGradeTransferHeaderEntity
import com.united.digitaldispatch.data.local.entity.GtdSyncStateEntity
import com.united.digitaldispatch.data.local.entity.GtdTransferDetailEntity
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException

sealed class GtdResult<out T> {
    data class Success<T>(val data: T, val message: String = "") : GtdResult<T>()
    data class Error(val message: String) : GtdResult<Nothing>()
}

/** Result of checking a scanned bale against the local GTD tables. */
sealed class GtdBaleCheck {
    data class Clear(val baleNo: String) : GtdBaleCheck()
    object InOtherShipment : GtdBaleCheck()
    data class Existing(
        val detail: GtdDispatchDetailEntity,
        val transfer: GtdTransferDetailEntity?
    ) : GtdBaleCheck()
}



class GtdRepository(
    private val api: ApiService,
    private val db: AppDatabase,
    private val dispatchDao: GTDDispatchDao,
    private val transferDao: GTDTransferDao,
    private val stockDao: StockDao,
    private val itemMasterDao: ItemMasterDao
) {

    private companion object {
        const val MAX_UPLOAD_ATTEMPTS = 5
        const val UPLOAD_BATCH_SIZE = 50

        // pull sync
        const val CHANGE_DELETE = 1          // confirm: use the same value as your Dispatch sync
        const val MAX_PULL_PAGES = 20
        const val SYNCED_MESSAGE = "Synced from server"

        // one pull at a time (screen open + SignalR can arrive together)
        val pullMutex = Mutex()
    }

    private data class GtdUploadPair(
        val dispatch: GtdDispatchDetailEntity,
        val transfer: GtdTransferDetailEntity?,
        val record: GtdDetailsUploadRecord
    )

    suspend fun uploadPendingGtdDetails(
        currentOrgnCode: String?
    ): Result<UploadSummary> {
        android.util.Log.d("GTD_SYNC", "1. Upload function entered")

        val pending = dispatchDao.getUnsyncedDetails(
            MAX_UPLOAD_ATTEMPTS,
            UPLOAD_BATCH_SIZE
        )

        android.util.Log.d(
            "GTD_SYNC",
            "2. Pending records count: ${pending.size}"
        )
        return try {
            // 1. Fetch pending dispatch records.
            val pending = dispatchDao.getUnsyncedDetails(
                MAX_UPLOAD_ATTEMPTS,
                UPLOAD_BATCH_SIZE
            )

            // Nothing to upload. No organisation code is needed.
            if (pending.isEmpty()) {
                return Result.success(
                    UploadSummary(
                        0,
                        0,
                        dispatchDao.countUnsyncedDetails(MAX_UPLOAD_ATTEMPTS)
                    )
                )
            }
            // Organisation code is required only when records exist.
            val orgCode = currentOrgnCode?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Current organisation code is missing")

            val uploadPairs = mutableListOf<GtdUploadPair>()
            var failed = 0
            // 2. Combine dispatch and transfer details.
            for (dispatch in pending) {
                val header = dispatchDao.getHeader(dispatch.shipmentNo)
                if (header == null || header.gtRefNo.isBlank()) {
                    dispatchDao.markDetailFailed(
                        dispatch.id,
                        "Dispatch header or GT reference not found"
                    )
                    failed++
                    continue
                }
                val batchNo = header.gtRefNo
                val transfer = if (dispatch.isGradeTransfer) {
                    transferDao.findDetail(
                        batchNo,
                        dispatch.gpilBaleNumber
                    )
                } else {
                    null
                }
                android.util.Log.d(
                    "GTD_SYNC",
                    "3. Upload pairs count: ${uploadPairs.size}"
                )
                // A selected GTD must always have its matching transfer record.
                if (dispatch.isGradeTransfer && transfer == null) {
                    dispatchDao.markDetailFailed(
                        dispatch.id,
                        "Matching GT transfer detail not found"
                    )
                    failed++
                    continue
                }
                val record = dispatch.toUploadRecord(
                    transfer = transfer,
                    batchNo = batchNo,
                    currentOrgnCode = orgCode
                )
                uploadPairs.add(
                    GtdUploadPair(
                        dispatch = dispatch,
                        transfer = transfer,
                        record = record
                    )
                )
            }
            if (uploadPairs.isEmpty()) {
                return Result.success(
                    UploadSummary(
                        0,
                        failed,
                        dispatchDao.countUnsyncedDetails(MAX_UPLOAD_ATTEMPTS)
                    )
                )
            }
            // 3. Prepare one combined API request.
            val request = GtdDetailsUploadRequest(
                records = uploadPairs.map { it.record }
            )
            android.util.Log.d(
                "GTD_SYNC",
                "4. Calling GTD API. Records: ${request.records.size}"
            )
            // 4. Send to server.
            val response = api.insertGtdDetails(request)
            if (!response.isSuccessful) {
                throw Exception(
                    "GTD upload failed: ${response.code()}"
                )
            }
            android.util.Log.d(
                "GTD_SYNC",
                "5. API HTTP status: ${response.code()}"
            )
            val body = response.body()
                ?: throw Exception("GTD upload response is empty")
            val results = body.gtdDetailsResponse.orEmpty()
            if (!body.isSuccess && results.isEmpty()) {
                throw Exception(
                    body.message ?: "GTD upload was not accepted"
                )
            }
            var uploaded = 0
            // 5. Update local records using the per-bale response.
            for (pair in uploadPairs) {

                val dispatch = pair.dispatch
                val transfer = pair.transfer

                val result = results.firstOrNull { item ->
                    item.baleNumber.equals(
                        dispatch.gpilBaleNumber,
                        ignoreCase = true
                    ) &&
                            item.processType.equals(
                                pair.record.processType,
                                ignoreCase = true
                            )
                }

                // No matching response: leave local records unchanged.
                if (result == null) {
                    android.util.Log.w(
                        "GtdRepository",
                        "No response received for bale: ${dispatch.gpilBaleNumber}"
                    )
                    continue
                }

                val isSuccess = result.status.equals(
                    "Success",
                    ignoreCase = true
                )

                val message = result.reason
                    ?: if (isSuccess) {
                        "Uploaded successfully"
                    } else {
                        "Upload failed: ${result.status}"
                    }

                db.withTransaction {
                    if (isSuccess) {

                        dispatchDao.markDetailSynced(
                            dispatch.id,
                            message
                        )

                        if (transfer != null) {
                            transferDao.markDetailSynced(
                                transfer.id,
                                message
                            )
                        }

                    } else {

                        dispatchDao.markDetailFailed(
                            dispatch.id,
                            message
                        )

                        if (transfer != null) {
                            transferDao.markDetailFailed(
                                transfer.id,
                                message
                            )
                        }
                    }
                }

                if (isSuccess) {
                    uploaded++
                } else {
                    failed++
                }
            }
            // 6. Remaining dispatch records.
            val remaining = dispatchDao.countUnsyncedDetails(MAX_UPLOAD_ATTEMPTS)
            Result.success(
                UploadSummary(
                    uploaded,
                    failed,
                    remaining
                )
            )
        } catch (e: Exception) {
            android.util.Log.e(
                "GtdRepository",
                "GTD upload failed",
                e
            )
            Result.failure(e)
        }
    }


    // =====================================================
    // HEADER
    // =====================================================

    /** Create header on server, then save both tables locally in one transaction. */
    suspend fun createHeader(req: GtdInsertRequest): GtdResult<String> {
        return try {
            val res = api.insertGtdHeader(req)
            val body = res.body()
            when {
                !res.isSuccessful -> GtdResult.Error(errorText(res.code(), res.errorBody()?.string()))
                body == null -> GtdResult.Error("Empty response from server")
                !body.isInserted -> GtdResult.Error(body.message ?: "Header not inserted")
                else -> {
                    val shipmentNo = body.shipmentNo ?: req.shipmentNo
                    val batchNo = body.batchNo ?: req.batchNo
                    db.withTransaction {
                        dispatchDao.insertHeader(req.toDispatchEntity(shipmentNo, batchNo))
                        transferDao.insertHeader(req.toTransferEntity(shipmentNo, batchNo))
                    }
                    GtdResult.Success(shipmentNo, body.message.orEmpty())
                }
            }
        } catch (e: IOException) {
            GtdResult.Error("No network connection")
        } catch (e: Exception) {
            GtdResult.Error(e.message ?: "Something went wrong")
        }
    }

    /** Pull all GTD headers of this org and replace the local copy. */
    suspend fun syncHeaders(org: String): GtdResult<Int> {
        return try {
            val res = api.getGtdHeaders(org)
            val data = res.body()?.data
            if (!res.isSuccessful || data == null)
                return GtdResult.Error(errorText(res.code(), res.errorBody()?.string()))
            db.withTransaction {
                dispatchDao.clearHeaders(org)
                transferDao.clearHeaders(org)
                dispatchDao.insertHeaders(data.dispatchHeaders.map { it.toEntity() })
                transferDao.insertHeaders(data.gradeTransferHeaders.map { it.toEntity() })
            }
            GtdResult.Success(data.dispatchHeaders.size)
        } catch (e: IOException) {
            GtdResult.Error("No network connection")
        } catch (e: Exception) {
            GtdResult.Error(e.message ?: "Something went wrong")
        }
    }

    fun observeHeaders(org: String) = dispatchDao.getHeadersByOrg(org)
    suspend fun getHeader(shipmentNo: String) = dispatchDao.getHeader(shipmentNo)
    suspend fun getTransfer(shipmentNo: String) = transferDao.getHeaderByShipment(shipmentNo)

    // =====================================================
    // BALES (local only)
    // =====================================================

    fun observeDetails(shipmentNo: String) = dispatchDao.observeDetails(shipmentNo)
    fun observeTransfers(batchNo: String) = transferDao.observeDetails(batchNo)

    /** Old rule: bale already in this shipment -> update, in another GTD shipment -> blocked. */
    suspend fun checkBale(shipmentNo: String, batchNo: String, baleNo: String): GtdBaleCheck {

        val mine = dispatchDao.findDetail(shipmentNo, baleNo)
        if (mine != null) {
            return GtdBaleCheck.Existing(mine, transferDao.findDetail(batchNo, baleNo))
        }

        if (dispatchDao.findInOtherShipment(baleNo, shipmentNo) != null) {
            return GtdBaleCheck.InOtherShipment
        }

        return GtdBaleCheck.Clear(baleNo)
    }

    suspend fun getGradeItem(itemCode: String) =
        itemMasterDao.getByItemCode(itemCode)

    /**
     * Save / update one bale. Both tables change together; the grade transfer
     * row exists only while "Grade Transfer" is ticked.
     */
    suspend fun saveBale(
        dispatch: GtdDispatchDetailEntity,
        transfer: GtdTransferDetailEntity?,
        batchNo: String
    ) {
        Log.d(
            "GTD_SYNC",
            "Saved bale=${dispatch.gpilBaleNumber}, " +
                    "syncStatus=${dispatch.syncStatus}, " +
                    "attemptCount=${dispatch.attemptCount}, " +
                    "isGradeTransfer=${dispatch.isGradeTransfer}"
        )
        db.withTransaction {
            // 1. Save dispatch detail
            dispatchDao.insertDetail(dispatch)
            // 2. Save or delete transfer detail
            if (transfer != null) {
                transferDao.insertDetail(transfer)
            } else {
                transferDao.deleteDetail(batchNo, dispatch.gpilBaleNumber)
            }
            // 3. Update stock status
            val updatedRows = stockDao.updateBaleStatus(
                dispatch.gpilBaleNumber
            )
            if (updatedRows == 0) {
                throw IllegalStateException(
                    "Bale ${dispatch.gpilBaleNumber} not found in stock table"
                )
            }
            // 4. Refresh header counts
            refreshCounts(dispatch.shipmentNo, batchNo)
        }
    }



    suspend fun deleteBale(
        shipmentNo: String,
        batchNo: String,
        baleNo: String
    ) {
        db.withTransaction {
            // 1. Delete dispatch detail
            dispatchDao.deleteDetail(shipmentNo, baleNo)
            // 2. Delete transfer detail
            transferDao.deleteDetail(batchNo, baleNo)
            // 3. Restore stock status
            val updatedRows = stockDao.restoreBaleStatus(baleNo)

            if (updatedRows == 0) {
                throw IllegalStateException(
                    "Bale $baleNo not found in stock table"
                )
            }
            // 4. Refresh header counts
            refreshCounts(shipmentNo, batchNo)
        }
    }

    /** Header counters: dispatch bales and grade-transfer bales are counted separately. */
    private suspend fun refreshCounts(shipmentNo: String, batchNo: String) {
        dispatchDao.updateBaleCount(shipmentNo, dispatchDao.countDetails(shipmentNo))
        transferDao.updateBaleCount(shipmentNo, transferDao.countDetails(batchNo))
    }

    // -----------------------------------------------------
    // Hooks that need your stock / item tables
    // -----------------------------------------------------

    /**
     * Old app: classification grades for a bale = items of the same crop (bale chars 0-1)
     * and variety (chars 2-3) whose itemGrp is ICG, CLG or BYP, returning itemCode.
     * TODO: read this from your items table.
     */
    suspend fun getClassificationGrades(baleNo: String): List<String> {

        val stock = stockDao.getByBaleNumber(baleNo)
            ?: return emptyList()

        val crop = stock.crop.orEmpty()
        val variety = stock.variety.orEmpty()
        val currentGrade = stock.grade
            .takeUnless { it.isNullOrBlank() }
            ?: stock.buyeR_GRADE.orEmpty()

        if (crop.isBlank() || variety.isBlank()) {
            return emptyList()
        }

        return itemMasterDao.getAvailableGrades(
            crop = crop,
            variety = variety,
            currentGrade = currentGrade
        ).mapNotNull { it.itemCode?.trim() }
            .filter { it.isNotBlank() }
            .distinct()
    }

    /** Old app: updateStockData(baleNo, "INT", "N") when a bale is saved. TODO: your stock table. */
    private suspend fun markStockInProcess(baleNo: String) {
    }

    /** Old app: updateStockData(baleNo, "Y", "N") when a bale is deleted. TODO: your stock table. */
    private suspend fun releaseStock(baleNo: String) {
    }

    // =====================================================

    private fun errorText(code: Int, raw: String?): String {
        val msg = try {
            Gson().fromJson(raw, GtdInsertResponse::class.java)?.message
        } catch (_: Exception) {
            null
        }
        return msg ?: "Server error ($code)"
    }


    // =====================================================
// RETURN SYNC (changes made on other devices)
// =====================================================

    suspend fun pullGtdChanges(
        shipmentNo: String,
        ownAndroidId: String,
        hintChangeId: Long? = null
    ): GtdResult<Int> {
        return pullMutex.withLock {
            try {
                // SignalR announced a change we already have
                if (hintChangeId != null &&
                    hintChangeId <= (dispatchDao.getLastChangeId(shipmentNo) ?: 0L)
                ) {
                    return@withLock GtdResult.Success(0)
                }

                var applied = 0
                var batchSeen = ""

                for (page in 1..MAX_PULL_PAGES) {

                    val from = dispatchDao.getLastChangeId(shipmentNo) ?: 0L

                    val res = api.getGtdChanges(shipmentNo, from)

                    if (!res.isSuccessful) {
                        return@withLock GtdResult.Error(
                            errorText(res.code(), res.errorBody()?.string())
                        )
                    }

                    val changes = parseChanges(res.body()?.string().orEmpty())

                    if (changes.isEmpty()) break

                    val last = changes.maxOf { it.changeId }
                    if (last <= from) break

                    db.withTransaction {
                        for (change in changes.sortedBy { it.changeId }) {

                            if (batchSeen.isBlank()) {
                                batchSeen = change.payload?.str("BATCH_NO").orEmpty()
                            }

                            if (applyChange(change, ownAndroidId)) applied++
                        }

                        // remember where we stopped, even for skipped changes
                        dispatchDao.saveSyncState(GtdSyncStateEntity(shipmentNo, last))
                    }
                }

                if (applied > 0) {
                    val batchNo = dispatchDao.getHeader(shipmentNo)?.gtRefNo
                        ?.takeIf { it.isNotBlank() } ?: batchSeen

                    if (batchNo.isNotBlank()) {
                        db.withTransaction { refreshCounts(shipmentNo, batchNo) }
                    }
                }

                GtdResult.Success(applied)

            } catch (e: IOException) {
                GtdResult.Error("No network connection")
            } catch (e: Exception) {
                GtdResult.Error(e.message ?: "Return sync failed")
            }
        }
    }


    /** Shipment completed on another device: remove everything of it from this phone. */
    /** Shipment completed: remove everything of it from this phone. */
    suspend fun removeGtdShipmentLocally(shipmentNo: String) {
        db.withTransaction {
            val batchNo = dispatchDao.getHeader(shipmentNo)?.gtRefNo.orEmpty()

            dispatchDao.deleteDetailsOfShipment(shipmentNo)
            if (batchNo.isNotBlank()) transferDao.deleteDetailsOfBatch(batchNo)

            dispatchDao.deleteSyncState(shipmentNo)
            dispatchDao.deleteCompletionState(shipmentNo)
            dispatchDao.deleteHeader(shipmentNo)
            transferDao.deleteHeaderByShipment(shipmentNo)
        }
    }

    /** Returns true when the local tables were changed. */
    private suspend fun applyChange(change: GtdChange, ownAndroidId: String): Boolean {

        // made on this phone -> already saved locally
        if (ownAndroidId.isNotBlank() &&
            change.originDeviceId.contains(ownAndroidId, ignoreCase = true)
        ) return false

        val p = change.payload
        val shipmentNo = change.shipmentNo

        val baleNo = change.recordPrimaryKey.ifBlank { p?.str("GPIL_BALE_NUMBER").orEmpty() }
        if (baleNo.isBlank()) return false

        val existing = dispatchDao.findDetail(shipmentNo, baleNo)

        // a change of this phone is still waiting to upload -> it wins
        if (existing != null && existing.syncStatus != GtdDispatchDetailEntity.SYNC_SUCCESS) {
            return false
        }

        val batchNo = p?.str("BATCH_NO").orEmpty()
            .ifBlank { dispatchDao.getHeader(shipmentNo)?.gtRefNo.orEmpty() }

        // ---------- bale removed on another device ----------
        if (change.changeType == CHANGE_DELETE) {
            dispatchDao.deleteDetail(shipmentNo, baleNo)
            if (batchNo.isNotBlank()) transferDao.deleteDetail(batchNo, baleNo)
            stockDao.restoreBaleStatus(baleNo)
            return true
        }

        if (p == null) return false

        // ---------- insert / update ----------
        val process = change.processName.ifBlank { p.str("ProcessType") }.uppercase()
        val isGt = process == "GTD"

        // a GTD bale needs the batch number to keep its transfer row
        if (isGt && batchNo.isBlank()) return false

        val marked = p.num("MARKED_WT")
        val dispatchWeight = p.num("DISPATCH_WEIGHT")

        val dispatch = GtdDispatchDetailEntity(
            id = existing?.id ?: 0,
            shipmentNo = shipmentNo,
            detailId = p.str("DETAIL_ID"),
            gpilBaleNumber = baleNo,
            markedWeight = marked,
            dispatchWeight = dispatchWeight,
            fromSubinventoryCode = p.str("FROM_SUBINVENTORY_CODE"),
            toSubinventoryCode = p.str("TO_SUBINVENTORY_CODE"),
            grade = p.str("GRADE"),
            createdBy = p.str("CREATED_BY"),
            createdDate = p.str("CREATED_DATE"),
            senderOrgnCode = p.str("SENDER_ORGN_CODE"),
            receiverOrgnCode = p.str("RECEIVER_ORGN_CODE"),
            price = existing?.price ?: "0",                       // price is not in the payload
            tbLotNumber = p.str("TB_LOT"),
            purchaseDate = p.str("PURCHASE_DATE"),
            // the payload has no weighed flag: a weight different from the marked weight means weighed
            dispatchWeighmentStatus = if (dispatchWeight != marked) "Y" else "N",
            isGradeTransfer = isGt,
            deviceId = p.str("DEVICE_ID")
        )

        dispatchDao.insertDetail(dispatch)
        dispatchDao.findDetail(shipmentNo, baleNo)?.let {
            dispatchDao.markDetailSynced(it.id, SYNCED_MESSAGE)
        }

        if (isGt) {
            // GTD -> second table too
            val existingTransfer = transferDao.findDetail(batchNo, baleNo)

            val transfer = GtdTransferDetailEntity(
                id = existingTransfer?.id ?: 0,
                batchNo = batchNo,
                detailId = p.str("GTDETAIL_ID"),
                gpilBaleNumber = p.str("GTGPIL_BALE_NUMBER").ifBlank { baleNo },
                issuedGrade = p.str("GTISSUED_GRADE"),
                classificationGrade = p.str("GTCLASSIFICATION_GRADE"),
                markedWt = p.num("GTMARKED_WT"),
                weightBeforeClassify = p.num("GTWEIGHT_BEFORE_CLASSIFY"),
                weightAfterClassify = p.num("GTWEIGHT_AFTER_CLASSIFICATION"),
                fromSubinventoryCode = p.str("GTFROM_SUBINVENTORY_CODE"),
                toSubinventoryCode = p.str("GTTO_SUBINVENTORY_CODE"),
                createdBy = p.str("GTCREATED_BY"),
                createdDate = p.str("GTCREATED_DATE").replace('T', ' '),
                currOrgnCode = p.str("CURR_ORGN_CODE")
            )

            transferDao.insertDetail(transfer)
            transferDao.findDetail(batchNo, baleNo)?.let {
                transferDao.markDetailSynced(it.id, SYNCED_MESSAGE)
            }

        } else if (batchNo.isNotBlank()) {
            // DISPATCH -> single table; drop an old transfer row if the bale was GTD before
            transferDao.deleteDetail(batchNo, baleNo)
        }

        // the bale is now in process on another device
        stockDao.updateBaleStatus(baleNo)

        return true
    }


    // =====================================================
// COMPLETE  (1. grade transfer, 2. dispatch)
// =====================================================

    fun observeGradeTransferCompleted(shipmentNo: String) =
        dispatchDao.observeGradeTransferCompleted(shipmentNo)

    /** Step 1. On success the shipment is marked "grade transfer completed" on this phone. */
    suspend fun completeGradeTransfer(
        shipmentNo: String,
        batchNo: String,
        totalBales: Int
    ): GtdResult<String> {
        return try {
            val res = api.completeGTGradeTransfer(
                CompleteGTGradeTransferRequest(batchNo = batchNo, totalBales = totalBales)
            )
            val body = res.body()

            when {
                !res.isSuccessful ->
                    GtdResult.Error(errorText(res.code(), res.errorBody()?.string()))

                body == null ->
                    GtdResult.Error("Empty response from server")

                !body.statusCode.equals("SUCCESS", ignoreCase = true) ->
                    GtdResult.Error(body.message ?: "Grade transfer not completed")

                else -> {
                    dispatchDao.saveCompletionState(GtdCompletionStateEntity(shipmentNo, true))
                    GtdResult.Success(shipmentNo, body.message.orEmpty())
                }
            }
        } catch (e: IOException) {
            GtdResult.Error("No network connection")
        } catch (e: Exception) {
            GtdResult.Error(e.message ?: "Something went wrong")
        }
    }

    /** Step 2. On success the shipment is removed from this phone. Returns the main shipment no. */
    suspend fun completeDispatch(shipmentNo: String, totalBales: Int): GtdResult<String> {
        return try {
            val res = api.completeGtdDispatch(
                CompleteGtdDispatchRequest(
                    shipmentNo = shipmentNo,
                    totalBales = totalBales.toString()
                )
            )
            val body = res.body()

            when {
                !res.isSuccessful ->
                    GtdResult.Error(errorText(res.code(), res.errorBody()?.string()))

                body == null ->
                    GtdResult.Error("Empty response from server")

                else -> {
                    // trust data.isSuccess when it is there, otherwise the status code
                    val success = body.data?.isSuccess
                        ?: body.statusCode.equals("SUCCESS", ignoreCase = true)

                    if (!success) {
                        GtdResult.Error(
                            body.data?.output?.takeIf { it.isNotBlank() }
                                ?: body.message
                                ?: "Dispatch not completed"
                        )
                    } else {
                        removeGtdShipmentLocally(shipmentNo)

                        GtdResult.Success(
                            body.data?.mainShipmentNo?.takeIf { it.isNotBlank() } ?: shipmentNo,
                            body.message.orEmpty()
                        )
                    }
                }
            }
        } catch (e: IOException) {
            GtdResult.Error("No network connection")
        } catch (e: Exception) {
            GtdResult.Error(e.message ?: "Something went wrong")
        }
    }

    /**
     * Grade transfer completed on another device (SignalR).
     * The event may carry the shipment no or only the batch no. Returns the shipment no.
     */
    suspend fun markGradeTransferCompletedLocally(shipmentNo: String, batchNo: String): String? {

        val resolved = shipmentNo.ifBlank {
            dispatchDao.getHeaderByBatch(batchNo)?.shipmentNo.orEmpty()
        }

        if (resolved.isBlank()) return null

        dispatchDao.saveCompletionState(GtdCompletionStateEntity(resolved, true))
        return resolved
    }
}






// ---------- mappers ----------

// ---------- return sync parsing ----------

private data class GtdChange(
    val changeId: Long,
    val shipmentNo: String,
    val processName: String,
    val recordPrimaryKey: String,
    val changeType: Int,
    val originDeviceId: String,
    val payload: JsonObject?
)

private fun parseChanges(raw: String): List<GtdChange> {

    if (raw.isBlank()) return emptyList()

    val data = JsonParser.parseString(raw).asJsonObject.getAsJsonArray("data")
        ?: return emptyList()

    return data.map { element ->
        val o = element.asJsonObject

        val payload = try {
            o.str("payload").takeIf { it.isNotBlank() }
                ?.let { JsonParser.parseString(it).asJsonObject }
        } catch (_: Exception) {
            null
        }

        GtdChange(
            changeId = o.get("changeId")?.asLong ?: 0L,
            shipmentNo = o.str("shipmentNo"),
            processName = o.str("processName"),
            recordPrimaryKey = o.str("recordPrimaryKey"),
            changeType = o.get("changeType")?.asInt ?: 0,
            originDeviceId = o.str("originDeviceId"),
            payload = payload
        )
    }
}

private fun JsonObject.str(key: String): String {
    val e = get(key)
    return if (e == null || e.isJsonNull) "" else e.asString
}

private fun JsonObject.num(key: String): String = str(key).ifBlank { "0" }

private fun GtdDispatchDetailEntity.toUploadRecord(
    transfer: GtdTransferDetailEntity?,
    batchNo: String,
    currentOrgnCode: String
): GtdDetailsUploadRecord {

    // GTD must have its corresponding transfer record.
    val gt = if (isGradeTransfer) {
        requireNotNull(transfer) {
            "GTD transfer record missing for bale: $gpilBaleNumber"
        }
    } else {
        null
    }

    return GtdDetailsUploadRecord(
        shipmentNo = shipmentNo,
        detailId = detailId,
        gpilBaleNumber = gpilBaleNumber,
        grade = grade,
        markedWt = markedWeight.toDoubleOrNull() ?: 0.0,
        dispatchWeight = dispatchWeight.toDoubleOrNull() ?: 0.0,
        fromSubinventoryCode = fromSubinventoryCode,
        toSubinventoryCode = toSubinventoryCode,
        status = status,
        headerStatus = headerStatus,
        createdBy = createdBy,
        createdDate = createdDate,
        attribute4 = tbLotNumber,
        attribute5 = purchaseDate.ifBlank { null },
        attribute6 = if (isGradeTransfer) "GTD" else "DISPATCH",
        senderOrgnCode = senderOrgnCode,
        receiverOrgnCode = receiverOrgnCode,
        dispatchWeighmentStatus = dispatchWeighmentStatus,
        deviceName = deviceId,
        duFlag = "GTD2",
        batchNo = batchNo,
        gtDetailId = gt?.detailId.orEmpty(),
        gtGpilBaleNumber = gt?.gpilBaleNumber.orEmpty(),
        gtIssuedGrade = gt?.issuedGrade,
        gtClassificationGrade = gt?.classificationGrade,
        gtMarkedWt = gt?.markedWt?.toDoubleOrNull() ?: 0.0,
        gtWeightBeforeClassify = gt?.weightBeforeClassify?.toDoubleOrNull() ?: 0.0,
        gtWeightAfterClassification = gt?.weightAfterClassify?.toDoubleOrNull() ?: 0.0,
        gtFromSubinventoryCode = gt?.fromSubinventoryCode,
        gtToSubinventoryCode = gt?.toSubinventoryCode,
        gtCreatedBy = gt?.createdBy,
        gtCreatedDate = gt?.createdDate,
        gtStatus = gt?.status,
        gtHeaderStatus = gt?.headerStatus,
        currentOrgnCode = currentOrgnCode,
        processType = if (isGradeTransfer) "GTD" else "DISPATCH",
        deviceId = deviceId
    )
}

private fun GtdInsertRequest.toDispatchEntity(shipmentNo: String, batchNo: String) =
    GtdDispatchHeaderEntity(
        shipmentNo = shipmentNo,
        senderOrgnCode = senderOrgnCode,
        receiverOrgnCode = receiverOrgnCode,
        senderDate = senderDate,
        sentBy = sentBy,
        senderTruckNo = senderTruckNo,
        rcNo = rcNo,
        driverName = driverName,
        drivingLicenceNo = drivingLicenceNo,
        phoneNumber = phoneNumber,
        typeOfTruck = typeOfTruck,
        transportName = transportName,
        frieghtCharges = frieghtCharges,
        uom = uom,
        status = status,
        attribute1 = attribute1.toString(),
        attribute2 = attribute2,
        attribute3 = attribute3,
        attribute4 = attribute4,
        typeOfDispatch = "GTD",
        weighmentType = weighmentType,
        isWmsShipment = isWmsShipment,
        gtRefNo = batchNo
    )

private fun GtdInsertRequest.toTransferEntity(shipmentNo: String, batchNo: String) =
    GtdGradeTransferHeaderEntity(
        batchNo = batchNo,
        orgnCode = orgnCode,
        classifierName = classifierName,
        recipeCode = recipeCode,
        classificationDate = classificationDate,
        reasoningCode = reasoningCode,
        createdBy = createdBy,
        createdDate = createdDate,
        status = gtStatus,
        attribute4 = attribute4,
        shipmentRefNo = shipmentNo
    )

private fun GtdDispatchDto.toEntity() = GtdDispatchHeaderEntity(
    shipmentNo = shipmentNo,
    senderOrgnCode = senderOrgnCode.orEmpty(),
    receiverOrgnCode = receiverOrgnCode.orEmpty(),
    senderDate = senderDate.orEmpty(),
    sentBy = sentBy.orEmpty(),
    senderTruckNo = senderTruckNo.orEmpty(),
    rcNo = rcNo.orEmpty(),
    driverName = driverName.orEmpty(),
    drivingLicenceNo = drivingLicenceNo.orEmpty(),
    phoneNumber = phoneNumber.orEmpty(),
    typeOfTruck = typeOfTruck.orEmpty(),
    transportName = transportName.orEmpty(),
    frieghtCharges = frieghtCharges ?: 0.0,
    uom = uom.orEmpty(),
    status = status.orEmpty(),
    attribute1 = attribute1.orEmpty(),
    attribute2 = attribute2.orEmpty(),
    attribute3 = attribute3.orEmpty(),
    attribute4 = attribute4.orEmpty(),
    typeOfDispatch = typeOfDispatch ?: "GTD",
    weighmentType = weighmentType.orEmpty(),
    isWmsShipment = isWmsShipment ?: "N",
    gtRefNo = gtRefNo.orEmpty()
)

private fun GtdTransferDto.toEntity() = GtdGradeTransferHeaderEntity(
    batchNo = batchNo,
    orgnCode = orgnCode.orEmpty(),
    classifierName = classifierName.orEmpty(),
    recipeCode = recipeCode.orEmpty(),
    classificationDate = classificationDate.orEmpty(),
    reasoningCode = reasoningCode.orEmpty(),
    createdBy = createdBy.orEmpty(),
    createdDate = createdDate.orEmpty(),
    status = status.orEmpty(),
    attribute4 = attribute4.orEmpty(),
    shipmentRefNo = shipmentRefNo.orEmpty()
)
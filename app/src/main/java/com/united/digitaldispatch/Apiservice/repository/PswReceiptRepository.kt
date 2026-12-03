package com.united.digitaldispatch.Apiservice.repository

import com.united.digitaldispatch.Apiservice.network.ApiService
import com.united.digitaldispatch.PSWReceipt.models.PswReceiptHeaderDto
import com.united.digitaldispatch.data.local.dao.PswReceiptHeaderDao
import com.united.digitaldispatch.data.local.entity.PswReceiptHeaderEntity
import kotlinx.coroutines.flow.Flow
import com.united.digitaldispatch.PSWReceipt.models.PswReceiptBaleDto
import com.united.digitaldispatch.data.local.dao.PswReceiptDetailDao
import com.united.digitaldispatch.data.local.entity.PswReceiptDetailEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import java.text.SimpleDateFormat
import java.util.Date
import androidx.room.withTransaction
import com.united.digitaldispatch.data.local.AppDatabase
import com.united.digitaldispatch.data.local.entity.DispatchSyncState
import com.united.digitaldispatch.sync.ReceiptChangeParser
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.united.digitaldispatch.Dispatch.models.UploadSummary
import com.united.digitaldispatch.PSWReceipt.models.PswReceiptUploadRequest
import com.united.digitaldispatch.PSWReceipt.models.PswReceiptUploadRecord
import java.util.Locale
import com.united.digitaldispatch.PSWReceipt.models.PSWReceiptCompleteRequest
import com.united.digitaldispatch.PSWReceipt.models.PSWReceiptCompleteResponse

class PswReceiptRepository(
    private val api: ApiService,
    private val dao: PswReceiptHeaderDao,
    private val detailDao: PswReceiptDetailDao,
    private val db: AppDatabase
) {

    private companion object {
        const val MAX_UPLOAD_ATTEMPTS = 5
        const val UPLOAD_BATCH_SIZE = 50
        const val PSW_PROCESS_TYPE = "PSW-RECEIPT"
        val pullMutex = Mutex()
    }

    fun observeHeaders(): Flow<List<PswReceiptHeaderEntity>> {
        return dao.observeAll()
    }

    suspend fun syncPswReceiptHeaders(orgCode: String): Result<Int> {
        return try {

            val response = api.getPswReceiptHeaders(orgCode)

            if (response.code() == 404) {
                dao.clear()
                return Result.success(0)
            }

            if (!response.isSuccessful) {
                return Result.failure(
                    Exception("HTTP Error: ${response.code()}")
                )
            }

            val body = response.body()
                ?: return Result.failure(
                    Exception("Empty server response")
                )

            when (body.statusCode?.uppercase()) {

                "SUCCESS" -> {

                    val serverHeaders = body.data.orEmpty()

                    // Preserve locally stored weighment types.
                    val existingTypes = dao.getAllWeighTypes()
                        .associate { it.shipmentNo to it.recevWeighType }

                    val entities = serverHeaders.map { dto ->

                        dto.toEntity(
                            existingTypes[dto.shipmentNo]
                        )
                    }

                    dao.replaceAll(entities)

                    Result.success(entities.size)
                }

                "NO_DATA", "NOT_FOUND" -> {
                    dao.clear()
                    Result.success(0)
                }

                else -> {
                    Result.failure(
                        Exception(body.message ?: "Unable to fetch PSW receipt headers")
                    )
                }
            }

        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ------------------------------------------------
// PSW RECEIPT DETAILS - OBSERVATION
// ------------------------------------------------

    fun observePswReceiptDetails(shipmentNo: String) =
        detailDao.observeByShipment(shipmentNo)

    fun observePswTotal(shipmentNo: String) =
        detailDao.observeTotal(shipmentNo)

    fun observePswReceived(shipmentNo: String) =
        detailDao.observeReceived(shipmentNo)

    fun observePswWeighed(shipmentNo: String) =
        detailDao.observeWeighed(shipmentNo)

    fun observePswPending(shipmentNo: String) =
        detailDao.observePending(shipmentNo)


    suspend fun downloadPswReceiptBales(
        shipmentNo: String
    ): Result<Int> = withContext(Dispatchers.IO) {

        try {
            val response = api.getPswReceiptBales(shipmentNo)

            if (!response.isSuccessful) {
                return@withContext Result.failure(
                    Exception("HTTP Error: ${response.code()}")
                )
            }

            val body = response.body()
                ?: return@withContext Result.failure(
                    Exception("Empty PSW receipt bales response")
                )

            when (body.statusCode?.uppercase()) {

                "SUCCESS" -> {

                    val entities = body.data.orEmpty().mapNotNull { dto ->

                        if (
                            dto.shipmentNo.isNullOrBlank() ||
                            dto.detailId.isNullOrBlank() ||
                            dto.baleNumber.isNullOrBlank()
                        ) {
                            null
                        } else {
                            val entity = dto.toPswDetailEntity()

                            android.util.Log.d(
                                "PSW_RECEIPT_DEBUG",
                                "Bale=${dto.baleNumber}, API Status=${dto.status}, " +
                                        "Entity Status=${entity.status}, " +
                                        "Sync Status=${entity.syncStatus}"
                            )

                            entity
                        }
                    }

                    // Insert missing bales, but do not rely on IGNORE alone:
                    // Android Auto Backup can restore an older Room database after reinstall.
                    // Reconcile every server-confirmed RCV bale as SUCCESS, even if a stale
                    // restored row already exists locally.
                    detailDao.insertAll(entities)

                    entities
                        .filter {
                            it.status.equals(
                                PswReceiptDetailEntity.STATUS_RECEIVED,
                                ignoreCase = true
                            )
                        }
                        .forEach { serverBale ->
                            detailDao.markServerReceived(
                                shipmentNo = shipmentNo,
                                bale = serverBale.baleNumber,
                                receiptWeight = serverBale.receiptWeight,
                                weightStatus = serverBale.weightStatus,
                                weighType = serverBale.recevWeighType,
                                unloading = serverBale.unloadingDatetime,
                                processType = serverBale.processType,
                                deviceId = serverBale.deviceId
                            )
                        }

                    android.util.Log.d(
                        "PSW_RECEIPT_DEBUG",
                        "Downloaded ${entities.size} bales for $shipmentNo; " +
                                "server-confirmed RCV rows reconciled"
                    )

                    // IMPORTANT: Return Result<Int> from SUCCESS branch
                    Result.success(entities.size)
                }

                "NO_DATA", "NOT_FOUND" -> {
                    Result.success(0)
                }

                else -> {
                    Result.failure(
                        Exception(
                            body.message
                                ?: "Unable to download PSW receipt bales"
                        )
                    )
                }
            }

        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure<Int>(e)
        }
    }


// =====================================================
// PSW RECEIPT DETAILS
// =====================================================

    suspend fun findBale(
        shipmentNo: String,
        baleNo: String
    ): PswReceiptDetailEntity? {
        return detailDao.findBale(shipmentNo, baleNo)
    }

    suspend fun getHeaderWeighType(shipmentNo: String): String? {
        return dao.getByShipmentNo(shipmentNo)?.recevWeighType
    }

    // Header weigh type first, then an already-received bale.
    suspend fun resolveWeighType(shipmentNo: String): String? {
        return getHeaderWeighType(shipmentNo)
            ?.takeIf { it.isNotBlank() }
            ?: detailDao.firstReceivedWeighType(shipmentNo)
    }

    suspend fun updateReceivedWeighType(
        shipmentNo: String,
        type: String
    ) {
        detailDao.updateReceivedWeighType(shipmentNo, type)
    }

    // Save one received PSW bale locally.
    suspend fun saveReceivedBale(
        shipmentNo: String,
        baleNo: String,
        receiptWeight: Double,
        weightStatus: String,
        weighType: String,
        userId: String,
        deviceId: String
    ): Boolean {

        val before = detailDao.receivedCount(shipmentNo)

        val date = SimpleDateFormat(
            "yyyy-MM-dd HH:mm:ss",
            Locale.US
        ).format(Date())

        val updated = detailDao.markReceived(
            shipmentNo = shipmentNo,
            baleNo = baleNo,
            receiptWeight = receiptWeight,
            weightStatus = weightStatus,
            weighType = weighType,
            userId = userId,
            date = date,
            deviceId = deviceId
        )

        if (updated == 0) {
            throw IllegalStateException("PSW Bale not found in this shipment")
        }

        // First received bale decides the shipment weighment type.
        if (before == 0) {
            dao.setWeighTypeIfBlank(shipmentNo, weighType)
        }

        return before == 0
    }

    private fun PswReceiptBaleDto.toPswDetailEntity(): PswReceiptDetailEntity {

        val serverStatus = status?.trim()?.takeIf { it.isNotBlank() } ?: "INT"

        return PswReceiptDetailEntity(
            shipmentNo = shipmentNo!!,
            detailId = detailId!!,
            baleNumber = baleNumber!!,
            grade = grade,
            markedWt = markedWt ?: 0.0,
            dispatchWeight = dispatchWeight ?: 0.0,
            receiptWeight = receiptWeight,
            fromSubinventoryCode = fromSubinventoryCode,
            toSubinventoryCode = toSubinventoryCode,
            remarks = remarks,
            loadingDatetime = loadingDatetime,
            unloadingDatetime = unloadingDatetime,
            status = serverStatus,
            headerStatus = headerStatus ?: "Y",
            createdBy = createdBy,
            createdDate = createdDate,
            senderOrgnCode = senderOrgnCode,
            receiverOrgnCode = receiverOrgnCode,
            weightStatus = weightStatus,
            recevWeighType = recevWeighType,
            dispatchWeighmentStatus = dispatchWeighmentStatus,
            processType = processType,
            deviceId = deviceId,

            // Server-confirmed received bales must never be queued for upload again.
            syncStatus = if (
                serverStatus.equals(
                    PswReceiptDetailEntity.STATUS_RECEIVED,
                    ignoreCase = true
                )
            ) {
                PswReceiptDetailEntity.SYNC_SUCCESS
            } else {
                PswReceiptDetailEntity.SYNC_PENDING
            }
        )
    }

    suspend fun uploadPendingPswReceiptDetails(): Result<UploadSummary> =
        withContext(Dispatchers.IO) {
            try {
                var uploaded = 0
                var failed = 0

                val shipmentNo = detailDao.getNextUnsyncedShipment(
                    MAX_UPLOAD_ATTEMPTS
                ) ?: return@withContext Result.success(
                    UploadSummary(0, 0, detailDao.countUnsynced())
                )

                val pending = detailDao.getUnsyncedByShipment(
                    shipmentNo = shipmentNo,
                    maxAttempts = MAX_UPLOAD_ATTEMPTS,
                    limit = UPLOAD_BATCH_SIZE
                )

                if (pending.isEmpty()) {
                    return@withContext Result.success(
                        UploadSummary(0, 0, detailDao.countUnsynced())
                    )
                }

                val request = PswReceiptUploadRequest(
                    records = pending.map { it.toPswUploadRecord() }
                )

                val response = api.uploadPswReceiptBales(request)

                if (!response.isSuccessful) {
                    throw Exception(
                        "PSW Receipt upload failed: HTTP ${response.code()}"
                    )
                }


                val body = response.body()
                    ?: throw Exception("PSW Receipt upload response is empty")

                val items = body.receiptDetailsResponse.orEmpty()

                if (!body.isSuccess && items.isEmpty()) {
                    throw Exception(
                        body.message ?: "PSW Receipt upload was not accepted"
                    )
                }

                items.forEach { item ->

                    val bale = item.baleNumber
                        ?.takeIf { it.isNotBlank() }
                        ?: return@forEach

                    // Only update bales belonging to this shipment and batch.
                    if (pending.none { it.baleNumber == bale }) {
                        return@forEach
                    }

                    val reason = item.reason
                        ?.takeIf { it.isNotBlank() }

                    when {
                        item.status.equals("Duplicate", ignoreCase = true) -> {
                            detailDao.markSynced(
                                shipmentNo,
                                bale,
                                reason ?: "Already received"
                            )
                            uploaded++
                        }

                        item.status.equals("Success", ignoreCase = true) -> {
                            detailDao.markSynced(
                                shipmentNo,
                                bale,
                                reason ?: "Uploaded successfully"
                            )
                            uploaded++
                        }

                        else -> {
                            detailDao.markFailed(
                                shipmentNo,
                                bale,
                                reason ?: "Upload failed"
                            )
                            failed++
                        }
                    }
                }

                Result.success(
                    UploadSummary(
                        uploaded,
                        failed,
                        detailDao.countUnsynced()
                    )
                )

            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e(
                    "PswReceiptRepository",
                    "PSW Receipt upload failed",
                    e
                )
                Result.failure(e)
            }
        }
    private fun PswReceiptDetailEntity.toPswUploadRecord() =
        PswReceiptUploadRecord(
            shipmenT_NO = shipmentNo,
            detaiL_ID = detailId,
            gpiL_BALE_NUMBER = baleNumber,
            markeD_WT = markedWt,
            dispatcH_WEIGHT = dispatchWeight,
            receipT_WEIGHT = receiptWeight,
            froM_SUBINVENTORY_CODE = fromSubinventoryCode.orEmpty(),
            tO_SUBINVENTORY_CODE = toSubinventoryCode.orEmpty(),
            remarks = remarks.orEmpty(),
            loadinG_DATETIME = loadingDatetime.orEmpty(),
            unloadinG_DATETIME = unloadingDatetime
                ?: lastUpdatedDate.orEmpty(),
            status = status,
            headeR_STATUS = headerStatus,
            createD_BY = createdBy.orEmpty(),
            createD_DATE = createdDate.orEmpty(),
            grade = grade.orEmpty(),
            receiveR_ORGN_CODE = receiverOrgnCode.orEmpty(),
            sendeR_ORGN_CODE = senderOrgnCode.orEmpty(),
            receV_WEIGH_TYPE = recevWeighType.orEmpty(),
            weighT_STATUS = weightStatus.orEmpty(),
            dispatcH_WEIGHMENT_STATUS =
                dispatchWeighmentStatus.orEmpty(),
            processType = PSW_PROCESS_TYPE,
            devicE_ID = deviceId.orEmpty()
        )

    private fun pswReceiptStateKey(shipmentNo: String) =
        "PSW_RCPT:$shipmentNo"


    suspend fun pullPswReceiptChanges(
        shipmentNo: String,
        hintChangeId: Long? = null
    ): Result<Int> = pullMutex.withLock {

        try {
            val stateDao = db.dispatchSyncStateDao()
            val key = pswReceiptStateKey(shipmentNo)

            val lastId = stateDao.getLastChangeId(key) ?: 0L

            // SignalR may announce an older change already downloaded.
            if (hintChangeId != null && hintChangeId <= lastId) {
                return@withLock Result.success(0)
            }

            val response = api.getPswReceiptChanges(shipmentNo, lastId)

            if (!response.isSuccessful) {
                throw Exception(
                    "PSW Receipt changes API failed: ${response.code()}"
                )
            }

            val raw = response.body()?.string().orEmpty()

            android.util.Log.d(
                "PswReceiptRepository",
                "PSW Receipt changes raw: ${raw.take(500)}"
            )

            val parsed = ReceiptChangeParser.parse(raw)

            if (!parsed.isSuccess) {
                val message = parsed.message.lowercase()

                if (
                    message.contains("no new changes") ||
                    message.contains("no changes") ||
                    message.contains("no data")
                ) {
                    return@withLock Result.success(0)
                }

                throw Exception(
                    parsed.message.ifBlank {
                        "PSW Receipt changes were not accepted"
                    }
                )
            }

            var applied = 0
            var maxId = lastId

            db.withTransaction {

                parsed.changes
                    .sortedBy { it.changeId }
                    .forEach { change ->

                        if (applyPswReceiptChange(change, shipmentNo)) {
                            applied++
                        }

                        if (change.changeId > maxId) {
                            maxId = change.changeId
                        }
                    }

                if (maxId > lastId) {
                    stateDao.save(
                        DispatchSyncState(key, maxId)
                    )
                }
            }

            android.util.Log.d(
                "PswReceiptRepository",
                "PSW Receipt changes: applied=$applied lastChangeId=$maxId"
            )

            Result.success(applied)

        } catch (e: CancellationException) {
            throw e

        } catch (e: Exception) {
            android.util.Log.e(
                "PswReceiptRepository",
                "PSW Receipt changes failed",
                e
            )

            Result.failure(e)
        }
    }


    private suspend fun applyPswReceiptChange(
        change: ReceiptChangeParser.Change,
        shipmentNo: String
    ): Boolean {

        val payload = change.payload ?: return false

        val bale = ReceiptChangeParser.str(
            payload, "BaleNumber"
        ) ?: return false

        val status = ReceiptChangeParser.str(
            payload, "Status"
        ) ?: return false

        if (!status.equals(
                PswReceiptDetailEntity.STATUS_RECEIVED,
                ignoreCase = true
            )
        ) {
            return false
        }

        // Only update a bale that exists in this shipment.
        val existing = detailDao.findBale(shipmentNo, bale)
            ?: return false

        // A remote RCV event is server confirmation. It must reconcile a stale
        // locally restored PENDING/FAILED row to SUCCESS as well.
        val weighType = ReceiptChangeParser.str(
            payload, "RecevWeighType"
        )?.takeIf { it.isNotBlank() }

        detailDao.applyRemoteReceipt(
            shipmentNo = shipmentNo,
            bale = bale,
            receiptWeight = ReceiptChangeParser.dbl(
                payload, "ReceiptWeight"
            ),
            status = status,
            weightStatus = ReceiptChangeParser.str(
                payload, "WeightStatus"
            )?.takeIf { it.isNotBlank() },
            weighType = weighType,
            unloading = ReceiptChangeParser.str(
                payload, "UnloadingDateTime"
            ),
            processType = ReceiptChangeParser.str(
                payload, "ProcessType"
            ),
            deviceId = ReceiptChangeParser.str(
                payload, "DeviceId"
            )
        )

        if (weighType != null) {
            dao.setWeighTypeIfBlank(shipmentNo, weighType)
        }

        return true
    }

    private fun PswReceiptHeaderDto.toEntity(
        localWeighType: String?
    ): PswReceiptHeaderEntity {

        val finalWeighType =
            if (recevWeighType.isNullOrBlank()) {
                localWeighType
            } else {
                recevWeighType
            }

        return PswReceiptHeaderEntity(
            shipmentNo = shipmentNo,
            senderOrgnCode = senderOrgnCode,
            receiverOrgnCode = receiverOrgnCode,
            senderDate = senderDate,
            sentBy = sentBy,
            senderTruckNo = senderTruckNo,
            rcNo = rcNo,
            driverName = driverName,
            drivingLicenceNo = drivingLicenceNo,
            transportName = transportName,
            frieghtCharges = frieghtCharges,
            uom = uom,
            status = status,
            attribute1 = attribute1,
            attribute2 = attribute2,
            attribute3 = attribute3,
            receiptName = receiptName,
            recevWeighType = finalWeighType
        )
    }


// ---------------- COMPLETE PSW RECEIPT ----------------

    suspend fun completePswReceipt(
        shipmentNo: String
    ): Result<com.united.digitaldispatch.PSWReceipt.models.PSWReceiptCompleteData> =
        withContext(Dispatchers.IO) {

            try {
                // Every received bale must be uploaded first.
                val pending = detailDao.countUnsyncedByShipment(shipmentNo)

                if (pending > 0) {
                    throw Exception(
                        "$pending bale(s) not uploaded yet. Connect to the network and try again."
                    )
                }

                val header = dao.getByShipmentNo(shipmentNo)
                    ?: throw Exception("PSW Receipt header not found on this device")

                val request = PSWReceiptCompleteRequest(
                    shipmentNo = shipmentNo,
                    senderOrgnCode = header.senderOrgnCode.orEmpty(),
                    receiverOrgnCode = header.receiverOrgnCode.orEmpty(),
                    senderDate = header.senderDate.orEmpty(),
                    sentBy = header.sentBy.orEmpty(),
                    deviceRcvBalesCount = detailDao.receivedCount(shipmentNo)
                )

                val response = api.completePSWReceipt(request)

                val body = response.body()
                    ?: parsePswReceiptCompleteError(
                        response.errorBody()?.string()
                    )

                val data = body?.data

                if (!response.isSuccessful || data == null || !data.isSuccess) {
                    throw Exception(
                        data?.output?.takeIf { it.isNotBlank() }
                            ?: body?.message?.takeIf { it.isNotBlank() }
                            ?: "Complete PSW Receipt failed: ${response.code()}"
                    )
                }

                removePswReceiptShipmentLocally(shipmentNo)

                Result.success(data)

            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e(
                    "PswReceiptRepository",
                    "Complete PSW Receipt failed",
                    e
                )
                Result.failure(e)
            }
        }

    private fun parsePswReceiptCompleteError(
        raw: String?
    ): PSWReceiptCompleteResponse? =
        try {
            com.google.gson.Gson().fromJson(
                raw,
                PSWReceiptCompleteResponse::class.java
            )
        } catch (_: Exception) {
            null
        }


    // Remove only the completed PSW Receipt shipment locally.
    suspend fun removePswReceiptShipmentLocally(shipmentNo: String) {
        withContext(Dispatchers.IO) {
            db.withTransaction {
                detailDao.deleteByShipment(shipmentNo)

                db.dispatchSyncStateDao().deleteByShipment(
                    pswReceiptStateKey(shipmentNo)
                )

                dao.deleteByShipmentNo(shipmentNo)
            }
        }
    }

}

package com.united.digitaldispatch.GTDispatch.repository

import androidx.room.withTransaction
import com.google.gson.Gson
import com.united.digitaldispatch.Apiservice.network.ApiService
import com.united.digitaldispatch.GTDispatch.models.GtdDispatchDto
import com.united.digitaldispatch.GTDispatch.models.GtdInsertRequest
import com.united.digitaldispatch.GTDispatch.models.GtdInsertResponse
import com.united.digitaldispatch.GTDispatch.models.GtdTransferDto
import com.united.digitaldispatch.data.local.AppDatabase
import com.united.digitaldispatch.data.local.dao.GTDDispatchDao
import com.united.digitaldispatch.data.local.dao.GTDTransferDao
import com.united.digitaldispatch.data.local.entity.GtdDispatchHeaderEntity
import com.united.digitaldispatch.data.local.entity.GtdGradeTransferHeaderEntity
import java.io.IOException

sealed class GtdResult<out T> {
    data class Success<T>(val data: T, val message: String = "") : GtdResult<T>()
    data class Error(val message: String) : GtdResult<Nothing>()
}

class GtdRepository(
    private val api: ApiService,
    private val db: AppDatabase,
    private val dispatchDao: GTDDispatchDao,
    private val transferDao: GTDTransferDao
) {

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
            android.util.Log.e(
                "GTD_API_DEBUG",
                "HTTP: ${res.code()}, URL: ${res.raw().request.url}"
            )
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

    suspend fun updateBaleCount(shipmentNo: String, count: Int) = db.withTransaction {
        dispatchDao.updateBaleCount(shipmentNo, count)
        transferDao.updateBaleCount(shipmentNo, count)
    }

    private fun errorText(code: Int, raw: String?): String {
        val msg = try {
            Gson().fromJson(raw, GtdInsertResponse::class.java)?.message
        } catch (_: Exception) {
            null
        }
        return msg ?: "Server error ($code)"
    }
}

// ---------- mappers ----------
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
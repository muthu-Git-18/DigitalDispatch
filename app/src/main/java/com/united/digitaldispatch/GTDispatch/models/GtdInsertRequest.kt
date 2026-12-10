package com.united.digitaldispatch.GTDispatch.models

import com.google.gson.annotations.SerializedName

// ---------- POST GTD/insert-gtd-hdr ----------
data class GtdInsertRequest(
    val shipmentNo: String,
    val senderOrgnCode: String,
    val receiverOrgnCode: String,
    val senderDate: String,
    val sentBy: String,
    val senderTruckNo: String,
    val rcNo: String,
    val driverName: String,
    val drivingLicenceNo: String,
    val transportName: String,
    @SerializedName("phone_Number") val phoneNumber: String,
    val typeOfTruck: String,
    val frieghtCharges: Double,
    val uom: String,
    val status: String = "INT",
    val attribute1: Double,                 // same value as frieghtCharges
    val attribute2: String,                 // sender org
    val attribute3: String,                 // receiver org
    val isWmsShipment: String = "N",
    val attribute4: String = "",
    val attribute5: String = "GTD",
    val weighmentType: String,
    val batchNo: String,
    val orgnCode: String,
    val classifierName: String,
    val recipeCode: String = "RE-CLASSIFICATION",
    val classificationDate: String,
    val reasoningCode: String = "1",
    val createdBy: String,
    val createdDate: String,
    val gtStatus: String = "Y"
)

data class GtdInsertResponse(
    val statusCode: String?,
    val message: String?,
    @SerializedName("isInserted") val isInserted: Boolean = false,
    val shipmentNo: String?,
    val batchNo: String?
)

// ---------- GET header list ----------
data class GtdHeaderListResponse(
    val statusCode: String?,
    val message: String?,
    val data: GtdHeaderListData?
)

data class GtdHeaderListData(
    val gradeTransferHeaders: List<GtdTransferDto> = emptyList(),
    val dispatchHeaders: List<GtdDispatchDto> = emptyList()
)

data class GtdTransferDto(
    val batchNo: String,
    val orgnCode: String?,
    val classifierName: String?,
    val recipeCode: String?,
    val classificationDate: String?,
    val reasoningCode: String?,
    val createdBy: String?,
    val createdDate: String?,
    val status: String?,
    val attribute4: String?,
    val shipmentRefNo: String?
)

data class GtdDispatchDto(
    val shipmentNo: String,
    val senderOrgnCode: String?,
    val receiverOrgnCode: String?,
    val senderDate: String?,
    val sentBy: String?,
    val senderTruckNo: String?,
    val rcNo: String?,
    val driverName: String?,
    val drivingLicenceNo: String?,
    @SerializedName("phone_Number") val phoneNumber: String?,
    val typeOfTruck: String?,
    val transportName: String?,
    val frieghtCharges: Double?,
    val uom: String?,
    val status: String?,
    val attribute1: String?,
    val attribute2: String?,
    val attribute3: String?,
    val attribute4: String?,
    @SerializedName("type_Of_Dispatch") val typeOfDispatch: String?,
    val weighmentType: String?,
    val isWmsShipment: String?,
    val gtRefNo: String?
)
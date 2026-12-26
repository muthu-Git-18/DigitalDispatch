package com.united.digitaldispatch.GTDispatch.models

import com.google.gson.annotations.SerializedName

// ---------- POST GTD/complete-gtd-grade-transfer ----------
data class CompleteGTGradeTransferRequest(
    val batchNo: String,
    val totalBales: Int
)

data class CompleteGTGradeTransferResponse(
    val statusCode: String?,
    val message: String?
)

// ---------- POST GTD/complete-gtd-dispatch ----------
data class CompleteGtdDispatchRequest(
    val shipmentNo: String,
    val totalBales: String          // this API wants a string
)

data class CompleteGtdDispatchResponse(
    val statusCode: String?,
    val message: String?,
    val data: CompleteGtdDispatchData?
)

data class CompleteGtdDispatchData(
    val shipmentNo: String?,
    val result: String?,
    @SerializedName("isSuccess") val isSuccess: Boolean?,
    val mainShipmentNo: String?,
    val output: String?
)
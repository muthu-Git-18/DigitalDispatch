package com.united.digitaldispatch.Dispatch.models

import com.google.gson.annotations.SerializedName

data class DeleteShipmentRequest(
    @SerializedName("shipmentNo")
    val shipmentNo: String
)

data class DeleteShipmentResponse(
    val statusCode: String? = null,
    val message: String? = null
)
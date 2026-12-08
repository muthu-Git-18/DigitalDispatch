package com.united.digitaldispatch.Dispatch.models

data class CheckBaleStockAvailabilityRequest(
    val shipmentNo: String,
    val gpilBaleNumber: String,
    val currOrgnCode: String
)

data class CheckBaleStockAvailabilityResponse(
    val statusCode: String? = null,
    val message: String? = null,
    val data: CheckBaleStockAvailabilityData? = null
)

data class CheckBaleStockAvailabilityData(
    val shipmentNo: String? = null,
    val gpilBaleNumber: String? = null,
    val currOrgnCode: String? = null,
    val result: String? = null,
    val isAvailable: Boolean? = null,
    val output: String? = null
)
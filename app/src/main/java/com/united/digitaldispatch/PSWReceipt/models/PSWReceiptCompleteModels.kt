package com.united.digitaldispatch.PSWReceipt.models

data class PSWReceiptCompleteRequest(
    val shipmentNo: String,
    val senderOrgnCode: String,
    val receiverOrgnCode: String,
    val senderDate: String,
    val sentBy: String,
    val deviceRcvBalesCount: Int
)

data class PSWReceiptCompleteResponse(
    val statusCode: String? = null,
    val message: String? = null,
    val data: PSWReceiptCompleteData? = null
)

data class PSWReceiptCompleteData(
    val shipmentNo: String? = null,
    val result: String? = null,
    val isSuccess: Boolean = false,
    val output: String? = null
)

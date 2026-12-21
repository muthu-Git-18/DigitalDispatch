package com.united.digitaldispatch.GTDispatch.models

data class CompleteGTGradeTransferRequest(
    val batchNo: String,
    val totalBales: Int
)

data class CompleteGTGradeTransferResponse(
    val statusCode: String? = null,
    val message: String? = null
)

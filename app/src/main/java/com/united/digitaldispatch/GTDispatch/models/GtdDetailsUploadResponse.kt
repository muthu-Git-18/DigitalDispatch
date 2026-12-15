package com.united.digitaldispatch.GTDispatch.models

import com.google.gson.annotations.SerializedName

data class GtdDetailsUploadResponse(
    @SerializedName("statusCode")
    val statusCode: String?,

    @SerializedName("isSuccess")
    val isSuccess: Boolean,

    @SerializedName("message")
    val message: String?,

    @SerializedName("gtdDetailsResponse")
    val gtdDetailsResponse: List<GtdDetailsResult>?,

    @SerializedName("requestId")
    val requestId: String?
)

data class GtdDetailsResult(
    @SerializedName("baleNumber")
    val baleNumber: String?,

    @SerializedName("processType")
    val processType: String?,

    @SerializedName("status")
    val status: String?,

    @SerializedName("reason")
    val reason: String?,

    @SerializedName("attempts")
    val attempts: Int?,

    @SerializedName("changeId")
    val changeId: Int?
)

package com.united.digitaldispatch.Dispatch.models

import com.google.gson.annotations.SerializedName

data class DeleteDispatchBaleResponse(
    @SerializedName("statusCode")
    val statusCode: String,

    @SerializedName("message")
    val message: String,

    @SerializedName("data")
    val data: DeleteDispatchBaleData?
)

data class DeleteDispatchBaleData(
    @SerializedName("resultCode")
    val resultCode: Int,

    @SerializedName("resultMessage")
    val resultMessage: String,

    @SerializedName("gpiL_BALE_NUMBER")
    val gpiLBaleNumber: String,

    @SerializedName("shipmenT_NO")
    val shipmentNo: String
)
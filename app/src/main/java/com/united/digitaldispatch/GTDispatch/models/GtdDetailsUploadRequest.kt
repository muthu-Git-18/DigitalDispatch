package com.united.digitaldispatch.GTDispatch.models

import com.google.gson.annotations.SerializedName

data class GtdDetailsUploadRequest(
    @SerializedName("records")
    val records: List<GtdDetailsUploadRecord>
)

data class GtdDetailsUploadRecord(

    // ---------------- DISPATCH DETAIL FIELDS ----------------

    @SerializedName("shipmenT_NO")
    val shipmentNo: String,
    @SerializedName("detaiL_ID")
    val detailId: String,
    @SerializedName("gpiL_BALE_NUMBER")
    val gpilBaleNumber: String,
    @SerializedName("grade")
    val grade: String,
    @SerializedName("markeD_WT")
    val markedWt: Double,
    @SerializedName("dispatcH_WEIGHT")
    val dispatchWeight: Double,
    @SerializedName("froM_SUBINVENTORY_CODE")
    val fromSubinventoryCode: String,
    @SerializedName("tO_SUBINVENTORY_CODE")
    val toSubinventoryCode: String,
    @SerializedName("status")
    val status: String,
    @SerializedName("headeR_STATUS")
    val headerStatus: String,
    @SerializedName("createD_BY")
    val createdBy: String,
    @SerializedName("createD_DATE")
    val createdDate: String,
    @SerializedName("attributE4")
    val attribute4: String,
    @SerializedName("attributE5")
    val attribute5: String? = null,
    @SerializedName("attributE6")
    val attribute6: String,
    @SerializedName("sendeR_ORGN_CODE")
    val senderOrgnCode: String,
    @SerializedName("receiveR_ORGN_CODE")
    val receiverOrgnCode: String,
    @SerializedName("dispatcH_WEIGHMENT_STATUS")
    val dispatchWeighmentStatus: String,
    @SerializedName("devicE_NAME")
    val deviceName: String,
    @SerializedName("duflag")
    val duFlag: String,

    // ---------------- GTD TRANSFER DETAIL FIELDS ----------------

    @SerializedName("batcH_NO")
    val batchNo: String,
    @SerializedName("gtdetaiL_ID")
    val gtDetailId: String,
    @SerializedName("gtgpiL_BALE_NUMBER")
    val gtGpilBaleNumber: String,
    @SerializedName("gtissueD_GRADE")
    val gtIssuedGrade: String?,
    @SerializedName("gtclassificatioN_GRADE")
    val gtClassificationGrade: String?,
    @SerializedName("gtmarkeD_WT")
    val gtMarkedWt: Double,
    @SerializedName("gtweighT_BEFORE_CLASSIFY")
    val gtWeightBeforeClassify: Double,
    @SerializedName("gtweighT_AFTER_CLASSIFICATION")
    val gtWeightAfterClassification: Double,
    @SerializedName("gtfroM_SUBINVENTORY_CODE")
    val gtFromSubinventoryCode: String?,
    @SerializedName("gttO_SUBINVENTORY_CODE")
    val gtToSubinventoryCode: String?,
    @SerializedName("gtcreateD_BY")
    val gtCreatedBy: String?,
    @SerializedName("gtcreateD_DATE")
    val gtCreatedDate: String?,
    @SerializedName("gtstatus")
    val gtStatus: String?,
    @SerializedName("gtheadeR_STATUS")
    val gtHeaderStatus: String?,

    // ---------------- COMMON FIELDS ----------------

    @SerializedName("curR_ORGN_CODE")
    val currentOrgnCode: String,
    @SerializedName("processType")
    val processType: String,
    @SerializedName("devicE_ID")
    val deviceId: String
)

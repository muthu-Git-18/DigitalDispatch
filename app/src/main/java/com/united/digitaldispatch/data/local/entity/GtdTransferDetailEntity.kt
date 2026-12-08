package com.united.digitaldispatch.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "gtd_transfer_detail",
    indices = [
        Index(value = ["batchNo", "baleNumber"], unique = true)
    ]
)
data class GtdTransferDetailEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    val batchNo: String,
    val detailId: String,
    val baleNumber: String,
    val issuedGrade: String?,
    val classificationGrade: String?,
    val markedWt: Double? = null,
    val weightBeforeClassify: Double,
    val weightAfterClassify: Double? = null,
    val fromSubinventoryCode: String?,
    val toSubinventoryCode: String?,
    val currOrgnCode: String? = null,
    val processName: String? = null,
    val flag: String? = null,

    val status: String = "INT",
    val headerStatus: String = "Y",
    val createdBy: String? = null,
    val createdDate: String? = null,

    val syncStatus: String = SYNC_PENDING,
    val serverMessage: String? = null,
    val attemptCount: Int = 0
) {
    companion object {
        const val SYNC_PENDING = "PENDING"
        const val SYNC_SUCCESS = "SUCCESS"
        const val SYNC_FAILED = "FAILED"
        const val STATUS_RECEIVED = "RCV"
    }
}

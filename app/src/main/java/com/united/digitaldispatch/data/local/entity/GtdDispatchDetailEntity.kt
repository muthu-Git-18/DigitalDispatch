package com.united.digitaldispatch.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "gtd_dispatch_detail",
    indices = [
        Index(value = ["shipmentNo", "baleNumber"], unique = true)
    ]
)
data class GtdDispatchDetailEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    val shipmentNo: String,
    val detailId: String?,
    val baleNumber: String,
    val grade: String?,
    val markedWt: Double? = null,
    val dispatchWeight: Double? = null,
    val fromSubinventoryCode: String?,
    val toSubinventoryCode: String?,
    val senderOrgnCode: String?,
    val receiverOrgnCode: String?,
    val price: Double? = null,
    val purchaseDate: String? = null,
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
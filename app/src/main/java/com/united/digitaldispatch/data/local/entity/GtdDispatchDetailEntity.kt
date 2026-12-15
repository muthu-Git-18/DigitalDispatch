package com.united.digitaldispatch.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "gtd_dispatch_detail",
    indices = [
        Index(
            value = ["shipmentNo", "gpilBaleNumber"],
            unique = true
        )
    ]
)
data class GtdDispatchDetailEntity(

    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val shipmentNo: String,
    val detailId: String,
    val gpilBaleNumber: String,
    val markedWeight: String,
    val dispatchWeight: String,
    val fromSubinventoryCode: String,
    val toSubinventoryCode: String,
    val grade: String,
    val createdBy: String,
    val createdDate: String,
    val senderOrgnCode: String,
    val receiverOrgnCode: String,
    val price: String,
    val tbLotNumber: String,
    val purchaseDate: String,
    val dispatchWeighmentStatus: String,
    val isGradeTransfer: Boolean = false,
    val status: String = "Y",
    val headerStatus: String = "Y",
    val processName: String = "DISPATCH",
    // Retained for compatibility with existing local data.
    // This field will not control the new sync process.
    val flag: String = "GTD1",
    val deviceId: String,

    // ---------------- SYNC INFORMATION ----------------

    @ColumnInfo(defaultValue = "'PENDING'")
    val syncStatus: String = SYNC_PENDING,
    @ColumnInfo(defaultValue = "NULL")
    val serverMessage: String? = null,
    @ColumnInfo(defaultValue = "0")
    val attemptCount: Int = 0

) {
    companion object {
        const val SYNC_PENDING = "PENDING"
        const val SYNC_SUCCESS = "SUCCESS"
        const val SYNC_FAILED = "FAILED"
    }
}

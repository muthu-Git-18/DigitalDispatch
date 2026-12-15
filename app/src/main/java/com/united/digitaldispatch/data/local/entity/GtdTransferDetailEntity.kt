package com.united.digitaldispatch.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "gtd_transfer_detail",
    indices = [
        Index(
            value = ["batchNo", "gpilBaleNumber"],
            unique = true
        )
    ]
)
data class GtdTransferDetailEntity(

    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val batchNo: String,
    val detailId: String,
    val gpilBaleNumber: String,
    val issuedGrade: String,
    val classificationGrade: String,
    val markedWt: String,
    val weightBeforeClassify: String,
    val weightAfterClassify: String,
    val fromSubinventoryCode: String,
    val toSubinventoryCode: String,
    val createdBy: String,
    val createdDate: String,
    val status: String = "Y",
    val headerStatus: String = "Y",
    val currOrgnCode: String,
    val processName: String = "GTD",

    // Retained for compatibility with existing local data.
    // This field will not control the new sync process.
    val flag: String = "GTD1",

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

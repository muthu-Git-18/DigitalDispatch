package com.united.digitaldispatch.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "gtd_grade_transfer_header")
data class GtdGradeTransferHeaderEntity(
    @PrimaryKey val batchNo: String,
    val orgnCode: String,
    val classifierName: String,
    val recipeCode: String,
    val classificationDate: String,
    val reasoningCode: String,
    val createdBy: String,
    val createdDate: String,
    val status: String,                 // "Y"
    val attribute4: String = "",
    val shipmentRefNo: String,          // links to gtd_dispatch_header.shipmentNo
    val totalNoBales: Int = 0
)

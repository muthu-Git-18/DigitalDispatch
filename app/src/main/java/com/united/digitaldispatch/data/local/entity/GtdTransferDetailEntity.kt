package com.united.digitaldispatch.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "gtd_transfer_detail",
    indices = [Index(value = ["batchNo", "gpilBaleNumber"], unique = true)]
)
data class GtdTransferDetailEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val batchNo: String,                     // = gtd_dispatch_header.gtRefNo
    val detailId: String,
    val gpilBaleNumber: String,
    val issuedGrade: String,                 // grade the bale had
    val classificationGrade: String,         // new grade chosen
    val markedWt: String,
    val weightBeforeClassify: String,
    val weightAfterClassify: String,
    val fromSubinventoryCode: String,
    val toSubinventoryCode: String,
    val createdBy: String,
    val createdDate: String,
    val status: String = "Y",
    val headerStatus: String = "Y",
    val currOrgnCode: String = "",
    val processName: String = "GTD",
    val flag: String = "GTD1"
)
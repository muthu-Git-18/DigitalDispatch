package com.united.digitaldispatch.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "gtd_dispatch_detail",
    indices = [Index(value = ["shipmentNo", "gpilBaleNumber"], unique = true)]
)
data class GtdDispatchDetailEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val shipmentNo: String,
    val detailId: String,
    val gpilBaleNumber: String,
    val markedWeight: String,
    val dispatchWeight: String,
    val fromSubinventoryCode: String,
    val toSubinventoryCode: String,
    val grade: String,                       // new grade when grade transfer is ticked
    val createdBy: String,
    val createdDate: String,
    val senderOrgnCode: String,
    val receiverOrgnCode: String,
    val price: String = "0",
    val tbLotNumber: String = "",
    val purchaseDate: String = "",
    val dispatchWeighmentStatus: String = "N",   // Y when the bale was weighed
    val isGradeTransfer: Boolean = false,
    val status: String = "Y",
    val headerStatus: String = "Y",
    val processName: String = "DISPATCH",
    val flag: String = "GTD1",                   // GTD1 = waiting for upload, GTD2 = uploaded
    val deviceId: String = ""
)
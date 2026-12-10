package com.united.digitaldispatch.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "gtd_dispatch_header")
data class GtdDispatchHeaderEntity(
    @PrimaryKey val shipmentNo: String,
    val senderOrgnCode: String,
    val receiverOrgnCode: String,
    val senderDate: String,
    val sentBy: String,
    val senderTruckNo: String,
    val rcNo: String,
    val driverName: String,
    val drivingLicenceNo: String,
    val phoneNumber: String = "",
    val typeOfTruck: String,
    val transportName: String,
    val frieghtCharges: Double,
    val uom: String,                    // KG / TRUCK
    val status: String,                 // "INT"
    val attribute1: String = "",
    val attribute2: String = "",
    val attribute3: String = "",
    val attribute4: String = "",
    val typeOfDispatch: String = "GTD", // API: type_Of_Dispatch
    val weighmentType: String,          // TWT / HND
    val isWmsShipment: String = "N",
    val gtRefNo: String,                // links to gtd_grade_transfer_header.batchNo
    val totalNoBales: Int = 0           // local counter, updated while scanning
)

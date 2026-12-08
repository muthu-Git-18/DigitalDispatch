package com.united.digitaldispatch.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "gtd_dispatch_header",
    indices = [Index(value = ["shipmentNo"], unique = true)]
)
data class GtdDispatchHeaderEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    val shipmentNo: String,
    val senderOrgnCode: String?,
    val receiverOrgnCode: String?,
    val senderDate: String?,
    val sentBy: String?,
    val senderTruckNo: String?,
    val rcNo: String?,
    val driverName: String?,
    val drivingLicenceNo: String?,
    val transportName: String?,
    val freightCharges: Double? = null,
    val uom: String? = null,
    val wmsShipment: String? = null,
    val recevWeighType: String? = null,
    val weighmentType: String? = null,
    val totalNoBales: Int? = null,
    val gtRefNo: String? = null,
    val attribute1: String? = null,
    val attribute2: String? = null,
    val attribute3: String? = null,
    val attribute4: String? = null,
    val attribute5: String? = null,

    val status: String = "INT"
)

package com.united.digitaldispatch.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "gtd_sync_state")
data class GtdSyncStateEntity(
    @PrimaryKey val shipmentNo: String,
    val lastChangeId: Long = 0
)
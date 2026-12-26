package com.united.digitaldispatch.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "gtd_completion_state")
data class GtdCompletionStateEntity(
    @PrimaryKey val shipmentNo: String,
    val gradeTransferCompleted: Boolean = false
)
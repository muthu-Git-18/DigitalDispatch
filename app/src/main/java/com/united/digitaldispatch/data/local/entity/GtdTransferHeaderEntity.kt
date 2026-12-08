package com.united.digitaldispatch.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "gtd_transfer_header",
    indices = [Index(value = ["batchNo"], unique = true)]
)
data class GtdTransferHeaderEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    val batchNo: String,
    val orgnCode: String,
    val classifierName: String?,
    val recipeCode: String?,
    val classificationDate: String?,
    val reasoningCode: String?,
    val dispatchRefNo: String?,
    val totalNoBales: Int? = null,
    val gtStatus: String?,

    val createdBy: String? = null,
    val createdDate: String? = null
)
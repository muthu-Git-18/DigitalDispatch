package com.united.digitaldispatch.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.united.digitaldispatch.data.local.entity.GtdTransferDetailEntity
import com.united.digitaldispatch.data.local.entity.GtdTransferHeaderEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface GTDTransferDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHeader(header: GtdTransferHeaderEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDetails(details: List<GtdTransferDetailEntity>)

    @Query("SELECT * FROM gtd_transfer_header")
    fun getHeaders(): Flow<List<GtdTransferHeaderEntity>>

    @Query("SELECT * FROM gtd_transfer_detail WHERE batchNo = :batchNo")
    fun getDetails(batchNo: String): Flow<List<GtdTransferDetailEntity>>
}
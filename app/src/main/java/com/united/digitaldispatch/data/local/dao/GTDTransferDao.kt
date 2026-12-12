package com.united.digitaldispatch.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.united.digitaldispatch.data.local.entity.GtdGradeTransferHeaderEntity
import com.united.digitaldispatch.data.local.entity.GtdTransferDetailEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface GTDTransferDao {

    // ---------- header ----------
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHeader(header: GtdGradeTransferHeaderEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHeaders(headers: List<GtdGradeTransferHeaderEntity>)

    @Query("SELECT * FROM gtd_grade_transfer_header")
    fun getHeaders(): Flow<List<GtdGradeTransferHeaderEntity>>

    @Query("SELECT * FROM gtd_grade_transfer_header WHERE shipmentRefNo = :shipmentNo")
    suspend fun getHeaderByShipment(shipmentNo: String): GtdGradeTransferHeaderEntity?

    @Query("DELETE FROM gtd_grade_transfer_header WHERE orgnCode = :org")
    suspend fun clearHeaders(org: String)

    @Query("UPDATE gtd_grade_transfer_header SET totalNoBales = :count WHERE shipmentRefNo = :shipmentNo")
    suspend fun updateBaleCount(shipmentNo: String, count: Int)

    // ---------- details ----------
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDetail(detail: GtdTransferDetailEntity)

    @Query("SELECT * FROM gtd_transfer_detail WHERE batchNo = :batchNo ORDER BY id DESC")
    fun observeDetails(batchNo: String): Flow<List<GtdTransferDetailEntity>>

    @Query("SELECT * FROM gtd_transfer_detail WHERE batchNo = :batchNo AND gpilBaleNumber = :baleNo LIMIT 1")
    suspend fun findDetail(batchNo: String, baleNo: String): GtdTransferDetailEntity?

    @Query("DELETE FROM gtd_transfer_detail WHERE batchNo = :batchNo AND gpilBaleNumber = :baleNo")
    suspend fun deleteDetail(batchNo: String, baleNo: String)

    @Query("SELECT COUNT(*) FROM gtd_transfer_detail WHERE batchNo = :batchNo")
    suspend fun countDetails(batchNo: String): Int
}
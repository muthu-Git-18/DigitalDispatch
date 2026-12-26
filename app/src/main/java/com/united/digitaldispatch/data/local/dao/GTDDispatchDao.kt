package com.united.digitaldispatch.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.united.digitaldispatch.data.local.entity.GtdCompletionStateEntity
import com.united.digitaldispatch.data.local.entity.GtdDispatchDetailEntity
import com.united.digitaldispatch.data.local.entity.GtdDispatchHeaderEntity
import com.united.digitaldispatch.data.local.entity.GtdSyncStateEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface GTDDispatchDao {

    // ---------- header ----------
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHeader(header: GtdDispatchHeaderEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHeaders(headers: List<GtdDispatchHeaderEntity>)

    @Query("SELECT * FROM gtd_dispatch_header")
    fun getHeaders(): Flow<List<GtdDispatchHeaderEntity>>

    @Query("SELECT * FROM gtd_dispatch_header WHERE senderOrgnCode = :org ORDER BY senderDate DESC")
    fun getHeadersByOrg(org: String): Flow<List<GtdDispatchHeaderEntity>>

    @Query("SELECT * FROM gtd_dispatch_header WHERE shipmentNo = :shipmentNo")
    suspend fun getHeader(shipmentNo: String): GtdDispatchHeaderEntity?

    @Query("DELETE FROM gtd_dispatch_header WHERE senderOrgnCode = :org")
    suspend fun clearHeaders(org: String)

    @Query("UPDATE gtd_dispatch_header SET totalNoBales = :count WHERE shipmentNo = :shipmentNo")
    suspend fun updateBaleCount(shipmentNo: String, count: Int)

    // ---------- details ----------
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDetail(detail: GtdDispatchDetailEntity)

    @Query("SELECT * FROM gtd_dispatch_detail WHERE shipmentNo = :shipmentNo ORDER BY id DESC")
    fun observeDetails(shipmentNo: String): Flow<List<GtdDispatchDetailEntity>>

    @Query("SELECT * FROM gtd_dispatch_detail WHERE shipmentNo = :shipmentNo AND gpilBaleNumber = :baleNo LIMIT 1")
    suspend fun findDetail(shipmentNo: String, baleNo: String): GtdDispatchDetailEntity?

    @Query("SELECT * FROM gtd_dispatch_detail WHERE gpilBaleNumber = :baleNo AND shipmentNo != :shipmentNo LIMIT 1")
    suspend fun findInOtherShipment(baleNo: String, shipmentNo: String): GtdDispatchDetailEntity?

    @Query("DELETE FROM gtd_dispatch_detail WHERE shipmentNo = :shipmentNo AND gpilBaleNumber = :baleNo")
    suspend fun deleteDetail(shipmentNo: String, baleNo: String)

    @Query("SELECT COUNT(*) FROM gtd_dispatch_detail WHERE shipmentNo = :shipmentNo")
    suspend fun countDetails(shipmentNo: String): Int

    // ---------------- GTD UPLOAD / SYNC ----------------

    @Query("""
    SELECT * FROM gtd_dispatch_detail
    WHERE syncStatus = 'PENDING'
       OR (syncStatus = 'FAILED' AND attemptCount < :maxAttempts)
    ORDER BY id ASC
    LIMIT :limit
""")
    suspend fun getUnsyncedDetails(
        maxAttempts: Int,
        limit: Int
    ): List<GtdDispatchDetailEntity>

    @Query("""
    UPDATE gtd_dispatch_detail
    SET syncStatus = 'SUCCESS',
        serverMessage = :message
    WHERE id = :id
""")
    suspend fun markDetailSynced(
        id: Long,
        message: String
    )

    @Query("""
    UPDATE gtd_dispatch_detail
    SET syncStatus = 'FAILED',
        serverMessage = :message,
        attemptCount = attemptCount + 1
    WHERE id = :id
      AND syncStatus != 'SUCCESS'
""")
    suspend fun markDetailFailed(
        id: Long,
        message: String
    )

    @Query("""
    SELECT COUNT(*) FROM gtd_dispatch_detail
    WHERE syncStatus = 'PENDING'
       OR (syncStatus = 'FAILED' AND attemptCount < :maxAttempts)
""")
    suspend fun countUnsyncedDetails(maxAttempts: Int): Int

    @Query("SELECT lastChangeId FROM gtd_sync_state WHERE shipmentNo = :shipmentNo")
    suspend fun getLastChangeId(shipmentNo: String): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveSyncState(state: GtdSyncStateEntity)


    @Query("DELETE FROM gtd_dispatch_header WHERE shipmentNo = :shipmentNo")
    suspend fun deleteHeader(shipmentNo: String)

    @Query("DELETE FROM gtd_dispatch_detail WHERE shipmentNo = :shipmentNo")
    suspend fun deleteDetailsOfShipment(shipmentNo: String)

    @Query("DELETE FROM gtd_sync_state WHERE shipmentNo = :shipmentNo")
    suspend fun deleteSyncState(shipmentNo: String)


    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveCompletionState(state: GtdCompletionStateEntity)

    @Query("SELECT gradeTransferCompleted FROM gtd_completion_state WHERE shipmentNo = :shipmentNo")
    fun observeGradeTransferCompleted(shipmentNo: String): Flow<Boolean?>

    @Query("DELETE FROM gtd_completion_state WHERE shipmentNo = :shipmentNo")
    suspend fun deleteCompletionState(shipmentNo: String)

    @Query("SELECT * FROM gtd_dispatch_header WHERE gtRefNo = :batchNo LIMIT 1")
    suspend fun getHeaderByBatch(batchNo: String): GtdDispatchHeaderEntity?
}
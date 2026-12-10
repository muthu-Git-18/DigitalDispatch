package com.united.digitaldispatch.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.united.digitaldispatch.data.local.entity.GtdDispatchHeaderEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface GTDDispatchDao {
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

    // Add back when GtdDispatchDetailEntity exists (next step):
    // @Insert(onConflict = OnConflictStrategy.REPLACE)
    // suspend fun insertDetails(details: List<GtdDispatchDetailEntity>)
    // @Query("SELECT * FROM gtd_dispatch_detail WHERE shipmentNo = :shipmentNo")
    // fun getDetails(shipmentNo: String): Flow<List<GtdDispatchDetailEntity>>
}
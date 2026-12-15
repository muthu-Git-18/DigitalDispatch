package com.united.digitaldispatch.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.united.digitaldispatch.data.local.entity.ItemMasterEntity

@Dao
interface ItemMasterDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertAll(items: List<ItemMasterEntity>)

    @Query("SELECT COUNT(*) FROM item_master_table")
    fun count(): Int

    @Query("SELECT * FROM item_master_table")
    fun getAll(): List<ItemMasterEntity>

    @Query("DELETE FROM item_master_table")
    fun deleteAll()

    @Query("""
    SELECT * FROM item_master_table
    WHERE TRIM(itemCode) = TRIM(:itemCode)
    LIMIT 1
""")
    suspend fun getByItemCode(itemCode: String): ItemMasterEntity?

    @Query("""
    SELECT * FROM item_master_table
    WHERE TRIM(crop) = TRIM(:crop)
      AND TRIM(variety) = TRIM(:variety)
      AND TRIM(itemType) = 'GRADE'
      AND TRIM(status) = 'Y'
      AND TRIM(itemCode) != TRIM(:currentGrade)
    ORDER BY itemCode ASC
""")
    suspend fun getAvailableGrades(
        crop: String,
        variety: String,
        currentGrade: String
    ): List<ItemMasterEntity>
}
package com.united.digitaldispatch.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import com.united.digitaldispatch.data.local.dao.PswReceiptHeaderDao
import com.united.digitaldispatch.data.local.entity.PswReceiptHeaderEntity
import androidx.room.RoomDatabase
import com.united.digitaldispatch.Dispatch.models.BaleDetail
import com.united.digitaldispatch.PSWDispatch.PSWDispatchDetails
import com.united.digitaldispatch.data.local.dao.DispatchDetailDao
import com.united.digitaldispatch.data.local.dao.DispatchHeaderDao
import com.united.digitaldispatch.data.local.dao.DispatchSyncStateDao
import com.united.digitaldispatch.data.local.dao.GTDDispatchDao
import com.united.digitaldispatch.data.local.dao.GTDTransferDao
import com.united.digitaldispatch.data.local.dao.ItemMasterDao
import com.united.digitaldispatch.data.local.dao.OrganizationDao
import com.united.digitaldispatch.data.local.dao.PswDispatchDetailDao
import com.united.digitaldispatch.data.local.dao.StockDao
import com.united.digitaldispatch.data.local.dao.TransporterDao
import com.united.digitaldispatch.data.local.dao.UserDao
import com.united.digitaldispatch.data.local.entity.DispatchHeaderEntity
import com.united.digitaldispatch.data.local.entity.ItemMasterEntity
import com.united.digitaldispatch.data.local.entity.OrganizationEntity
import com.united.digitaldispatch.data.local.entity.StockEntity
import com.united.digitaldispatch.data.local.entity.TransporterEntity
import com.united.digitaldispatch.data.local.entity.TruckMasterEntity
import com.united.digitaldispatch.data.local.entity.UserMasterEntity
import com.united.digitaldispatch.data.local.dao.PswDispatchHeaderDao
import com.united.digitaldispatch.data.local.dao.ReceiptDetailDao
import com.united.digitaldispatch.data.local.dao.ReceiptHeaderDao
import com.united.digitaldispatch.data.local.entity.DispatchSyncState
import com.united.digitaldispatch.data.local.entity.PSWDispatchDetailEntity
import com.united.digitaldispatch.data.local.entity.PswDispatchHeaderEntity
import com.united.digitaldispatch.data.local.entity.ReceiptDetailEntity
import com.united.digitaldispatch.data.local.entity.ReceiptHeaderEntity
import com.united.digitaldispatch.data.local.dao.PswReceiptDetailDao
import com.united.digitaldispatch.data.local.entity.GtdCompletionStateEntity
import com.united.digitaldispatch.data.local.entity.GtdDispatchDetailEntity
import com.united.digitaldispatch.data.local.entity.GtdDispatchHeaderEntity
import com.united.digitaldispatch.data.local.entity.GtdGradeTransferHeaderEntity
import com.united.digitaldispatch.data.local.entity.GtdSyncStateEntity
import com.united.digitaldispatch.data.local.entity.GtdTransferDetailEntity
import com.united.digitaldispatch.data.local.entity.PswReceiptDetailEntity

@Database(
    entities = [OrganizationEntity::class,
                UserMasterEntity::class,
                TransporterEntity::class,
                ItemMasterEntity::class,
                StockEntity::class,
                TruckMasterEntity::class,
                DispatchHeaderEntity::class,
                PswDispatchHeaderEntity::class,
                BaleDetail::class,
                DispatchSyncState::class,
                PSWDispatchDetailEntity::class,
                ReceiptHeaderEntity::class,
                ReceiptDetailEntity::class,
                PswReceiptHeaderEntity::class,
                PswReceiptDetailEntity::class,
                GtdDispatchHeaderEntity::class,
                GtdGradeTransferHeaderEntity::class,
                GtdDispatchDetailEntity::class,
                GtdTransferDetailEntity::class,
                GtdSyncStateEntity::class ,
                GtdCompletionStateEntity::class
               ],
    version = 4,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun organizationDao(): OrganizationDao
    abstract fun userDao(): UserDao
    abstract fun transporterDao(): TransporterDao
    abstract fun itemMasterDao(): ItemMasterDao
    abstract fun stockDao(): StockDao
    abstract fun dispatchHeaderDao(): DispatchHeaderDao
    abstract fun pswDispatchHeaderDao(): PswDispatchHeaderDao
    abstract fun dispatchDetailDao(): DispatchDetailDao
    abstract fun dispatchSyncStateDao(): DispatchSyncStateDao
    abstract fun pswDispatchDetailDao(): PswDispatchDetailDao
    abstract fun receiptHeaderDao(): ReceiptHeaderDao
    abstract fun receiptDetailDao(): ReceiptDetailDao
    abstract fun pswReceiptHeaderDao(): PswReceiptHeaderDao
    abstract fun pswReceiptDetailDao(): PswReceiptDetailDao
    abstract fun gtdDispatchDao(): GTDDispatchDao
    abstract fun gtdTransferDao(): GTDTransferDao



    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null
        fun getInstance(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "digital_dispatch.db"
                ).build().also { INSTANCE = it }
            }
    }
}

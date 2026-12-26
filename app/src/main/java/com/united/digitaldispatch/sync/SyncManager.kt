package com.united.digitaldispatch.sync

import android.app.Application
import android.content.Context
import android.provider.Settings
import com.united.digitaldispatch.Apiservice.network.ApiClient
import com.united.digitaldispatch.Apiservice.repository.MasterDataRepository
import com.united.digitaldispatch.Apiservice.repository.ReceiptRepository
import com.united.digitaldispatch.data.local.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import com.united.digitaldispatch.Apiservice.repository.PswReceiptRepository
import com.united.digitaldispatch.GTDispatch.repository.GtdRepository
import com.united.digitaldispatch.GTDispatch.repository.GtdResult

/**
 * Offline-first sync entry point (upload + return sync).
 *
 *  UPLOAD  (device -> server)
 *   - requestSync(ctx)   : after saving locally. Uploads right away when the network
 *                          is good, otherwise it waits (network turns good / 15 min timer)
 *   - syncNow(ctx)       : manual "send now"
 *
 *  DOWNLOAD (server -> device, "return sync")
 *   - pullChanges(ctx, shipmentNo, hintChangeId)
 *   - setActiveShipment(shipmentNo) : the shipment open on screen; it is downloaded
 *                          again whenever the network turns good
 */
object SyncManager {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var started = false
    private var lastWasStrong = false

    @Volatile
    private var activeShipmentNo: String? = null

    enum class SyncModule { DISPATCH, PSW, RECEIPT, PSW_RECEIPT, GTD }

    @Volatile private var activeModule = SyncModule.DISPATCH

    fun start(app: Application) {

        if (started) return
        started = true

        NetworkMonitor.start(app)

        // network turns from weak/none to strong -> send what is waiting, fetch what we missed
        NetworkMonitor.isHighQuality.observeForever { strong ->

            android.util.Log.d("DispatchPull", "Network quality changed: strong=$strong (was=$lastWasStrong)")

            if (strong && !lastWasStrong) {

                SyncScheduler.triggerImmediateSync(app)

                activeShipmentNo?.let {
                    when (activeModule) {
                        SyncModule.DISPATCH -> pullChanges(app, it, source = "network-restored")
                        SyncModule.PSW -> pullPswChanges(app, it, source = "network-restored")
                        SyncModule.RECEIPT -> pullReceiptChanges(app, it, source = "network-restored")
                        SyncModule.PSW_RECEIPT -> pullPswReceiptChanges(app, it, source = "network-restored")
                        SyncModule.GTD -> pullGtdChanges(app, it, source = "network-restored")
                    }
                }
            }

            lastWasStrong = strong
        }

        SyncScheduler.schedulePeriodicSync(app)
    }

    // ---------------- upload ----------------

    fun requestSync(context: Context) {
        if (NetworkMonitor.isHighQuality.value == true) {
            SyncScheduler.triggerImmediateSync(context)
        }
    }

    fun clearActiveShipment(
        shipmentNo: String,
        module: SyncModule
    ) {
        if (
            activeShipmentNo == shipmentNo &&
            activeModule == module
        ) {
            activeShipmentNo = null
        }
    }

    fun syncNow(context: Context) {
        SyncScheduler.triggerImmediateSync(context)
    }

    // ---------------- download ----------------

    fun setActiveShipment(shipmentNo: String?, module: SyncModule = SyncModule.DISPATCH) {
        activeShipmentNo = shipmentNo
        activeModule = module
    }
    /**
     * Downloads the changes of one shipment (only when the network is good).
     * [hintChangeId] = id announced by SignalR; skipped when we already have it.
     * Tells the open screen to reload when something changed.
     */
    fun pullChanges(
        context: Context,
        shipmentNo: String,
        hintChangeId: Long? = null,
        source: String = "unknown"
    ) {

        android.util.Log.d(
            "DispatchPull",
            "[$source] pull requested: shipment=$shipmentNo hint=$hintChangeId"
        )

        if (NetworkMonitor.isHighQuality.value != true) {
            android.util.Log.w(
                "DispatchPull",
                "[$source] SKIPPED: network not good (shipment=$shipmentNo)"
            )
            return
        }

        val appContext = context.applicationContext

        scope.launch {

            val repository = MasterDataRepository(
                ApiClient.instance,
                AppDatabase.getInstance(appContext)
            )

            val result = repository.pullDispatchChanges(shipmentNo, hintChangeId)

            val applied = result.getOrDefault(0)

            android.util.Log.d(
                "DispatchPull",
                "[$source] pull finished: shipment=$shipmentNo applied=$applied success=${result.isSuccess}"
            )

            if (applied > 0) {
                SyncEvents.detailsChanged.tryEmit(shipmentNo)
                android.util.Log.d("DispatchPull", "[$source] screen reload event sent for $shipmentNo")
            }
        }
    }


    /** Same as pullChanges, for a PSW shipment (the list is a live Room Flow, so no reload event is needed). */
    fun pullPswChanges(
        context: Context,
        shipmentNo: String,
        hintChangeId: Long? = null,
        source: String = "unknown"
    ) {

        android.util.Log.d(
            "DispatchPull",
            "[$source] PSW pull requested: shipment=$shipmentNo hint=$hintChangeId"
        )

        if (NetworkMonitor.isHighQuality.value != true) {
            android.util.Log.w("DispatchPull", "[$source] PSW pull SKIPPED: network not good")
            return
        }

        val appContext = context.applicationContext

        scope.launch {

            val repository = MasterDataRepository(
                ApiClient.instance,
                AppDatabase.getInstance(appContext)
            )

            val result = repository.pullPswDispatchChanges(shipmentNo, hintChangeId)

            android.util.Log.d(
                "DispatchPull",
                "[$source] PSW pull finished: shipment=$shipmentNo applied=${result.getOrDefault(0)} success=${result.isSuccess}"
            )
        }
    }


    fun pullReceiptChanges(
        context: Context,
        shipmentNo: String,
        hintChangeId: Long? = null,
        source: String = "unknown"
    ) {
        android.util.Log.d("ReceiptPull", "[$source] Receipt pull requested: shipment=$shipmentNo hint=$hintChangeId")

        if (NetworkMonitor.isHighQuality.value != true) {
            android.util.Log.w("ReceiptPull", "[$source] Receipt pull SKIPPED: network not good")
            return
        }

        val appContext = context.applicationContext
        scope.launch {
            val repo = ReceiptRepository(ApiClient.instance, AppDatabase.getInstance(appContext))
            val result = repo.pullReceiptChanges(shipmentNo, hintChangeId)
            android.util.Log.d(
                "ReceiptPull",
                "[$source] Receipt pull finished: shipment=$shipmentNo applied=${result.getOrDefault(0)} success=${result.isSuccess}"
            )
        }
    }

    fun onShipmentCompleted(context: Context, shipmentNo: String) {
        CoroutineScope(Dispatchers.IO).launch {
            val repo = MasterDataRepository(
                ApiClient.instance,
                AppDatabase.getInstance(context.applicationContext)
            )
            repo.removeShipmentLocally(shipmentNo)
            SyncEvents.shipmentCompleted.tryEmit(shipmentNo)
        }
    }

    fun onPswShipmentCompleted(
        context: Context,
        shipmentNo: String
    ) {
        scope.launch {

            try {
                val repo = MasterDataRepository(
                    ApiClient.instance,
                    AppDatabase.getInstance(context.applicationContext)
                )

                // Remove PSW details, sync state and header
                repo.removePswShipmentLocally(shipmentNo)

                // Notify the open PSW screen
                SyncEvents.pswShipmentCompleted.tryEmit(shipmentNo)

                android.util.Log.d(
                    "PswDispatchSignalR",
                    "PSW shipment completed and removed locally: $shipmentNo"
                )

            } catch (e: Exception) {
                android.util.Log.e(
                    "PswDispatchSignalR",
                    "PSW completion cleanup failed: $shipmentNo",
                    e
                )
            }
        }
    }


    fun onReceiptShipmentCompleted(context: Context, shipmentNo: String) {
        scope.launch {
            try {
                val repo = ReceiptRepository(ApiClient.instance, AppDatabase.getInstance(context.applicationContext))
                repo.removeReceiptShipmentLocally(shipmentNo)
                SyncEvents.receiptShipmentCompleted.tryEmit(shipmentNo)
            } catch (e: Exception) {
                android.util.Log.e("ReceiptSignalR", "Receipt completion cleanup failed: $shipmentNo", e)
            }
        }
    }

    fun onPswReceiptShipmentCompleted(
        context: Context,
        shipmentNo: String
    ) {
        scope.launch {
            try {
                val db = AppDatabase.getInstance(context.applicationContext)

                val repo = PswReceiptRepository(
                    api = ApiClient.instance,
                    dao = db.pswReceiptHeaderDao(),
                    detailDao = db.pswReceiptDetailDao(),
                    db = db
                )

                // Remove completed PSW Receipt data locally.
                repo.removePswReceiptShipmentLocally(shipmentNo)

                clearActiveShipment(
                    shipmentNo,
                    SyncModule.PSW_RECEIPT
                )

                // Notify the open PSW Receipt screen.
                SyncEvents.pswReceiptShipmentCompleted.tryEmit(shipmentNo)

                android.util.Log.d(
                    "PswReceiptSignalR",
                    "PSW Receipt completed and removed locally: $shipmentNo"
                )

            } catch (e: Exception) {
                android.util.Log.e(
                    "PswReceiptSignalR",
                    "PSW Receipt completion cleanup failed: $shipmentNo",
                    e
                )
            }
        }
    }

    fun pullPswReceiptChanges(
        context: Context,
        shipmentNo: String,
        hintChangeId: Long? = null,
        source: String = "unknown"
    ) {
        android.util.Log.d(
            "PswReceiptPull",
            "[$source] PSW Receipt pull requested: shipment=$shipmentNo hint=$hintChangeId"
        )

        if (NetworkMonitor.isHighQuality.value != true) {
            android.util.Log.w(
                "PswReceiptPull",
                "[$source] PSW Receipt pull skipped: network not good"
            )
            return
        }

        val appContext = context.applicationContext

        scope.launch {
            val db = AppDatabase.getInstance(appContext)

            val repo = PswReceiptRepository(
                api = ApiClient.instance,
                dao = db.pswReceiptHeaderDao(),
                detailDao = db.pswReceiptDetailDao(),
                db = db
            )

            val result = repo.pullPswReceiptChanges(
                shipmentNo,
                hintChangeId
            )

            android.util.Log.d(
                "PswReceiptPull",
                "[$source] PSW Receipt pull finished: shipment=$shipmentNo " +
                        "applied=${result.getOrDefault(0)} success=${result.isSuccess}"
            )
        }
    }
    /** Same as pullChanges, for a GT shipment (the list is a live Room Flow, so no reload event is needed). */
    fun pullGtdChanges(
        context: Context,
        shipmentNo: String,
        hintChangeId: Long? = null,
        source: String = "unknown"
    ) {
        android.util.Log.d(
            "GtdPull",
            "[$source] GTD pull requested: shipment=$shipmentNo hint=$hintChangeId"
        )

        if (NetworkMonitor.isHighQuality.value != true) {
            android.util.Log.w("GtdPull", "[$source] GTD pull SKIPPED: network not good")
            return
        }

        val appContext = context.applicationContext

        scope.launch {
            val db = AppDatabase.getInstance(appContext)

            val repo = GtdRepository(
                api = ApiClient.instance,
                db = db,
                dispatchDao = db.gtdDispatchDao(),
                transferDao = db.gtdTransferDao(),
                stockDao = db.stockDao(),
                itemMasterDao = db.itemMasterDao()
            )

            val androidId = Settings.Secure.getString(
                appContext.contentResolver,
                Settings.Secure.ANDROID_ID
            ).orEmpty()

            val result = repo.pullGtdChanges(shipmentNo, androidId, hintChangeId)

            val applied = (result as? GtdResult.Success)?.data ?: 0

            android.util.Log.d(
                "GtdPull",
                "[$source] GTD pull finished: shipment=$shipmentNo applied=$applied result=$result"
            )
        }
    }

    fun onGtdShipmentCompleted(context: Context, shipmentNo: String) {
        scope.launch {
            try {
                val db = AppDatabase.getInstance(context.applicationContext)

                val repo = GtdRepository(
                    api = ApiClient.instance,
                    db = db,
                    dispatchDao = db.gtdDispatchDao(),
                    transferDao = db.gtdTransferDao(),
                    stockDao = db.stockDao(),
                    itemMasterDao = db.itemMasterDao()
                )

                // remove details, sync state and headers of this shipment
                repo.removeGtdShipmentLocally(shipmentNo)

                clearActiveShipment(shipmentNo, SyncModule.GTD)

                // tell the open GT screen
                SyncEvents.gtdShipmentCompleted.tryEmit(shipmentNo)

                android.util.Log.d("GtdSignalR", "GTD shipment completed and removed locally: $shipmentNo")

            } catch (e: Exception) {
                android.util.Log.e("GtdSignalR", "GTD completion cleanup failed: $shipmentNo", e)
            }
        }
    }

    /** Grade transfer completed (on any device): remember it locally and tell the open screens. */
    fun onGtdGradeTransferCompleted(context: Context, shipmentNo: String?, batchNo: String?) {
        scope.launch {
            try {
                val db = AppDatabase.getInstance(context.applicationContext)

                val repo = GtdRepository(
                    api = ApiClient.instance,
                    db = db,
                    dispatchDao = db.gtdDispatchDao(),
                    transferDao = db.gtdTransferDao(),
                    stockDao = db.stockDao(),
                    itemMasterDao = db.itemMasterDao()
                )

                val resolved = repo.markGradeTransferCompletedLocally(
                    shipmentNo.orEmpty(),
                    batchNo.orEmpty()
                )

                if (resolved != null) {
                    SyncEvents.gtdGradeTransferCompleted.tryEmit(resolved)
                    android.util.Log.d("GtdSignalR", "GT grade transfer completed: $resolved")
                }

            } catch (e: Exception) {
                android.util.Log.e("GtdSignalR", "GT grade transfer completion handling failed", e)
            }
        }
    }

}
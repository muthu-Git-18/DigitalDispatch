
package com.united.digitaldispatch.sync

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.IBinder
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.microsoft.signalr.HubConnection
import com.microsoft.signalr.HubConnectionBuilder
import com.microsoft.signalr.HubConnectionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class PswReceiptSignalRService : Service() {

    companion object {
        private const val TAG = "PswReceiptSignalR"
        private const val EXTRA_SHIPMENT_NO = "extra_psw_receipt_shipment_no"
        private const val ACTION_STOP = "action_psw_receipt_stop"
        private const val NOTIFICATION_ID = 2004
        private const val CHANNEL_ID = "psw_receipt_signalr_channel"

        fun start(context: Context, shipmentNo: String) {
            if (
                (!PswReceiptHubConfig.enabled &&
                        !PSWReceiptCompleteHubConfig.enabled) ||
                        shipmentNo.isBlank()
            ) return

            // Register the currently open PSW Receipt shipment
            SyncManager.setActiveShipment(
                shipmentNo,
                SyncManager.SyncModule.PSW_RECEIPT
            )

            val intent = Intent(context, PswReceiptSignalRService::class.java)
                .putExtra(EXTRA_SHIPMENT_NO, shipmentNo)

            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                Log.e(TAG, "Could not start PSW Receipt live sync", e)
            }
        }

        fun stop(context: Context, shipmentNo: String) {
            val intent = Intent(context, PswReceiptSignalRService::class.java)
                .setAction(ACTION_STOP)
                .putExtra(EXTRA_SHIPMENT_NO, shipmentNo)

            try {
                context.startService(intent)
            } catch (e: Exception) {
                Log.e(TAG, "Could not stop PSW Receipt live sync", e)
            }
        }
    }

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private var hubConnection: HubConnection? = null
    private var notificationManager: NotificationManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    private var currentShipmentNo: String? = null
    private var joinedShipmentNo: String? = null
    private var reconnectJob: Job? = null

    @Volatile private var isConnecting = false
    @Volatile private var isStopping = false
    @Volatile private var reconnectAttempt = 0

    // PSW Receipt completion hub
    private var completeHub: HubConnection? = null
    private var joinedCompleteShipmentNo: String? = null

    @Volatile private var isConnectingComplete = false

    override fun onCreate() {
        super.onCreate()

        notificationManager = getSystemService(NotificationManager::class.java)

        createNotificationChannel()
        startForegroundCompat("Connecting to PSW Receipt updates...")
        registerNetworkCallback()
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {

        val shipmentNo = intent?.getStringExtra(EXTRA_SHIPMENT_NO)

        if (intent?.action == ACTION_STOP) {
            if (shipmentNo == currentShipmentNo) {
                stopSelf()
            }
            return START_NOT_STICKY
        }

        if (shipmentNo.isNullOrBlank()) {
            Log.e(TAG, "Invalid PSW Receipt shipment number")
            stopSelf()
            return START_NOT_STICKY
        }

        if (shipmentNo != currentShipmentNo) {

            val oldShipment = joinedShipmentNo
            val oldCompleteShipment = joinedCompleteShipmentNo

            currentShipmentNo = shipmentNo

            joinedShipmentNo = null
            joinedCompleteShipmentNo = null

            oldShipment?.let { leaveGroup(it) }
            oldCompleteShipment?.let { leaveCompleteGroup(it) }

            if (hubConnection?.connectionState == HubConnectionState.CONNECTED) {
                joinGroup(shipmentNo)
            } else {
                connect()
            }

            // Start or join the PSW Receipt completion hub
            if (completeHub?.connectionState == HubConnectionState.CONNECTED) {
                joinCompleteGroup(shipmentNo)
            } else {
                startCompleteHub()
            }
        } else {
            if (hubConnection == null) {
                connect()
            }

            if (completeHub == null) {
                startCompleteHub()
            }
        }

        return START_NOT_STICKY
    }

    // ------------------------------------------------
    // CONNECT
    // ------------------------------------------------

    private fun connect() {
        if (isStopping || isConnecting || hubConnection != null) return
        if (!PswReceiptHubConfig.enabled) return

        isConnecting = true

        val hub = HubConnectionBuilder
            .create(PswReceiptHubConfig.HUB_URL)
            .build()

        hub.keepAliveInterval = 10_000L
        hub.serverTimeout = 30_000L

        // Backend sends: changeId (Long), shipmentNo (String)
        hub.on(
            PswReceiptHubConfig.EVENT_CHANGED,
            { changeId: Long, shipmentNo: String ->

                Log.d(
                    TAG,
                    "PSW Receipt update received: changeId=$changeId, shipment=$shipmentNo"
                )

                if (shipmentNo == currentShipmentNo) {
                    SyncManager.pullPswReceiptChanges(
                        applicationContext,
                        shipmentNo,
                        changeId
                    )
                }
            },
            Long::class.javaObjectType,
            String::class.java
        )

        hub.onClosed { error ->
            if (hubConnection !== hub) return@onClosed

            Log.w(TAG, "PSW Receipt hub closed", error)

            hubConnection = null
            joinedShipmentNo = null
            isConnecting = false

            if (!isStopping) {
                updateNotification("Offline - reconnecting")
                scheduleReconnect()
            }
        }

        hubConnection = hub

        scope.launch {
            try {
                hub.start().blockingAwait()

                if (hubConnection !== hub || isStopping) {
                    hub.stop()
                    return@launch
                }

                reconnectAttempt = 0
                isConnecting = false

                updateNotification("Listening for PSW Receipt updates")

                currentShipmentNo?.let { shipment ->
                    joinGroup(shipment)
                }

            } catch (e: Exception) {
                Log.e(TAG, "PSW Receipt hub connection failed", e)

                if (hubConnection === hub) {
                    hubConnection = null
                }

                isConnecting = false

                if (!isStopping) {
                    scheduleReconnect()
                }
            }
        }
    }

    // ------------------------------------------------
    // JOIN / LEAVE GROUP
    // ------------------------------------------------

    private fun joinGroup(shipmentNo: String) {
        try {
            hubConnection
                ?.invoke(PswReceiptHubConfig.METHOD_JOIN, shipmentNo)
                ?.subscribe(
                    {
                        joinedShipmentNo = shipmentNo
                        Log.d(TAG, "Joined PSW Receipt group: $shipmentNo")

                        // Pull after joining to catch any changes around connection time.
                        SyncManager.pullPswReceiptChanges(
                            applicationContext,
                            shipmentNo
                        )
                    },
                    { error ->
                        Log.e(TAG, "PSW Receipt group join failed: $shipmentNo", error)
                    }
                )
        } catch (e: Exception) {
            Log.e(TAG, "PSW Receipt group join error", e)
        }
    }

    private fun leaveGroup(shipmentNo: String) {
        try {
            hubConnection?.send(
                PswReceiptHubConfig.METHOD_LEAVE,
                shipmentNo
            )
            Log.d(TAG, "Left PSW Receipt group: $shipmentNo")
        } catch (e: Exception) {
            Log.e(TAG, "PSW Receipt group leave failed", e)
        }
    }

    // ------------------------------------------------
    // RECONNECT
    // ------------------------------------------------

    private fun scheduleReconnect() {

        if (isStopping || currentShipmentNo == null) return
        if (reconnectJob?.isActive == true) return

        reconnectJob = scope.launch {

            val wait = minOf(
                60_000L,
                2_000L shl minOf(reconnectAttempt, 5)
            )

            reconnectAttempt++
            delay(wait)

            if (isStopping || currentShipmentNo == null) return@launch

            // Reconnect changes hub
            if (hubConnection == null) {
                connect()
            }

            // Reconnect completion hub independently
            if (completeHub == null) {
                startCompleteHub()
            }
        }
    }

    // ------------------------------------------------
    // NETWORK CALLBACK
    // ------------------------------------------------

    private fun registerNetworkCallback() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE)
                as ConnectivityManager

        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()

        val callback = object : ConnectivityManager.NetworkCallback() {

            override fun onAvailable(network: Network) {

                if (isStopping) return

                if (hubConnection == null || completeHub == null) {

                    reconnectAttempt = 0

                    // Reconnect changes hub independently
                    if (hubConnection == null) {
                        connect()
                    }

                    // Reconnect completion hub independently
                    if (completeHub == null) {
                        startCompleteHub()
                    }
                }
            }

            override fun onLost(network: Network) {
                updateNotification("No internet")
            }
        }

        networkCallback = callback
        cm.registerNetworkCallback(request, callback)
    }


    private fun startCompleteHub() {

        if (isStopping || isConnectingComplete || completeHub != null) return
        if (!PSWReceiptCompleteHubConfig.enabled) return

        isConnectingComplete = true

        val hub = HubConnectionBuilder
            .create(PSWReceiptCompleteHubConfig.HUB_URL)
            .build()

        hub.keepAliveInterval = 10_000L
        hub.serverTimeout = 30_000L

        // Listen for PSW Receipt completion
        hub.on(
            PSWReceiptCompleteHubConfig.EVENT_COMPLETED,
            { raw: JsonElement ->

                Log.d(TAG, "PSW Receipt Completed RAW: $raw")

                val completedShipment = try {
                    raw.asJsonObject.entrySet()
                        .firstOrNull {
                            it.key.equals("shipmentNo", ignoreCase = true)
                        }
                        ?.value
                        ?.asString
                        ?.trim()

                } catch (e: Exception) {
                    Log.e(TAG, "Unable to parse completion payload", e)
                    null
                }

                Log.d(
                    TAG,
                    "PSW Receipt completion received: " +
                            "shipment=$completedShipment, current=$currentShipmentNo"
                )

                if (
                    !completedShipment.isNullOrBlank() &&
                    completedShipment == currentShipmentNo?.trim()
                ) {
                    SyncManager.onPswReceiptShipmentCompleted(
                        applicationContext,
                        completedShipment
                    )
                }
            },
            JsonElement::class.java
        )

        hub.onClosed { error ->

            if (completeHub !== hub) return@onClosed

            Log.w(TAG, "PSW Receipt completion hub disconnected", error)

            completeHub = null
            joinedCompleteShipmentNo = null
            isConnectingComplete = false

            if (!isStopping) {
                scheduleReconnect()
            }
        }

        completeHub = hub

        scope.launch {
            try {

                hub.start().blockingAwait()

                if (completeHub !== hub || isStopping) {
                    try { hub.stop() } catch (_: Exception) {}
                    return@launch
                }

                isConnectingComplete = false

                currentShipmentNo?.let {
                    joinCompleteGroup(it)
                }

                Log.d(TAG, "PSW Receipt completion hub connected")

            } catch (e: Exception) {

                Log.e(TAG, "PSW Receipt completion hub connection failed", e)

                if (completeHub === hub) {
                    completeHub = null
                }

                isConnectingComplete = false

                if (!isStopping) {
                    scheduleReconnect()
                }
            }
        }
    }

    private fun joinCompleteGroup(shipmentNo: String) {

        try {
            completeHub
                ?.invoke(
                    PSWReceiptCompleteHubConfig.METHOD_JOIN,
                    shipmentNo
                )
                ?.subscribe(
                    {
                        joinedCompleteShipmentNo = shipmentNo

                        Log.d(
                            TAG,
                            "Joined PSW Receipt completion group: $shipmentNo"
                        )
                    },
                    { error ->
                        Log.e(
                            TAG,
                            "PSW Receipt completion group join failed",
                            error
                        )
                    }
                )

        } catch (e: Exception) {
            Log.e(TAG, "Completion group join error", e)
        }
    }

    private fun leaveCompleteGroup(shipmentNo: String) {

        try {
            completeHub?.send(
                PSWReceiptCompleteHubConfig.METHOD_LEAVE,
                shipmentNo
            )

            Log.d(TAG, "Left PSW Receipt completion group: $shipmentNo")

        } catch (e: Exception) {
            Log.e(TAG, "Completion group leave failed", e)
        }
    }


    // ------------------------------------------------
    // DESTROY
    // ------------------------------------------------

    override fun onDestroy() {

        isStopping = true
        reconnectJob?.cancel()

        // Leave changes hub group
        joinedShipmentNo?.let {
            leaveGroup(it)
        }

        // Leave completion hub group
        joinedCompleteShipmentNo?.let {
            leaveCompleteGroup(it)
        }

        try {
            networkCallback?.let {
                (getSystemService(Context.CONNECTIVITY_SERVICE)
                        as ConnectivityManager)
                    .unregisterNetworkCallback(it)
            }
        } catch (_: Exception) {
        }

        // Stop changes hub
        try {
            hubConnection?.stop()
        } catch (_: Exception) {
        }

        // Stop completion hub
        try {
            completeHub?.stop()
        } catch (_: Exception) {
        }

        hubConnection = null
        completeHub = null

        scope.cancel()

        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    // ------------------------------------------------
    // NOTIFICATION
    // ------------------------------------------------

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notificationManager?.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "PSW Receipt live sync",
                    NotificationManager.IMPORTANCE_LOW
                )
            )
        }
    }

    private fun buildNotification(text: String): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("PSW Receipt sync")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setOngoing(true)
            .build()

    private fun startForegroundCompat(text: String) {
        val notification = buildNotification(text)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(text: String) {
        notificationManager?.notify(
            NOTIFICATION_ID,
            buildNotification(text)
        )
    }
}

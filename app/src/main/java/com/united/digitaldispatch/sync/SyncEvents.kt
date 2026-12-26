package com.united.digitaldispatch.sync

import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * In-app signal "the local bales of this shipment changed" (a download applied
 * something). The Details screen listens and reloads its list.
 */

object SyncEvents {

    val detailsChanged = MutableSharedFlow<String>(extraBufferCapacity = 16)

    val shipmentCompleted = MutableSharedFlow<String>(extraBufferCapacity = 8)

    val pswShipmentCompleted =
        MutableSharedFlow<String>(extraBufferCapacity = 8)

    val receiptShipmentCompleted = MutableSharedFlow<String>(extraBufferCapacity = 8)

    // PSW Receipt completion event
    val pswReceiptShipmentCompleted = MutableSharedFlow<String>(extraBufferCapacity = 8)

    // GTD completion event
    val gtdShipmentCompleted = MutableSharedFlow<String>(extraBufferCapacity = 8)

    // GTD grade transfer completion event
    val gtdGradeTransferCompleted = MutableSharedFlow<String>(extraBufferCapacity = 8)
}

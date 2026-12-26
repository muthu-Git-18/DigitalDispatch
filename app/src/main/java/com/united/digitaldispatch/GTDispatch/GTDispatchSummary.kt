package com.united.digitaldispatch.GTDispatch

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.united.digitaldispatch.Apiservice.network.ApiClient
import com.united.digitaldispatch.Apiservice.viewmodel.GtdViewModelFactory
import com.united.digitaldispatch.GTDispatch.Adaptor.GTGradeSummary
import com.united.digitaldispatch.GTDispatch.Adaptor.GTSummaryAdapter
import com.united.digitaldispatch.GTDispatch.Adaptor.GTSummaryHeaderAdapter
import com.united.digitaldispatch.GTDispatch.repository.GtdRepository
import com.united.digitaldispatch.GTDispatch.viewmodel.GtdCompleteState
import com.united.digitaldispatch.GTDispatch.viewmodel.GtdHeaderState
import com.united.digitaldispatch.GTDispatch.viewmodel.GtdViewModel
import com.united.digitaldispatch.R
import com.united.digitaldispatch.data.local.AppDatabase
import com.united.digitaldispatch.data.local.entity.GtdDispatchDetailEntity
import com.united.digitaldispatch.sync.NetworkMonitor
import com.united.digitaldispatch.sync.SyncEvents
import com.united.digitaldispatch.sync.SyncManager
import com.united.digitaldispatch.utils.AppAlertDialog
import com.united.digitaldispatch.utils.AppLoader
import com.united.digitaldispatch.utils.CompletionDialog
import com.united.digitaldispatch.utils.CompletionStatus
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * GT Dispatch Summary.
 *
 * Button:
 *  - grade transfer bales exist and the grade transfer is NOT completed -> "GT SUMMARY"
 *    (opens the Grade Transfer Summary, where step 1 is completed)
 *  - otherwise                                                        -> "DISPATCH COMPLETE"
 *    (step 2: completes the dispatch)
 */
class GTDispatchSummary : AppCompatActivity() {

    private val gtdViewModel: GtdViewModel by viewModels {
        val db = AppDatabase.getInstance(applicationContext)

        GtdViewModelFactory(
            GtdRepository(
                api = ApiClient.instance,
                db = db,
                dispatchDao = db.gtdDispatchDao(),
                transferDao = db.gtdTransferDao(),
                stockDao = db.stockDao(),
                itemMasterDao = db.itemMasterDao()
            )
        )
    }

    private var shipmentNo = ""
    private var batchNo = ""

    // true while WE are completing, so our own SignalR echo does not show "completed on another device"
    private var completingHere = false

    private val loader by lazy { AppLoader(this) }

    private lateinit var summaryAdapter: GTSummaryAdapter
    private lateinit var rvHeader: RecyclerView
    private lateinit var rvItem: RecyclerView

    private lateinit var txtNoData: TextView
    private lateinit var txtTotalGrade: TextView
    private lateinit var txtTotalBales: TextView
    private lateinit var txtTotalQty: TextView
    private lateinit var txtOrgCode: TextView
    private lateinit var txtDate: TextView
    private lateinit var txtComplete: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_gtdispatch_summary)

        getIntentData()
        bindViews()
        setupLists()
        setupClickListeners()
        observeData()
    }

    override fun onResume() {
        super.onResume()

        if (::txtDate.isInitialized) {
            updateCurrentDate()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        loader.dismiss()
    }

    private fun getIntentData() {
        shipmentNo = intent
            .getStringExtra(GtdDispatch.EXTRA_SHIPMENT_NO)
            .orEmpty()

        batchNo = intent
            .getStringExtra(GtdDispatch.EXTRA_GT_REF_NO)
            .orEmpty()
    }

    private fun bindViews() {

        findViewById<TextView>(R.id.txt_header_id).text = shipmentNo

        txtOrgCode = findViewById(R.id.txt_org_code)
        txtDate = findViewById(R.id.txt_date)

        updateCurrentDate()

        rvHeader = findViewById(R.id.rv_header)
        rvItem = findViewById(R.id.rv_item)

        txtNoData = findViewById(R.id.txt_no_data)
        txtTotalGrade = findViewById(R.id.txt_tot_grade)
        txtTotalBales = findViewById(R.id.txt_tot_bales)
        txtTotalQty = findViewById(R.id.txt_tot_qty)
        txtComplete = findViewById(R.id.txt_complete)

        // Not calculating these fields for now.
        findViewById<View>(R.id.statsRow2).visibility = View.GONE
    }

    private fun updateCurrentDate() {
        txtDate.text = SimpleDateFormat(
            "dd-MM-yyyy",
            Locale.US
        ).format(Date())
    }

    private fun setupLists() {

        summaryAdapter = GTSummaryAdapter()

        rvHeader.layoutManager = LinearLayoutManager(this)
        rvHeader.adapter = GTSummaryHeaderAdapter()

        rvItem.layoutManager = LinearLayoutManager(this)
        rvItem.adapter = summaryAdapter
    }

    private fun setupClickListeners() {

        findViewById<ImageView>(R.id.btn_back).setOnClickListener {
            finish()
        }

        txtComplete.setOnClickListener {
            onCompleteClicked()
        }
    }

    // -------------------------------------------------
    // BUTTON : GT SUMMARY  ->  DISPATCH COMPLETE
    // -------------------------------------------------

    /** Grade transfer bales exist and their grade transfer is not completed yet. */
    private fun gtStillPending(): Boolean =
        gtdViewModel.transfers.value.isNotEmpty() && !gtdViewModel.gtCompleted.value

    private fun updateCompleteButton() {
        txtComplete.text = if (gtStillPending()) "GT SUMMARY" else "DISPATCH COMPLETE"
    }

    private fun onCompleteClicked() {

        if (!gtdViewModel.detailsLoaded.value) {
            toast("Data is loading, please wait")
            return
        }

        if (gtStillPending()) {
            // step 1 first
            startActivity(
                Intent(this, GTGradeTransferSummary::class.java).apply {
                    putExtra(GtdDispatch.EXTRA_SHIPMENT_NO, shipmentNo)
                    putExtra(GtdDispatch.EXTRA_GT_REF_NO, batchNo)
                }
            )
            return
        }

        onDispatchCompleteClicked()
    }

    // -------------------------------------------------
    // DISPATCH COMPLETE (step 2)
    // -------------------------------------------------

    private fun onDispatchCompleteClicked() {

        val details = gtdViewModel.details.value

        if (details.isEmpty()) {
            showError("No Bales Added", "No Bales Are Added Yet")
            return
        }

        // everything must be on the server before the dispatch is completed
        val pending = details.count { it.syncStatus != GtdDispatchDetailEntity.SYNC_SUCCESS }

        if (pending > 0) {
            SyncManager.syncNow(applicationContext)
            showError(
                "Upload Pending",
                "$pending bale(s) are still waiting to upload.\nUpload has been started, please try again in a moment."
            )
            return
        }

        if (NetworkMonitor.isHighQuality.value != true) {
            showError(
                "No Network",
                "Internet is not available or too weak.\nPlease try again when the network is good."
            )
            return
        }

        val total = details.size

        AppAlertDialog(
            activity = this,
            title = "Complete Dispatch",
            message = "Do you want to complete the dispatch of $total bales?\nThis action cannot be undone.",
            type = AppAlertDialog.Type.WARNING,
            positiveText = "Complete",
            negativeText = "Cancel"
        ) {
            completingHere = true
            gtdViewModel.completeDispatch(shipmentNo, total)
        }.show()
    }

    // -------------------------------------------------
    // OBSERVE
    // -------------------------------------------------

    private fun observeData() {

        if (shipmentNo.isBlank()) {
            txtOrgCode.text = ""
            updateCurrentDate()
            showNoData()
            return
        }

        gtdViewModel.loadHeader(shipmentNo)
        gtdViewModel.loadDetails(shipmentNo, batchNo)
        gtdViewModel.loadCompletionState(shipmentNo)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {

                // Observe shipment header.
                launch {
                    gtdViewModel.header.collect { state ->

                        when (state) {

                            is GtdHeaderState.Loaded -> {
                                txtOrgCode.text = state.header.senderOrgnCode

                                // the list screen may not have sent the batch no
                                if (batchNo.isBlank() && state.header.gtRefNo.isNotBlank()) {
                                    batchNo = state.header.gtRefNo
                                    gtdViewModel.loadDetails(shipmentNo, batchNo)
                                }
                            }

                            is GtdHeaderState.Missing -> {
                                txtOrgCode.text = ""
                            }

                            is GtdHeaderState.Loading -> {
                                // Keep the current UI values while loading.
                            }
                        }
                    }
                }

                // Observe overall dispatch details.
                launch {
                    gtdViewModel.details.collect { dispatchRecords ->

                        val summary = dispatchRecords
                            .groupBy { it.grade }
                            .map { (grade, records) ->

                                GTGradeSummary(
                                    grade = grade,
                                    bales = records.size,
                                    qty = records.sumOf {
                                        it.dispatchWeight.toDoubleOrNull() ?: 0.0
                                    }
                                )
                            }
                            .sortedBy { it.grade }

                        summaryAdapter.submitList(summary)

                        val hasData = summary.isNotEmpty()

                        rvItem.visibility = if (hasData) View.VISIBLE else View.GONE
                        txtNoData.visibility = if (hasData) View.GONE else View.VISIBLE

                        txtTotalGrade.text = summary.size.toString()
                        txtTotalBales.text = dispatchRecords.size.toString()

                        txtTotalQty.text = String.format(
                            Locale.US,
                            "%.2f",
                            summary.sumOf { it.qty }
                        )
                    }
                }

                // The button text depends on these three.
                launch { gtdViewModel.transfers.collect { updateCompleteButton() } }
                launch { gtdViewModel.gtCompleted.collect { updateCompleteButton() } }
                launch { gtdViewModel.detailsLoaded.collect { updateCompleteButton() } }

                // Result of the dispatch complete API.
                launch {
                    gtdViewModel.completeDispatchState.collect { state ->

                        when (state) {

                            is GtdCompleteState.Idle -> {
                            }

                            is GtdCompleteState.Loading -> {
                                loader.show("Completing Dispatch")
                            }

                            is GtdCompleteState.Success -> {
                                loader.dismiss()
                                gtdViewModel.resetCompleteDispatchState()

                                SyncManager.clearActiveShipment(
                                    shipmentNo,
                                    SyncManager.SyncModule.GTD
                                )

                                CompletionDialog(
                                    activity = this@GTDispatchSummary,
                                    title = "Dispatch Completed!",
                                    message = state.message.ifBlank {
                                        "Dispatch completed successfully."
                                    },
                                    detail = state.detail,
                                    buttonText = "Done",
                                    status = CompletionStatus.SUCCESS
                                ) { goBackToGtdList() }.show()
                            }

                            is GtdCompleteState.Error -> {
                                completingHere = false
                                loader.dismiss()
                                gtdViewModel.resetCompleteDispatchState()

                                CompletionDialog(
                                    activity = this@GTDispatchSummary,
                                    title = "Unable to Complete!",
                                    message = state.message,
                                    detail = shipmentNo,
                                    buttonText = "OK",
                                    status = CompletionStatus.ERROR
                                ).show()
                            }
                        }
                    }
                }

                // Whole shipment completed on ANOTHER device.
                launch {
                    SyncEvents.gtdShipmentCompleted.collect { completed ->
                        if (completed == shipmentNo && !completingHere && !isFinishing) {
                            CompletionDialog(
                                activity = this@GTDispatchSummary,
                                title = "Shipment Completed",
                                message = "This shipment was completed on another device.",
                                detail = completed
                            ) { goBackToGtdList() }.show()
                        }
                    }
                }

                // Grade transfer completed on another device: the Room flow above already
                // switched the button to "DISPATCH COMPLETE", just tell the user.
                launch {
                    SyncEvents.gtdGradeTransferCompleted.collect { completed ->
                        if (completed == shipmentNo && !completingHere) {
                            toast("Grade transfer was completed on another device")
                        }
                    }
                }
            }
        }
    }

    private fun goBackToGtdList() {
        startActivity(
            Intent(this, GtdDispatch::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        )
        finish()
    }

    private fun showNoData() {

        summaryAdapter.submitList(emptyList())

        rvItem.visibility = View.GONE
        txtNoData.visibility = View.VISIBLE

        txtTotalGrade.text = "0"
        txtTotalBales.text = "0"
        txtTotalQty.text = "0.00"
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun showError(title: String, message: String, onOk: () -> Unit = {}) {
        AppAlertDialog(
            activity = this,
            title = title,
            message = message
        ) {
            onOk()
        }.show()
    }
}
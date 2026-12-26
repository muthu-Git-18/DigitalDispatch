package com.united.digitaldispatch.GTDispatch

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.FrameLayout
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
 * Step 1 of the GT completion: complete the GRADE TRANSFER of the batch.
 * After it succeeds this screen closes and the GT Dispatch Summary shows "DISPATCH COMPLETE".
 */
class GTGradeTransferSummary : AppCompatActivity() {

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
        setContentView(R.layout.activity_gtgrade_transfer_summary)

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

        // Hide the second stats row because these values are not calculated.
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

        findViewById<FrameLayout>(R.id.constraint_back_container)
            .setOnClickListener {
                finish()
            }

        txtComplete.setOnClickListener {
            onCompleteClicked()
        }
    }

    // -------------------------------------------------
    // GT COMPLETE
    // -------------------------------------------------

    private fun onCompleteClicked() {

        if (gtdViewModel.gtCompleted.value) {
            toast("Grade transfer is already completed")
            return
        }

        if (!gtdViewModel.detailsLoaded.value) {
            toast("Data is loading, please wait")
            return
        }

        val transferCount = gtdViewModel.transfers.value.size

        if (transferCount == 0) {
            showError("No Bales", "No grade transfer bales to complete")
            return
        }

        // everything must be on the server before the grade transfer is completed
        val pending = gtdViewModel.details.value
            .count { it.syncStatus != GtdDispatchDetailEntity.SYNC_SUCCESS }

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

        AppAlertDialog(
            activity = this,
            title = "Complete Grade Transfer",
            message = "Do you want to complete the grade transfer of $transferCount bales?\nThis action cannot be undone.",
            type = AppAlertDialog.Type.WARNING,
            positiveText = "Complete",
            negativeText = "Cancel"
        ) {
            completingHere = true
            gtdViewModel.completeGradeTransfer(shipmentNo, batchNo, transferCount)
        }.show()
    }

    private fun applyCompletedState(completed: Boolean) {
        txtComplete.text = if (completed) "GT COMPLETED" else "GT COMPLETE"
        txtComplete.isEnabled = !completed
        txtComplete.alpha = if (completed) 0.5f else 1f
    }

    // -------------------------------------------------
    // OBSERVE
    // -------------------------------------------------

    private fun observeData() {

        if (shipmentNo.isBlank() || batchNo.isBlank()) {
            txtOrgCode.text = ""
            updateCurrentDate()
            showNoData()
            txtComplete.isEnabled = false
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

                // Observe grade-transfer details only.
                launch {
                    gtdViewModel.transfers.collect { transfers ->

                        val summary = transfers
                            .groupBy { it.classificationGrade }
                            .map { (grade, records) ->

                                GTGradeSummary(
                                    grade = grade,
                                    bales = records.size,
                                    qty = records.sumOf {
                                        it.weightAfterClassify.toDoubleOrNull() ?: 0.0
                                    }
                                )
                            }
                            .sortedBy { it.grade }

                        summaryAdapter.submitList(summary)

                        val hasData = summary.isNotEmpty()

                        rvItem.visibility = if (hasData) View.VISIBLE else View.GONE
                        txtNoData.visibility = if (hasData) View.GONE else View.VISIBLE

                        txtTotalGrade.text = summary.size.toString()
                        txtTotalBales.text = transfers.size.toString()

                        txtTotalQty.text = String.format(
                            Locale.US,
                            "%.2f",
                            summary.sumOf { it.qty }
                        )
                    }
                }

                // Already completed (here or on another device).
                launch {
                    gtdViewModel.gtCompleted.collect { applyCompletedState(it) }
                }

                // Result of the GT complete API.
                launch {
                    gtdViewModel.completeGradeTransferState.collect { state ->

                        when (state) {

                            is GtdCompleteState.Idle -> {
                            }

                            is GtdCompleteState.Loading -> {
                                loader.show("Completing Grade Transfer")
                            }

                            is GtdCompleteState.Success -> {
                                loader.dismiss()
                                gtdViewModel.resetCompleteGradeTransferState()

                                // back to the GT Dispatch Summary, its button is now "DISPATCH COMPLETE"
                                CompletionDialog(
                                    activity = this@GTGradeTransferSummary,
                                    title = "Grade Transfer Completed!",
                                    message = state.message.ifBlank {
                                        "Grade transfer completed successfully."
                                    },
                                    detail = batchNo,
                                    buttonText = "Next",
                                    status = CompletionStatus.SUCCESS
                                ) { finish() }.show()
                            }

                            is GtdCompleteState.Error -> {
                                completingHere = false
                                loader.dismiss()
                                gtdViewModel.resetCompleteGradeTransferState()

                                CompletionDialog(
                                    activity = this@GTGradeTransferSummary,
                                    title = "Unable to Complete!",
                                    message = state.message,
                                    detail = batchNo,
                                    buttonText = "OK",
                                    status = CompletionStatus.ERROR
                                ).show()
                            }
                        }
                    }
                }

                // Grade transfer completed on ANOTHER device.
                launch {
                    SyncEvents.gtdGradeTransferCompleted.collect { completed ->
                        if (completed == shipmentNo && !completingHere && !isFinishing) {
                            CompletionDialog(
                                activity = this@GTGradeTransferSummary,
                                title = "Grade Transfer Completed",
                                message = "The grade transfer of this shipment was completed on another device.",
                                detail = batchNo
                            ) { finish() }.show()
                        }
                    }
                }

                // Whole shipment completed on ANOTHER device.
                launch {
                    SyncEvents.gtdShipmentCompleted.collect { completed ->
                        if (completed == shipmentNo && !completingHere && !isFinishing) {
                            CompletionDialog(
                                activity = this@GTGradeTransferSummary,
                                title = "Shipment Completed",
                                message = "This shipment was completed on another device.",
                                detail = completed
                            ) { goBackToGtdList() }.show()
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
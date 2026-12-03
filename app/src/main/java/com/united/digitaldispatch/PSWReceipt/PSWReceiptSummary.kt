package com.united.digitaldispatch.PSWReceipt

import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import android.content.Intent
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.RecyclerView
import com.united.digitaldispatch.Apiservice.network.ApiClient
import com.united.digitaldispatch.Apiservice.repository.PswReceiptRepository
import com.united.digitaldispatch.Apiservice.viewmodel.PswReceiptViewModel
import com.united.digitaldispatch.Apiservice.viewmodel.PswReceiptViewModelFactory
import com.united.digitaldispatch.PSWReceipt.Adaptor.PSWReceiptSummaryAdapter
import com.united.digitaldispatch.PSWReceipt.Adaptor.PSWReceiptSummaryCalc
import com.united.digitaldispatch.R
import com.united.digitaldispatch.Receipt.Adaptor.ReceiptSummaryHeaderAdapter
import com.united.digitaldispatch.data.local.AppDatabase
import com.united.digitaldispatch.data.local.entity.PswReceiptDetailEntity
import com.united.digitaldispatch.utils.SessionManager
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.widget.Toast
import com.united.digitaldispatch.sync.SyncEvents
import com.united.digitaldispatch.Apiservice.viewmodel.PswReceiptCompleteState
import com.united.digitaldispatch.utils.CompleteConfirmDialog
import com.united.digitaldispatch.utils.CompletionDialog

/**
 * PSW Receipt Summary
 * Grade-wise totals of one PSW shipment.
 */
class PSWReceiptSummary : AppCompatActivity() {

    private lateinit var viewModel: PswReceiptViewModel

    private lateinit var txtTitle: TextView
    private lateinit var txtOrgCode: TextView
    private lateinit var txtDate: TextView
    private lateinit var txtHeaderId: TextView

    private lateinit var txtTotGrade: TextView
    private lateinit var txtTotBales: TextView
    private lateinit var txtTotQty: TextView

    private lateinit var txtNoData: TextView
    private lateinit var txtComplete: TextView

    private lateinit var rvHeader: RecyclerView
    private lateinit var rvItem: RecyclerView

    // Reuse normal Receipt header adapter
    private val headerAdapter = ReceiptSummaryHeaderAdapter()

    // PSW-specific item adapter
    private val adapter = PSWReceiptSummaryAdapter()

    private var completionShown = false

    private var shipmentNo = ""
    private var orgType = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_pswreceipt_summary)

        shipmentNo = intent.getStringExtra(
            "extra_psw_receipt_shipment_no"
        ).orEmpty()

        Log.d("PSWReceiptSummary", "shipmentNo=[$shipmentNo]")

        if (shipmentNo.isBlank()) {
            finish()
            return
        }

        orgType = SessionManager(this).getModuleType().orEmpty()

        bindViews()
        setupViewModel()
        setContentData()
        setupLists()
        observeData()

        viewModel.setShipment(shipmentNo)
        viewModel.loadDetails(shipmentNo)
    }

    private fun bindViews() {

        txtTitle = findViewById(R.id.txt_title)
        txtOrgCode = findViewById(R.id.txt_org_code)
        txtDate = findViewById(R.id.txt_date)
        txtHeaderId = findViewById(R.id.txt_pswheader_id)

        txtTotGrade = findViewById(R.id.txt_psw_tot_grade)
        txtTotBales = findViewById(R.id.txt_psw_tot_bales)
        txtTotQty = findViewById(R.id.txt_psw_tot_qty)

        txtNoData = findViewById(R.id.txt_no_data)
        txtComplete = findViewById(R.id.txt_psw_complete)

        rvHeader = findViewById(R.id.rv_header)
        rvItem = findViewById(R.id.rv_item)

        txtComplete.setOnClickListener {
            onCompleteClicked()
        }

        findViewById<FrameLayout>(R.id.constraint_back_container)
            .setOnClickListener {
                finish()
            }
    }

    private fun setupViewModel() {

        val db = AppDatabase.getInstance(applicationContext)

        val repository = PswReceiptRepository(
            api = ApiClient.instance,
            dao = db.pswReceiptHeaderDao(),
            detailDao = db.pswReceiptDetailDao(),
            db = db
        )

        val factory = PswReceiptViewModelFactory(repository)

        viewModel = ViewModelProvider(
            this,
            factory
        )[PswReceiptViewModel::class.java]
    }

    private fun setContentData() {

        txtTitle.text =
            if (orgType.isNotEmpty()) {
                "PSW Receipt ($orgType)"
            } else {
                "PSW Receipt"
            }

        txtDate.text = SimpleDateFormat(
            "dd-MM-yyyy",
            Locale.getDefault()
        ).format(Date())

        txtHeaderId.text = shipmentNo
    }

    private fun setupLists() {

        rvHeader.adapter = headerAdapter
        rvItem.adapter = adapter
    }

    private fun observeData() {

        lifecycleScope.launch {

            repeatOnLifecycle(Lifecycle.State.STARTED) {

                launch {
                    viewModel.details.collect { bales ->
                        render(bales)
                    }
                }

                // Completion on this device
                launch {
                    viewModel.completeState.collect { state ->

                        when (state) {

                            is PswReceiptCompleteState.Loading -> {
                                txtComplete.isEnabled = false
                            }

                            is PswReceiptCompleteState.Success -> {
                                txtComplete.isEnabled = true
                                viewModel.resetCompleteState()
                                showCompleted()
                            }

                            is PswReceiptCompleteState.Error -> {
                                txtComplete.isEnabled = true

                                Toast.makeText(
                                    this@PSWReceiptSummary,
                                    state.message,
                                    Toast.LENGTH_LONG
                                ).show()

                                viewModel.resetCompleteState()
                            }

                            else -> {
                                txtComplete.isEnabled = true
                            }
                        }
                    }
                }

                // Completion on another device (SignalR)
                launch {
                    SyncEvents.pswReceiptShipmentCompleted.collect { completed ->
                        if (completed.trim() == shipmentNo.trim()) {
                            showCompleted()
                        }
                    }
                }
            }
        }
    }

    private fun goBackToPswReceiptList() {
        val intent = Intent(this, PswReceipt::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        startActivity(intent)
        finish()
    }

    private fun onCompleteClicked() {

        val bales = viewModel.details.value

        val total = bales.size

        val received = bales.count {
            it.status.equals(
                PswReceiptDetailEntity.STATUS_RECEIVED,
                ignoreCase = true
            )
        }

        if (total == 0) {
            Toast.makeText(
                this,
                "No PSW bales to complete",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        if (received < total) {
            Toast.makeText(
                this,
                "Please complete receipt for all PSW bales",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        CompleteConfirmDialog(
            activity = this,
            title = "Complete PSW Receipt?",
            message = "Once completed, this PSW receipt cannot be changed.",
            detail = "SHIPMENT  $shipmentNo",
            stats = listOf(
                "Bales" to total.toString(),
                "Qty" to txtTotQty.text.toString()
            )
        ) {
            viewModel.completePswReceipt(shipmentNo)
        }.show()
    }

    private fun showCompleted() {

        if (completionShown || isFinishing) return

        completionShown = true

        CompletionDialog(
            activity = this,
            title = "PSW Receipt Completed",
            message = "PSW Receipt Completed Successfully.",
            detail = shipmentNo
        ) {
            goBackToPswReceiptList()
        }.show()
    }

    private fun render(bales: List<PswReceiptDetailEntity>) {

        val grades = PSWReceiptSummaryCalc.byGrade(bales)

        adapter.submitList(grades)

        val hasData = grades.isNotEmpty()

        rvItem.visibility =
            if (hasData) View.VISIBLE else View.GONE

        txtNoData.visibility =
            if (hasData) View.GONE else View.VISIBLE

        // Organisation code
        txtOrgCode.text =
            bales.firstOrNull()?.receiverOrgnCode.orEmpty()

        // Summary totals
        txtTotGrade.text = grades.size.toString()

        txtTotBales.text = bales.size.toString()

        txtTotQty.text = String.format(
            Locale.US,
            "%.2f",
            grades.sumOf { it.qty }
        )
    }
}

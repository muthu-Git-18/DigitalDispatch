package com.united.digitaldispatch.GTDispatch

import android.os.Bundle
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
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
import com.united.digitaldispatch.GTDispatch.viewmodel.GtdHeaderState
import com.united.digitaldispatch.GTDispatch.viewmodel.GtdViewModel
import com.united.digitaldispatch.R
import com.united.digitaldispatch.data.local.AppDatabase
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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

    private lateinit var summaryAdapter: GTSummaryAdapter
    private lateinit var rvHeader: RecyclerView
    private lateinit var rvItem: RecyclerView

    private lateinit var txtNoData: TextView
    private lateinit var txtTotalGrade: TextView
    private lateinit var txtTotalBales: TextView
    private lateinit var txtTotalQty: TextView
    private lateinit var txtOrgCode: TextView
    private lateinit var txtDate: TextView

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

        findViewById<TextView>(R.id.txt_complete).setOnClickListener {
            // GT COMPLETE functionality will be added later.
        }
    }

    private fun observeData() {

        if (shipmentNo.isBlank() || batchNo.isBlank()) {
            txtOrgCode.text = ""
            updateCurrentDate()
            showNoData()
            return
        }

        gtdViewModel.loadHeader(shipmentNo)
        gtdViewModel.loadDetails(shipmentNo, batchNo)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {

                // Observe shipment header.
                launch {
                    gtdViewModel.header.collect { state ->

                        when (state) {

                            is GtdHeaderState.Loaded -> {
                                txtOrgCode.text =
                                    state.header.senderOrgnCode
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
                                        it.weightAfterClassify.toDoubleOrNull()
                                            ?: 0.0
                                    }
                                )
                            }
                            .sortedBy { it.grade }

                        summaryAdapter.submitList(summary)

                        val hasData = summary.isNotEmpty()

                        rvItem.visibility =
                            if (hasData) View.VISIBLE else View.GONE

                        txtNoData.visibility =
                            if (hasData) View.GONE else View.VISIBLE

                        txtTotalGrade.text = summary.size.toString()
                        txtTotalBales.text = transfers.size.toString()

                        val totalQty = summary.sumOf { it.qty }

                        txtTotalQty.text = String.format(
                            Locale.US,
                            "%.2f",
                            totalQty
                        )
                    }
                }
            }
        }
    }

    private fun showNoData() {

        summaryAdapter.submitList(emptyList())

        rvItem.visibility = View.GONE
        txtNoData.visibility = View.VISIBLE

        txtTotalGrade.text = "0"
        txtTotalBales.text = "0"
        txtTotalQty.text = "0.00"
    }
}

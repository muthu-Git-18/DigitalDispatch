package com.united.digitaldispatch.GTDispatch

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.RecyclerView
import com.united.digitaldispatch.Apiservice.network.ApiClient
import com.united.digitaldispatch.Apiservice.viewmodel.GtdViewModelFactory
import com.united.digitaldispatch.GTDispatch.repository.GtdRepository
import com.united.digitaldispatch.GTDispatch.viewmodel.GtdViewModel
import com.united.digitaldispatch.GTDispatch.viewmodel.SyncGtdHeadersState
import com.united.digitaldispatch.R
import com.united.digitaldispatch.data.local.AppDatabase
import com.united.digitaldispatch.data.local.entity.GtdDispatchHeaderEntity
import com.united.digitaldispatch.utils.AppLoader
import com.united.digitaldispatch.utils.ConfirmDispatchDialog
import com.united.digitaldispatch.utils.SessionManager
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class GtdDispatch : AppCompatActivity() {

    companion object {
        const val EXTRA_SHIPMENT_NO = "extra_shipment_no"
        const val EXTRA_TRUCK_NO = "extra_truck_no"
        const val EXTRA_WEIGHMENT_TYPE = "extra_weighment_type"
        const val EXTRA_GT_REF_NO = "extra_gt_ref_no"
    }

    private lateinit var sessionManager: SessionManager

    private lateinit var rvHeaders: RecyclerView
    private lateinit var edtSearch: EditText
    private lateinit var tvEmpty: TextView
    private lateinit var btnBack: ImageView
    private lateinit var btnCreateHeader: AppCompatButton
    private lateinit var btnProceed: AppCompatButton

    // delete is not needed for now, so the adapter callback does nothing
    private val adapter = GtdDispatchHeaderAdapter { _ -> }

    private var allHeaders: List<GtdDispatchHeaderEntity> = emptyList()
    private var animateNextSubmit = true

    private val loader by lazy { AppLoader(this) }

    // Create Header screen returns RESULT_OK after a header was created.
    // Both tables are already saved locally and the Room flow updates the list,
    // so no server sync is needed here.
    private val createHeaderLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                animateNextSubmit = true
            }
        }

    private val viewModel: GtdViewModel by viewModels {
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

    // -------------------------------------------------
    // ON CREATE
    // -------------------------------------------------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        sessionManager = SessionManager(this)

        setContentView(R.layout.activity_gtddispatch)

        initViews()
        setupClickListeners()
        setupList()
        setupSearch()
        observeGtdHeaders()
        observeGtdSyncState()

        // one server sync when the screen first opens (not on every resume)
        if (savedInstanceState == null) {
            refreshHeadersFromServer()
        }
    }

    override fun onResume() {
        super.onResume()
        animateNextSubmit = true
    }

    override fun onDestroy() {
        loader.dismiss()
        super.onDestroy()
    }

    // -------------------------------------------------
    // VIEWS
    // -------------------------------------------------

    private fun initViews() {
        rvHeaders = findViewById(R.id.rv_header_select)
        edtSearch = findViewById(R.id.edt_searchBar)
        tvEmpty = findViewById(R.id.tvEmpty)

        btnBack = findViewById(R.id.btn_back)
        btnCreateHeader = findViewById(R.id.btn_createHeader)
        btnProceed = findViewById(R.id.btn_proceed)

        findViewById<TextView>(R.id.txt_org_code).text =
            sessionManager.getOrganizationCode().orEmpty()

        findViewById<TextView>(R.id.txt_date).text =
            SimpleDateFormat("dd-MM-yyyy", Locale.US).format(Date())
    }

    private fun setupList() {
        rvHeaders.adapter = adapter
    }

    // -------------------------------------------------
    // OBSERVE
    // -------------------------------------------------

    private fun observeGtdHeaders() {

        val org = sessionManager.getOrganizationCode()

        if (org.isNullOrBlank()) {
            Toast.makeText(this, "Organization not found in session", Toast.LENGTH_SHORT).show()
            return
        }

        viewModel.loadLocalHeaders(org)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.localHeaders.collect { headers ->
                    allHeaders = headers
                    applyFilter(edtSearch.text.toString())
                }
            }
        }
    }

    private fun observeGtdSyncState() {

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {

                viewModel.syncHeadersState.collect { state ->

                    when (state) {

                        is SyncGtdHeadersState.Idle -> {
                        }

                        is SyncGtdHeadersState.Loading -> {
                            loader.show("GTD Header Loading")
                        }

                        is SyncGtdHeadersState.Success -> {
                            loader.dismiss()
                            animateNextSubmit = true
                            viewModel.resetSyncHeadersState()
                        }

                        is SyncGtdHeadersState.Error -> {
                            loader.dismiss()
                            viewModel.resetSyncHeadersState()
                            // saved headers are still shown by the Room flow
                            Toast.makeText(
                                this@GtdDispatch,
                                "${state.message}\nShowing saved headers",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            }
        }
    }

    // -------------------------------------------------
    // SEARCH (shipment no / truck no)
    // -------------------------------------------------

    private fun setupSearch() {

        edtSearch.addTextChangedListener(object : TextWatcher {

            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                applyFilter(s?.toString().orEmpty())
            }

            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private fun applyFilter(query: String) {

        val q = query.trim()

        val filtered =
            if (q.isEmpty()) {
                allHeaders
            } else {
                allHeaders.filter {
                    it.shipmentNo.contains(q, ignoreCase = true) ||
                            it.senderTruckNo.contains(q, ignoreCase = true)
                }
            }

        val animate = animateNextSubmit && q.isEmpty() && filtered.isNotEmpty()

        adapter.submitList(filtered) {
            if (animate) rvHeaders.scheduleLayoutAnimation()
        }

        if (q.isEmpty()) animateNextSubmit = false

        if (filtered.isEmpty()) {
            tvEmpty.text =
                if (q.isEmpty()) "No GT dispatch headers yet.\nTap Create Header to add one."
                else "No header matches \"$q\""
            tvEmpty.visibility = View.VISIBLE
        } else {
            tvEmpty.visibility = View.GONE
        }
    }

    // -------------------------------------------------
    // SERVER SYNC
    // -------------------------------------------------

    private fun refreshHeadersFromServer() {

        val code = sessionManager.getOrganizationCode()

        if (code.isNullOrBlank()) return

        viewModel.syncHeaders(code)
    }

    // -------------------------------------------------
    // CLICKS
    // -------------------------------------------------

    private fun setupClickListeners() {

        btnBack.setOnClickListener {
            finish()
        }

        btnProceed.setOnClickListener {
            onProceedClicked()
        }

        btnCreateHeader.setOnClickListener {
            createHeaderLauncher.launch(
                Intent(this@GtdDispatch, CreateHeaderGTDispatch::class.java)
            )
        }
    }

    private fun onProceedClicked() {

        val selected = adapter.getSelected()

        if (selected == null) {
            Toast.makeText(this, "Select any header", Toast.LENGTH_SHORT).show()
            return
        }

        val unit = if (selected.uom.equals("KG", ignoreCase = true)) "/Kg" else "/Truck"

        val freight = if (selected.frieghtCharges % 1.0 == 0.0) {
            selected.frieghtCharges.toLong().toString()
        } else {
            selected.frieghtCharges.toString()
        }

        val weighmentText =
            if (selected.weighmentType == "TWT") "20% Weighment" else "100% Weighment"

        val rows = listOf(
            "Receiver" to selected.receiverOrgnCode,
            "Weighment" to weighmentText,
            "Truck No" to selected.senderTruckNo,
            "RC No" to selected.rcNo,
            "Driver" to selected.driverName,
            "Truck Type" to selected.typeOfTruck
        )

        ConfirmDispatchDialog(
            activity = this,
            shipmentNo = selected.shipmentNo,
            rows = rows,
            freightText = "$freight $unit",
            title = "Proceed to Details",
            confirmText = "Proceed"
        ) {
            openDetails(selected)
        }.show()
    }

    private fun openDetails(header: GtdDispatchHeaderEntity) {

        val intent = Intent(this@GtdDispatch, GTDispatchDetails::class.java).apply {
            putExtra(EXTRA_SHIPMENT_NO, header.shipmentNo)
            putExtra(EXTRA_TRUCK_NO, header.senderTruckNo)
            putExtra(EXTRA_WEIGHMENT_TYPE, header.weighmentType)
            putExtra(EXTRA_GT_REF_NO, header.gtRefNo)
        }

        startActivity(intent)
    }
}
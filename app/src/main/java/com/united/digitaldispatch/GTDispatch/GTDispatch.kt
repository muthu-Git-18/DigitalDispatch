package com.united.digitaldispatch.GTDispatch

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import com.united.digitaldispatch.Apiservice.viewmodel.GtdViewModelFactory
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import android.widget.Toast
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import androidx.recyclerview.widget.RecyclerView
import com.united.digitaldispatch.Apiservice.network.ApiClient
import com.united.digitaldispatch.GTDispatch.repository.GtdRepository
import com.united.digitaldispatch.GTDispatch.viewmodel.GtdViewModel
import com.united.digitaldispatch.GTDispatch.viewmodel.SyncGtdHeadersState
import com.united.digitaldispatch.R
import com.united.digitaldispatch.data.local.AppDatabase
import com.united.digitaldispatch.data.local.entity.GtdDispatchHeaderEntity
import com.united.digitaldispatch.utils.AppLoader
import com.united.digitaldispatch.utils.ConfirmDispatchDialog
import com.united.digitaldispatch.utils.SessionManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.getValue

class GtdDispatch : AppCompatActivity() {

    companion object {
        const val EXTRA_SHIPMENT_NO = "extra_shipment_no"
        const val EXTRA_TRUCK_NO = "extra_truck_no"
    }

    private lateinit var sessionManager: SessionManager

    private lateinit var rvHeaders: RecyclerView
    private lateinit var edtSearch: EditText
    private lateinit var tvEmpty: TextView
    private lateinit var btnBack: ImageView
    private lateinit var btnCreateHeader: AppCompatButton
    private lateinit var btnProceed: AppCompatButton

    private lateinit var adapter: GtdDispatchHeaderAdapter

    private var allHeaders: List<GtdDispatchHeaderEntity> = emptyList()
    private var animateNextSubmit = true

    private val loader by lazy { AppLoader(this) }

    private val createHeaderLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                refreshHeadersFromServer()
            }
        }

    private val viewModel: GtdViewModel by viewModels {
        val db = AppDatabase.getInstance(applicationContext)

        GtdViewModelFactory(
            GtdRepository(
                ApiClient.instance,
                db,
                db.gtdDispatchDao(),
                db.gtdTransferDao()
            )
        )
    }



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
    }

    override fun onResume() {
        super.onResume()
        animateNextSubmit = true
        refreshHeadersFromServer()
    }

    override fun onDestroy() {
        loader.dismiss()
        super.onDestroy()
    }
    private fun initViews(){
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

        adapter = GtdDispatchHeaderAdapter { header ->
            //confirmDelete(header)
        }
        rvHeaders.adapter = adapter
    }

    private fun observeGtdHeaders() {

        val org = sessionManager.getOrganizationCode()

        if (org.isNullOrBlank()) return

        // Start observing Room headers
        viewModel.loadLocalHeaders(org)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {

                viewModel.localHeaders.collect { headers ->

                    allHeaders = headers

                    applyFilter(
                        edtSearch.text.toString()
                    )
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
                            loader.dismiss()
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

                            Toast.makeText(
                                this@GtdDispatch,
                                "${state.message}\nShowing saved headers",
                                Toast.LENGTH_LONG
                            ).show()

                            viewModel.resetSyncHeadersState()
                        }
                    }
                }
            }
        }
    }

    private fun setupSearch() {

        edtSearch.addTextChangedListener(object : TextWatcher {

            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                applyFilter(s?.toString().orEmpty())
            }

            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private fun setupClickListeners() {
        btnBack.setOnClickListener {
            finish()
        }

        btnProceed.setOnClickListener {
            onProceedClicked()
        }

        btnCreateHeader.setOnClickListener {
            val intent = Intent(this@GtdDispatch, CreateHeaderGTDispatch::class.java)
            createHeaderLauncher.launch(intent)
        }

    }

    private fun applyFilter(query: String) {

        val q = query.trim()

        val filtered =
            if (q.isEmpty()) {
                allHeaders
            } else {
                allHeaders.filter {
                    it.shipmentNo.contains(q, ignoreCase = true) ||
                            it.senderTruckNo.orEmpty().contains(q, ignoreCase = true)
                }
            }

        val animate = animateNextSubmit && q.isEmpty() && filtered.isNotEmpty()

        adapter.submitList(filtered) {
            if (animate) rvHeaders.scheduleLayoutAnimation()
        }

        if (q.isEmpty()) animateNextSubmit = false

        if (filtered.isEmpty()) {
            tvEmpty.text =
                if (q.isEmpty()) "No dispatch headers yet.\nTap Create Header to add one."
                else "No header matches \"$q\""
            tvEmpty.visibility = View.VISIBLE
        } else {
            tvEmpty.visibility = View.GONE
        }
    }

    private fun onProceedClicked() {

        val selected = adapter.getSelected()

        if (selected == null) {
            Toast.makeText(
                this,
                "Please select a shipment",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val unit = if (selected.uom.equals("KG", ignoreCase = true)) {
            "/Kg"
        } else {
            "/Truck"
        }

        val freight = if (selected.frieghtCharges % 1.0 == 0.0) {
            selected.frieghtCharges.toLong().toString()
        } else {
            selected.frieghtCharges.toString()
        }

        val rows = listOf(
            "Receiver" to selected.receiverOrgnCode.orEmpty(),
            "Truck No" to selected.senderTruckNo.orEmpty(),
            "RC No" to selected.rcNo.orEmpty(),
            "Driver" to selected.driverName.orEmpty(),
            "Truck Type" to selected.typeOfTruck.orEmpty()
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

        val intent = Intent(
            this@GtdDispatch,
            GTDispatchDetails::class.java
        ).apply {
            putExtra(EXTRA_SHIPMENT_NO, header.shipmentNo)
            putExtra(EXTRA_TRUCK_NO, header.senderTruckNo.orEmpty())
        }

        startActivity(intent)
    }

    private fun refreshHeadersFromServer() {

        val code = sessionManager.getOrganizationCode()

        if (code.isNullOrBlank()) return

        viewModel.syncHeaders(code)
    }


    /*private fun confirmDelete(header: DispatchHeaderEntity) {

        DeleteConfirmDialog(
            activity = this,
            title = "Delete Shipment?",
            highlight = header.shipmentNo,
            message = "This shipment will be deleted.\nThis action cannot be undone."
        ) {
            deletingShipmentNo = header.shipmentNo
            viewModel.deleteDispatchHeader(header.shipmentNo)
        }.show()
    }*/

}
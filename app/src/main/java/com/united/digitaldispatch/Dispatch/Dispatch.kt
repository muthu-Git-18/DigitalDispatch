package com.united.digitaldispatch.Dispatch

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import com.united.digitaldispatch.utils.CompletionDialog
import com.united.digitaldispatch.utils.CompletionStatus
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
import com.united.digitaldispatch.Apiservice.repository.MasterDataRepository
import com.united.digitaldispatch.Apiservice.viewmodel.DeleteHeaderState
import com.united.digitaldispatch.Apiservice.viewmodel.DispatchViewModel
import com.united.digitaldispatch.Apiservice.viewmodel.DispatchViewModelFactory
import com.united.digitaldispatch.Apiservice.viewmodel.SyncHeadersState
import com.united.digitaldispatch.R
import com.united.digitaldispatch.data.local.AppDatabase
import com.united.digitaldispatch.data.local.entity.DispatchHeaderEntity
import com.united.digitaldispatch.utils.AppLoader
import com.united.digitaldispatch.utils.ConfirmDispatchDialog
import com.united.digitaldispatch.utils.DeleteConfirmDialog
import com.united.digitaldispatch.utils.SessionManager
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class Dispatch : AppCompatActivity() {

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

    private val adapter = DispatchHeaderAdapter { header ->
        confirmDelete(header)
    }

    private val loader by lazy { AppLoader(this) }

    // Create Header screen returns RESULT_OK after a header was created
    private val createHeaderLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                refreshHeadersFromServer()
            }
        }

    private var allHeaders: List<DispatchHeaderEntity> = emptyList()
    private var animateNextSubmit = true

    private var deletingShipmentNo: String? = null

    private val viewModel: DispatchViewModel by viewModels {
        DispatchViewModelFactory(
            MasterDataRepository(
                ApiClient.instance,
                AppDatabase.getInstance(applicationContext)
            )
        )
    }

    // -------------------------------------------------
    // ON CREATE
    // -------------------------------------------------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContentView(R.layout.activity_dispatch)

        sessionManager = SessionManager(this)

        initViews()
        setupList()
        setupSearch()
        setupClickListeners()
        observeHeaders()
        observeDelete()
        observeSync()
    }

    override fun onResume() {
        super.onResume()
        // e.g. coming back from Create Header -> show the new header
        animateNextSubmit = true
        viewModel.loadLocalHeaders()
    }

    override fun onDestroy() {
        super.onDestroy()
        loader.dismiss()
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

    // -------------------------------------------------
    // OBSERVE
    // -------------------------------------------------

    private fun observeHeaders() {

        lifecycleScope.launch {

            repeatOnLifecycle(Lifecycle.State.STARTED) {

                viewModel.localHeaders.collect { list ->
                    allHeaders = list
                    applyFilter(edtSearch.text.toString())
                }
            }
        }
    }


    private fun observeDelete() {

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {

                viewModel.deleteHeaderState.collect { state ->

                    when (state) {

                        is DeleteHeaderState.Idle -> {
                            // No action
                        }

                        is DeleteHeaderState.Loading -> {
                            loader.show("Deleting Shipment")
                        }

                        is DeleteHeaderState.Success -> {

                            loader.dismiss()

                            val shipmentNo = deletingShipmentNo

                            CompletionDialog(
                                activity = this@Dispatch,
                                title = "Shipment Deleted!",
                                message = state.message,
                                detail = shipmentNo,
                                buttonText = "Done",
                                status = CompletionStatus.SUCCESS
                            ).show()

                            deletingShipmentNo = null

                            viewModel.resetDeleteHeaderState()

                            // Refresh the list after successful deletion
                            viewModel.loadLocalHeaders()
                        }

                        is DeleteHeaderState.Error -> {

                            loader.dismiss()

                            CompletionDialog(
                                activity = this@Dispatch,
                                title = "Unable to Delete!",
                                message = state.message,
                                detail = deletingShipmentNo,
                                buttonText = "OK",
                                status = CompletionStatus.ERROR
                            ).show()

                            deletingShipmentNo = null

                            viewModel.resetDeleteHeaderState()
                        }
                    }
                }
            }
        }
    }


    // -------------------------------------------------
    // REFRESH FROM SERVER (after a header was created)
    // -------------------------------------------------

    private fun refreshHeadersFromServer() {

        val code = sessionManager.getOrganizationCode()

        if (code.isNullOrBlank()) {
            return
        }

        viewModel.syncDispatchHeaders(code)
    }

    private fun observeSync() {

        lifecycleScope.launch {

            repeatOnLifecycle(Lifecycle.State.STARTED) {

                viewModel.syncHeadersState.collect { state ->

                    when (state) {

                        is SyncHeadersState.Idle -> {
                        }

                        is SyncHeadersState.Loading -> {
                            loader.show("Dispatch Header Loading")
                        }

                        is SyncHeadersState.Success -> {
                            loader.dismiss()
                            viewModel.resetSyncHeadersState()
                            animateNextSubmit = true
                            viewModel.loadLocalHeaders()
                        }

                        is SyncHeadersState.Error -> {
                            loader.dismiss()
                            viewModel.resetSyncHeadersState()
                            // the new header is already saved locally, so the list is still correct
                            Toast.makeText(
                                this@Dispatch,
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
    // DELETE
    // -------------------------------------------------

    private fun confirmDelete(header: DispatchHeaderEntity) {

        DeleteConfirmDialog(
            activity = this,
            title = "Delete Shipment?",
            highlight = header.shipmentNo,
            message = "This shipment will be deleted.\nThis action cannot be undone."
        ) {
            deletingShipmentNo = header.shipmentNo
            viewModel.deleteDispatchHeader(header.shipmentNo)
        }.show()
    }

    // -------------------------------------------------
    // CLICKS
    // -------------------------------------------------

    private fun setupClickListeners() {

        btnBack.setOnClickListener {
            finish()
        }

        btnCreateHeader.setOnClickListener {
            createHeaderLauncher.launch(Intent(this@Dispatch, CreateHeaderDispatch::class.java))
        }

        btnProceed.setOnClickListener {
            onProceedClicked()
        }
    }

    private fun onProceedClicked() {

        val selected = adapter.getSelected()

        if (selected == null) {
            Toast.makeText(this, "Select any header", Toast.LENGTH_SHORT).show()
            return
        }

        val unit = if (selected.uom.equals("KG", ignoreCase = true)) "/Kg" else "/Truck"

        val freight = selected.frieghtCharges?.let {
            if (it % 1.0 == 0.0) it.toLong().toString() else it.toString()
        } ?: "-"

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

    private fun openDetails(header: DispatchHeaderEntity) {

        val intent = Intent(this@Dispatch, DispatchDetails::class.java).apply {
            putExtra(EXTRA_SHIPMENT_NO, header.shipmentNo)
            putExtra(EXTRA_TRUCK_NO, header.senderTruckNo.orEmpty())
        }

        startActivity(intent)
    }
}
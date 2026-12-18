package com.united.digitaldispatch.GTDispatch

import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.activity.viewModels
import android.content.Intent
import android.graphics.Color
import android.widget.Toast
import com.united.digitaldispatch.data.local.entity.GtdTransferDetailEntity
import com.united.digitaldispatch.utils.showInfoDetails
import com.united.digitaldispatch.Apiservice.network.ApiClient
import com.united.digitaldispatch.Apiservice.viewmodel.GtdViewModelFactory
import com.united.digitaldispatch.GTDispatch.Adaptor.GTGradeTransferHeaderAdapter
import com.united.digitaldispatch.GTDispatch.repository.GtdRepository
import com.united.digitaldispatch.GTDispatch.viewmodel.GtdViewModel
import com.united.digitaldispatch.R
import com.united.digitaldispatch.data.local.AppDatabase
import com.united.digitaldispatch.utils.SessionManager
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class GTGradeTransferView : AppCompatActivity() {

    private var batchNo = ""

    private val adapter = GTGradeTransferAdapter(
        onClick = { transfer ->
            openBale(transfer)
        },
        onLongClick = { transfer ->
            showTransferInfo(transfer)
        }
    )

    private val db by lazy {
        AppDatabase.getInstance(applicationContext)
    }

    private val viewModel: GtdViewModel by viewModels {
        GtdViewModelFactory(
            GtdRepository(
                ApiClient.instance,
                db,
                db.gtdDispatchDao(),
                db.gtdTransferDao(),
                db.stockDao(),
                db.itemMasterDao()
            )
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_gtgrade_transfer_view)

        batchNo = intent
            .getStringExtra(GtdDispatch.EXTRA_GT_REF_NO)
            .orEmpty()

        bindViews()
        setupLists()
        setHeaderData()
        setupBackButton()

        if (batchNo.isNotBlank()) {
            observeTransfers()
        }
    }

    private fun bindViews() {

        findViewById<TextView>(R.id.txt_no_data)
        findViewById<TextView>(R.id.txt_tot_count)
        findViewById<TextView>(R.id.txt_tot_bales)
        findViewById<TextView>(R.id.txt_total_quantity)

        findViewById<RecyclerView>(R.id.rv_header)
        findViewById<RecyclerView>(R.id.rv_item)
    }

    private fun setupLists() {

        findViewById<RecyclerView>(R.id.rv_header).apply {
            layoutManager = LinearLayoutManager(this@GTGradeTransferView)
            adapter = GTGradeTransferHeaderAdapter()
        }

        findViewById<RecyclerView>(R.id.rv_item).apply {
            layoutManager = LinearLayoutManager(this@GTGradeTransferView)
            adapter = this@GTGradeTransferView.adapter
        }
    }

    private fun setHeaderData() {

        findViewById<TextView>(R.id.txt_header_id).text = batchNo

        findViewById<TextView>(R.id.txt_title).text = "Grade Transfer"

        findViewById<TextView>(R.id.txt_org_code).text =
            SessionManager(this).getOrganizationCode().orEmpty()

        findViewById<TextView>(R.id.txt_date).text =
            SimpleDateFormat(
                "dd-MM-yyyy",
                Locale.getDefault()
            ).format(Date())
    }

    private fun openBale(transfer: GtdTransferDetailEntity) {

        lifecycleScope.launch {

            val transferHeader = db.gtdTransferDao()
                .getHeaderByBatchNo(batchNo)

            val shipmentNo = transferHeader?.shipmentRefNo

            if (shipmentNo.isNullOrBlank()) {
                Toast.makeText(
                    this@GTGradeTransferView,
                    "Related GT Dispatch shipment not found",
                    Toast.LENGTH_SHORT
                ).show()
                return@launch
            }

            val dispatchHeader = db.gtdDispatchDao()
                .getHeader(shipmentNo)

            if (dispatchHeader == null) {
                Toast.makeText(
                    this@GTGradeTransferView,
                    "GT Dispatch header not found. Please refresh.",
                    Toast.LENGTH_SHORT
                ).show()
                return@launch
            }

            val intent = Intent(
                this@GTGradeTransferView,
                GTDispatchDetails::class.java
            ).apply {
                putExtra(GtdDispatch.EXTRA_SHIPMENT_NO, shipmentNo)
                putExtra(GtdDispatch.EXTRA_GT_REF_NO, batchNo)
                putExtra(
                    GtdDispatch.EXTRA_TRUCK_NO,
                    dispatchHeader.senderTruckNo
                )
                putExtra(
                    GtdDispatch.EXTRA_WEIGHMENT_TYPE,
                    dispatchHeader.weighmentType
                )
                putExtra(
                    GTDispatchDetails.EXTRA_BALE_NO,
                    transfer.gpilBaleNumber
                )
            }

            startActivity(intent)
        }
    }

    private fun showTransferInfo(transfer: GtdTransferDetailEntity) {

        val statusColor = when (transfer.syncStatus) {
            GtdTransferDetailEntity.SYNC_SUCCESS ->
                Color.parseColor("#2E7D32")

            GtdTransferDetailEntity.SYNC_FAILED ->
                Color.parseColor("#C0392B")

            else ->
                Color.parseColor("#D9822B")
        }

        showInfoDetails(
            title = "Grade Transfer Details",
            headerLabel = "BATCH NO",
            headerValue = batchNo,
            rows = listOf(
                "Bale No" to transfer.gpilBaleNumber,
                "Issued Grade" to transfer.issuedGrade,
                "Classification Grade" to transfer.classificationGrade,
                "Marked Weight" to transfer.markedWt,
                "Weight Before" to transfer.weightBeforeClassify,
                "Weight After" to transfer.weightAfterClassify,
                "From Subinventory" to transfer.fromSubinventoryCode,
                "To Subinventory" to transfer.toSubinventoryCode,
                "Created By" to transfer.createdBy,
                "Created Date" to transfer.createdDate,
                "Sync Status" to transfer.syncStatus,
                "Server Message" to (transfer.serverMessage ?: "N/A"),
                "Attempt Count" to transfer.attemptCount.toString()
            ),
            highlight = mapOf("Sync Status" to statusColor)
        )
    }

    private fun setupBackButton() {
        findViewById<ImageView>(R.id.btn_back).setOnClickListener {
            finish()
        }
    }

    private fun observeTransfers() {

        // Transfers are filtered using batchNo.
        // Shipment details are not needed on this screen.
        viewModel.loadDetails("", batchNo)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {

                viewModel.transfers.collect { transfers ->
                    renderTransfers(transfers)
                }
            }
        }
    }

    private fun renderTransfers(
        transfers: List<com.united.digitaldispatch.data.local.entity.GtdTransferDetailEntity>
    ) {

        adapter.submitList(transfers)

        findViewById<TextView>(R.id.txt_no_data).visibility =
            if (transfers.isEmpty()) View.VISIBLE else View.GONE

        // Total distinct classification grades
        findViewById<TextView>(R.id.txt_tot_count).text =
            transfers.map { it.classificationGrade }
                .filter { it.isNotBlank() }
                .distinct()
                .size
                .toString()

        // Total bales
        findViewById<TextView>(R.id.txt_tot_bales).text =
            transfers.size.toString()

        // Total weight after classification
        val totalQuantity = transfers.sumOf {
            it.weightAfterClassify.toDoubleOrNull() ?: 0.0
        }

        findViewById<TextView>(R.id.txt_total_quantity).text =
            String.format(Locale.US, "%.2f", totalQuantity)
    }
}
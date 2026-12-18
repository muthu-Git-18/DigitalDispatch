package com.united.digitaldispatch.GTDispatch

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.RecyclerView
import com.united.digitaldispatch.Apiservice.network.ApiClient
import com.united.digitaldispatch.Apiservice.viewmodel.GtdViewModelFactory
import com.united.digitaldispatch.GTDispatch.adapter.GTDispatchViewAdapter
import com.united.digitaldispatch.GTDispatch.adapter.GTDispatchViewHeaderAdapter
import com.united.digitaldispatch.GTDispatch.repository.GtdRepository
import com.united.digitaldispatch.GTDispatch.viewmodel.GtdHeaderState
import com.united.digitaldispatch.GTDispatch.viewmodel.GtdViewModel
import com.united.digitaldispatch.R
import com.united.digitaldispatch.data.local.AppDatabase
import com.united.digitaldispatch.data.local.entity.GtdDispatchDetailEntity
import com.united.digitaldispatch.utils.SessionManager
import com.united.digitaldispatch.utils.showInfoDetails
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class GTDispatchView : AppCompatActivity() {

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

    private lateinit var txtTitle: TextView
    private lateinit var txtOrgCode: TextView
    private lateinit var txtDate: TextView
    private lateinit var txtHeaderId: TextView
    private lateinit var txtTotCount: TextView
    private lateinit var txtTotBales: TextView
    private lateinit var txtTotQuantity: TextView
    private lateinit var txtNoData: TextView

    private lateinit var rvHeader: RecyclerView
    private lateinit var rvItem: RecyclerView

    private lateinit var btnGtView: Button

    private val adapter = GTDispatchViewAdapter(
        onClick = { bale -> openBale(bale) },
        onLongClick = { bale -> showBaleInfo(bale) }
    )

    private var shipmentNo = ""
    private var batchNo = ""
    private var orgType = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_gtdispatch_view)

        shipmentNo =
            intent.getStringExtra(GtdDispatch.EXTRA_SHIPMENT_NO).orEmpty()

        batchNo =
            intent.getStringExtra(GtdDispatch.EXTRA_GT_REF_NO).orEmpty()

        orgType = SessionManager(this).getModuleType().orEmpty()

        bindViews()
        setContentData()
        setupLists()
        setupClicks()
        observeDetails()
    }

    private fun bindViews() {
        txtTitle = findViewById(R.id.txt_title)
        txtOrgCode = findViewById(R.id.txt_org_code)
        txtDate = findViewById(R.id.txt_date)
        txtHeaderId = findViewById(R.id.txt_header_id)

        txtTotCount = findViewById(R.id.txt_tot_count)
        txtTotBales = findViewById(R.id.txt_tot_bales)
        txtTotQuantity = findViewById(R.id.txt_total_quantity)
        txtNoData = findViewById(R.id.txt_no_data)

        rvHeader = findViewById(R.id.rv_header)
        rvItem = findViewById(R.id.rv_item)

        btnGtView = findViewById(R.id.gtbtn_view)
    }

    private fun setContentData() {
        txtTitle.text =
            if (orgType.isNotEmpty()) "GTD Dispatch ($orgType)"
            else "GTD Dispatch"

        txtOrgCode.text =
            SessionManager(this).getOrganizationCode().orEmpty()

        txtDate.text = SimpleDateFormat(
            "dd-MM-yyyy",
            Locale.getDefault()
        ).format(Date())

        txtHeaderId.text = shipmentNo
    }

    private fun setupLists() {
        val showDate = orgType == "TAP"

        adapter.showPurchaseDate = showDate

        rvHeader.adapter = GTDispatchViewHeaderAdapter(showDate)
        rvItem.adapter = adapter
    }

    private fun setupClicks() {

        findViewById<FrameLayout>(R.id.constraint_back_container)
            .setOnClickListener {
                finish()
            }

        btnGtView.setOnClickListener {
            startActivity(
                Intent(this, GTGradeTransferView::class.java)
                    .putExtra(GtdDispatch.EXTRA_GT_REF_NO, batchNo)
            )
        }
    }

    private fun observeDetails() {

        viewModel.loadDetails(shipmentNo, batchNo)
        viewModel.loadHeader(shipmentNo)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {

                launch {
                    viewModel.details.collect { details ->
                        render(details)
                    }
                }

                launch {
                    viewModel.header.collect { state ->
                        if (state is GtdHeaderState.Loaded) {
                            txtOrgCode.text =
                                state.header.senderOrgnCode
                        }
                    }
                }
            }
        }
    }

    private fun render(details: List<GtdDispatchDetailEntity>) {

        adapter.submitList(details)

        txtNoData.visibility =
            if (details.isEmpty()) View.VISIBLE else View.GONE

        txtTotBales.text = details.size.toString()

        txtTotCount.text = details
            .map { it.grade }
            .filter { it.isNotBlank() }
            .distinct()
            .size
            .toString()

        val quantity = details.sumOf {
            it.markedWeight.toDoubleOrNull() ?: 0.0
        }

        txtTotQuantity.text =
            String.format(Locale.US, "%.1f", quantity)
    }

    private fun openBale(bale: GtdDispatchDetailEntity) {

        setResult(
            RESULT_OK,
            Intent().putExtra(EXTRA_BALE_NO, bale.gpilBaleNumber)
        )

        finish()
    }

    private fun showBaleInfo(b: GtdDispatchDetailEntity) {

        val statusColor = when (b.syncStatus) {

            GtdDispatchDetailEntity.SYNC_SUCCESS ->
                Color.parseColor("#2E7D32")

            GtdDispatchDetailEntity.SYNC_FAILED ->
                Color.parseColor("#C0392B")

            else ->
                Color.parseColor("#D9822B")
        }

        showInfoDetails(
            title = "GTD Bale Details",
            headerLabel = "HEADER ID",
            headerValue = shipmentNo,
            rows = listOf(
                "Bale No" to b.gpilBaleNumber,
                "Marked Wt" to b.markedWeight,
                "Dispatch Wt" to b.dispatchWeight,
                "Grade" to b.grade,
                "Price" to b.price,
                "Device Id" to b.deviceId,
                "Sync Status" to b.syncStatus,
                "Server Message" to b.serverMessage.orEmpty()
            ),
            highlight = mapOf(
                "Sync Status" to statusColor
            )
        )
    }

    companion object {
        const val EXTRA_BALE_NO = "extra_bale_no"
    }
}

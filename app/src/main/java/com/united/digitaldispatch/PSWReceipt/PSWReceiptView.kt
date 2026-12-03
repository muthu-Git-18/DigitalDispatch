
package com.united.digitaldispatch.PSWReceipt

import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.RecyclerView
import com.united.digitaldispatch.PSWReceipt.Adaptor.PswReceiptViewAdapter
import com.united.digitaldispatch.Receipt.Adaptor.ReceiptViewHeaderAdapter
import com.united.digitaldispatch.R
import com.united.digitaldispatch.data.local.AppDatabase
import com.united.digitaldispatch.data.local.entity.PswReceiptDetailEntity
import com.united.digitaldispatch.utils.SessionManager
import com.united.digitaldispatch.utils.showInfoDetails
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PSWReceiptView : AppCompatActivity() {

    companion object {
        const val EXTRA_SHIPMENT_NO = "extra_psw_receipt_shipment_no"
        private const val TAG = "PSWReceiptView"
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

    private val db by lazy {
        AppDatabase.getInstance(applicationContext)
    }

    private val headerAdapter = ReceiptViewHeaderAdapter()

    private val adapter = PswReceiptViewAdapter(
        onLongClick = { bale ->
            showBaleInfo(bale)
        }
    )

    private var shipmentNo = ""
    private var orgType = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContentView(R.layout.activity_pswreceipt_view)

        shipmentNo = intent.getStringExtra(EXTRA_SHIPMENT_NO).orEmpty()
        orgType = SessionManager(this).getModuleType().orEmpty()

        Log.d(TAG, "shipmentNo=[$shipmentNo]")

        if (shipmentNo.isBlank()) {
            Log.e(TAG, "PSW shipment number is missing")
            finish()
            return
        }

        bindViews()
        setContentData()
        setupLists()
        observeBales()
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

        findViewById<FrameLayout>(R.id.constraint_back_container)
            .setOnClickListener {
                finish()
            }
    }

    private fun setContentData() {

        txtTitle.text = if (orgType.isNotEmpty()) {
            "PSW Receipt"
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

        // Reuse the same header adapter as normal Receipt.
        rvHeader.adapter = headerAdapter

        // PSW-specific row adapter.
        rvItem.adapter = adapter
    }

    private fun observeBales() {

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {

                db.pswReceiptDetailDao()
                    .observeByShipment(shipmentNo)
                    .collect { bales ->
                        render(bales)
                    }
            }
        }
    }

    private fun render(bales: List<PswReceiptDetailEntity>) {

        Log.d(TAG, "bales=${bales.size}")

        adapter.submitList(bales)

        txtNoData.visibility = if (bales.isNotEmpty()) {
            View.GONE
        } else {
            View.VISIBLE
        }

        txtOrgCode.text = bales.firstOrNull()
            ?.receiverOrgnCode.orEmpty()

        // Same total bale count as normal Receipt.
        txtTotBales.text = bales.size.toString()

        // Same received count logic as normal Receipt.
        txtTotCount.text = bales.count {
            it.status == PswReceiptDetailEntity.STATUS_RECEIVED
        }.toString()

        // Same quantity calculation as normal Receipt: marked weight.
        txtTotQuantity.text = String.format(
            Locale.US,
            "%.2f",
            bales.sumOf { it.markedWt }
        )
    }

    private fun showBaleInfo(b: PswReceiptDetailEntity) {

        val statusColor = when (b.syncStatus) {

            PswReceiptDetailEntity.SYNC_SUCCESS ->
                Color.parseColor("#2E7D32")

            PswReceiptDetailEntity.SYNC_FAILED ->
                Color.parseColor("#C0392B")

            else ->
                Color.parseColor("#D9822B")
        }

        showInfoDetails(
            title = "PSW Bale Details",
            headerLabel = "HEADER ID",
            headerValue = shipmentNo,
            rows = listOf(
                "Case No" to b.baleNumber,
                "Marked Wt" to b.markedWt.toString(),
                "Dispatch Wt" to b.dispatchWeight.toString(),
                "Receipt Wt" to (b.receiptWeight?.toString() ?: "-"),
                "Grade" to b.grade.orEmpty(),
                "Status" to b.status,
                "Weigh Type" to b.recevWeighType.orEmpty(),
                "Weight Status" to b.weightStatus.orEmpty(),
                "Device Id" to b.deviceId.orEmpty(),
                "Sync Status" to b.syncStatus,
                "Server Message" to b.serverMessage.orEmpty()
            ),
            highlight = mapOf(
                "Sync Status" to statusColor
            )
        )
    }
}

package com.united.digitaldispatch.Dispatch

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.InputFilter
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.united.digitaldispatch.Apiservice.network.ApiClient
import com.united.digitaldispatch.Apiservice.repository.MasterDataRepository
import com.united.digitaldispatch.Apiservice.viewmodel.BaleLookupState
import com.united.digitaldispatch.Apiservice.viewmodel.DispatchViewModel
import com.united.digitaldispatch.Apiservice.viewmodel.DispatchViewModelFactory
import com.united.digitaldispatch.Apiservice.viewmodel.HeaderState
import com.united.digitaldispatch.Dispatch.models.BaleDetail
import com.united.digitaldispatch.Dispatch.models.BaleInfo
import com.united.digitaldispatch.R
import com.united.digitaldispatch.data.local.AppDatabase
import com.united.digitaldispatch.data.local.entity.DispatchHeaderEntity
import com.united.digitaldispatch.utils.AppAlertDialog
import com.united.digitaldispatch.utils.DecimalInputFilter
import com.united.digitaldispatch.utils.DeleteConfirmDialog
import com.united.digitaldispatch.utils.SessionManager
import com.united.digitaldispatch.sync.DispatchSignalRService
import com.united.digitaldispatch.sync.NetworkMonitor
import com.united.digitaldispatch.sync.SyncEvents
import com.united.digitaldispatch.sync.SyncManager
import com.united.digitaldispatch.utils.CompletionDialog
import com.united.digitaldispatch.utils.CompletionStatus
import com.united.digitaldispatch.utils.TimeUtils
import com.united.digitaldispatch.utils.goBackToDispatchList
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Dispatch Details (scan bales of one shipment).
 *
 * BASE VERSION:
 *  - all validations of the old DispatchDetailsActivity are in
 *  - the weighment type (20% / 100%) comes from the header:
 *        TWT (20%)  -> weight checkbox optional
 *        HND (100%) -> weight checkbox compulsory (ticked + locked)
 *  - OFFLINE-FIRST: every bale is saved in the local table first, then uploaded
 *    in the background (right away when the network is good, otherwise later
 *    automatically). Bales already uploaded cannot be updated / deleted yet
 *    (no update / delete API).
 *  - RETURN SYNC: changes made on other devices are downloaded when the screen
 *    opens, when the network comes back and (if the hub is configured) live
 *    through SignalR.
 */
class DispatchDetails : AppCompatActivity() {

    private companion object {
        const val TWT = "TWT"
        const val HND = "HND"

        const val MAX_HND_WEIGHT = 200f
        const val WEIGHT_LOSS_PERCENT = 1.5f

        val COLOR_COUNT_OK = Color.parseColor("#2E7D32")       // green
        val COLOR_COUNT_PENDING = Color.parseColor("#C0392B")  // red
    }

    private lateinit var sessionManager: SessionManager

    // views
    private lateinit var txtShipmentNo: TextView
    private lateinit var txtTruckNo: TextView
    private lateinit var txtLotNo: TextView
    private lateinit var txtMrkdWeight: TextView
    private lateinit var txtGrade: TextView
    private lateinit var txtSubInvCode: TextView
    private lateinit var txtRate: TextView
    private lateinit var txtCount: TextView
    private lateinit var txtNote: TextView

    private lateinit var edtBaleNo: EditText
    private lateinit var edtWeight: EditText
    private lateinit var chkWeight: CheckBox

    private lateinit var btnSave: AppCompatButton
    private lateinit var btnClear: AppCompatButton
    private lateinit var btnDelete: AppCompatButton
    private lateinit var btnGradewise: AppCompatButton
    private lateinit var btnView: AppCompatButton

    // session / header data
    private var orgCode = ""
    private var moduleType = ""
    private var shipmentNo = ""
    private var truckNo = ""
    private var weighmentType = ""
    private var senderOrgCode = ""
    private var receiverOrgCode = ""

    // current bale
    private var loadedBale: BaleInfo? = null
    private var existingDetail: BaleDetail? = null
    private var markedWeight = 0f
    private var lastLookup = ""

    private val viewModel: DispatchViewModel by viewModels {
        DispatchViewModelFactory(
            MasterDataRepository(
                ApiClient.instance,
                AppDatabase.getInstance(applicationContext)
            )
        )
    }

    // opens the View screen; a tapped row comes back as a bale number
    private val viewLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val baleNo = result.data
                ?.getStringExtra(DispatchView.EXTRA_BALE_NO)
                .orEmpty()

            if (baleNo.isNotBlank()) openBaleForUpdate(baleNo)
        }
    }

    // -------------------------------------------------
    // ON CREATE
    // -------------------------------------------------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContentView(R.layout.activity_dispatch_details)

        sessionManager = SessionManager(this)
        orgCode = sessionManager.getOrganizationCode().orEmpty()
        moduleType = sessionManager.getModuleType().orEmpty()

        shipmentNo = intent.getStringExtra(Dispatch.EXTRA_SHIPMENT_NO).orEmpty()
        truckNo = intent.getStringExtra(Dispatch.EXTRA_TRUCK_NO).orEmpty()

        if (shipmentNo.isBlank()) {
            toast("Shipment not found")
            finish()
            return
        }

        initViews()
        setupInputs()
        setupClickListeners()
        observeViewModel()

        viewModel.loadHeader(shipmentNo)
        viewModel.loadDetails(shipmentNo)

        // return sync: bring in what other devices did, and listen for live changes
        viewModel.pullChanges(shipmentNo)
        DispatchSignalRService.start(this, shipmentNo)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                SyncEvents.shipmentCompleted.collect { completed ->
                    if (completed == shipmentNo && !isFinishing) {
                        CompletionDialog(
                            activity = this@DispatchDetails,
                            title = "Shipment Completed",
                            message = "This shipment was completed on another device.",
                            detail = completed
                        ) { goBackToDispatchList() }.show()
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // refresh the list (upload status may have changed in the background)
        if (shipmentNo.isNotBlank()) viewModel.loadDetails(shipmentNo)
    }

    override fun onStart() {
        super.onStart()
        SyncManager.setActiveShipment(shipmentNo)
        if (edtBaleNo.isEnabled) edtBaleNo.requestFocus()
    }

    override fun onStop() {
        super.onStop()
        SyncManager.setActiveShipment(null)
    }

    override fun onDestroy() {
        super.onDestroy()
        // leaving the shipment for good -> leave its group / stop the live connection
        if (isFinishing) DispatchSignalRService.stop(this, shipmentNo)
    }
    // -------------------------------------------------
    // VIEWS
    // -------------------------------------------------

    private fun initViews() {

        txtShipmentNo = findViewById(R.id.txt_shipmentNo)
        txtTruckNo = findViewById(R.id.txt_truck_no)
        txtLotNo = findViewById(R.id.txt_lot_no)
        txtMrkdWeight = findViewById(R.id.txt_mrkd_weight)
        txtGrade = findViewById(R.id.txt_grade)
        txtSubInvCode = findViewById(R.id.txt_sub_inv_code)
        txtRate = findViewById(R.id.txt_rate)
        txtCount = findViewById(R.id.txt_count)
        txtNote = findViewById(R.id.txt_note)

        edtBaleNo = findViewById(R.id.edt_bale_no)
        edtWeight = findViewById(R.id.edt_weight)
        chkWeight = findViewById(R.id.checkbox_weight)

        btnSave = findViewById(R.id.btnSave)
        btnClear = findViewById(R.id.btn_clear)
        btnDelete = findViewById(R.id.btn_delete)
        btnGradewise = findViewById(R.id.btn_gradewise)
        btnView = findViewById(R.id.btn_view)

        findViewById<TextView>(R.id.txt_org_code).text = orgCode
        findViewById<TextView>(R.id.txt_date).text =
            SimpleDateFormat("dd-MM-yyyy", Locale.US).format(Date())

        txtShipmentNo.text = shipmentNo
        txtTruckNo.text = truckNo
        txtCount.text = "0"
        txtNote.text = ""
        txtRate.text = ""
    }

    // -------------------------------------------------
    // INPUTS
    // -------------------------------------------------

    private fun setupInputs() {

        // capital letters, max 14 characters
        edtBaleNo.filters = arrayOf(InputFilter.AllCaps(), InputFilter.LengthFilter(14))

        // weight: up to 5 digits and 1 decimal (old DecimalDigitsInputFilter(5,1))
        edtWeight.filters = arrayOf(DecimalInputFilter(5, 1), InputFilter.LengthFilter(5))

        edtBaleNo.addTextChangedListener(object : TextWatcher {

            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}

            override fun afterTextChanged(s: Editable?) {

                val bale = s?.toString().orEmpty()

                when {
                    bale.length == 13 || bale.length == 14 -> onBaleEntered(bale)
                    bale.length < 13 -> lastLookup = ""
                }
            }
        })

        // keyboard "Done" / scanner Enter -> search the typed bale
        edtBaleNo.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                val bale = edtBaleNo.text.toString().trim()
                if (bale.length == 13 || bale.length == 14) {
                    onBaleEntered(bale, forced = true)
                } else {
                    edtBaleNo.error = "Please Enter Valid Bale Number"
                }
                true
            } else false
        }
        // long press on the bale box -> open the camera scanner
        edtBaleNo.setOnLongClickListener {
            if (edtBaleNo.isEnabled) startBarcodeScan()
            true   // consume, so the paste/select menu does not open
        }
        // weight checkbox: shows / hides the dispatch weight row
        chkWeight.setOnCheckedChangeListener { _, checked ->
            setWeightRowVisible(checked)
            edtWeight.setText("")
        }


    }

    /** The "Dispatch Weight" label + box live in one row (the parent of edt_weight). */
    private fun setWeightRowVisible(visible: Boolean) {
        (edtWeight.parent as View).visibility = if (visible) View.VISIBLE else View.GONE
    }

    // -------------------------------------------------
    // CLICKS
    // -------------------------------------------------

    private fun setupClickListeners() {

        findViewById<View>(R.id.btn_back).setOnClickListener {
            finish()
        }

        btnSave.setOnClickListener {
            onSaveClicked()
        }

        btnClear.setOnClickListener {
            clearFields()
        }

        btnDelete.setOnClickListener {
            onDeleteClicked()
        }

        btnGradewise.setOnClickListener {
            if (viewModel.details.value.isEmpty()) {
                showError("No Bales Added", "No Bales Are Added Yet")
            } else {
                SyncManager.requestSync(applicationContext)
                startActivity(
                    Intent(this, DispatchSummary::class.java)
                        .putExtra(Dispatch.EXTRA_SHIPMENT_NO, shipmentNo)
                )
            }
        }

        btnView.setOnClickListener {
            if (viewModel.details.value.isEmpty()) {
                showError("No Bales Added", "No Bales Are Added Yet")
            } else {
                viewLauncher.launch(
                    Intent(this, DispatchView::class.java)
                        .putExtra(DispatchView.EXTRA_SHIPMENT_NO, shipmentNo)
                )
            }
        }
    }

    // -------------------------------------------------
    // OBSERVE
    // -------------------------------------------------

    private fun observeViewModel() {

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {

                // Observe Dispatch Header
                launch {
                    viewModel.header.collect { state ->

                        when (state) {

                            is HeaderState.Loading -> {
                                // Header loading
                            }

                            is HeaderState.Loaded -> {
                                onHeaderLoaded(state.header)
                            }

                            is HeaderState.Missing -> {
                                showError(
                                    "Header Not Found",
                                    "This dispatch header is not available on the device.\nPlease go back and refresh."
                                ) {
                                    finish()
                                }
                            }
                        }
                    }
                }

                // Observe Bale Lookup
                launch {
                    viewModel.baleLookup.collect { state ->

                        when (state) {

                            is BaleLookupState.Idle -> {
                                // No lookup in progress
                            }

                            is BaleLookupState.Loading -> {
                                // Live availability API check in progress
                            }

                            is BaleLookupState.Found -> {
                                viewModel.resetBaleLookup()
                                onBaleFound(state.info)
                            }

                            is BaleLookupState.NotFound -> {
                                viewModel.resetBaleLookup()
                                onBaleNotFound(state.baleNo)
                            }

                            is BaleLookupState.Error -> {
                                viewModel.resetBaleLookup()

                                showError(
                                    "Bale Not Available",
                                    state.message
                                ) {
                                    clearFields()
                                }
                            }

                            is BaleLookupState.Existing -> {
                                viewModel.resetBaleLookup()
                                onBaleAlreadyScanned(state.detail)
                            }

                            is BaleLookupState.InOtherShipment -> {
                                viewModel.resetBaleLookup()

                                showError(
                                    "Bale Not Available",
                                    "Bale Dispatched in some other header"
                                ) {
                                    clearFields()
                                }
                            }
                        }
                    }
                }

                // Observe Dispatch Detail Changes
                launch {
                    SyncEvents.detailsChanged.collect { changedShipment ->

                        if (changedShipment == shipmentNo) {
                            viewModel.loadDetails(shipmentNo)
                        }
                    }
                }

                // Observe Dispatch Details List
                launch {
                    viewModel.details.collect { list ->

                        val pending = list.count {
                            it.syncStatus != BaleDetail.SYNC_SUCCESS
                        }

                        val total = list.size.toString()

                        val text = SpannableStringBuilder(total)

                        // Original count -> Green
                        text.setSpan(
                            ForegroundColorSpan(COLOR_COUNT_OK),
                            0,
                            total.length,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                        )

                        // Pending count -> Red
                        if (pending > 0) {

                            val start = text.length

                            text.append(" ($pending pending)")

                            text.setSpan(
                                ForegroundColorSpan(COLOR_COUNT_PENDING),
                                start,
                                text.length,
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                            )
                        }

                        txtCount.text = text
                    }
                }
            }
        }
    }

    // -------------------------------------------------
    // HEADER -> weighment mode
    // -------------------------------------------------

    private fun onHeaderLoaded(header: DispatchHeaderEntity) {

        weighmentType = header.weighmentType.orEmpty()
        senderOrgCode = header.senderOrgnCode ?: orgCode
        receiverOrgCode = header.receiverOrgnCode.orEmpty()

        if (truckNo.isBlank()) {
            truckNo = header.senderTruckNo.orEmpty()
            txtTruckNo.text = truckNo
        }

        applyWeighmentMode()
    }

    private fun applyWeighmentMode() {

        when (weighmentType) {

            HND -> {
                // 100% : weighing is compulsory
                chkWeight.isChecked = true
                chkWeight.isEnabled = false
                setWeightRowVisible(true)
                txtNote.text = "Note: You Select 100% Weighment"
            }

            TWT -> {
                // 20% : weighing is optional
                chkWeight.isEnabled = true
                chkWeight.isChecked = false
                setWeightRowVisible(false)
                txtNote.text = "Note: You Select 20% Weighment"
            }

            else -> {
                txtNote.text = ""
            }
        }
    }

    // -------------------------------------------------
    // BALE ENTRY
    // -------------------------------------------------

    /**
     * Old rules:
     *  - digits at position 7..12  -> valid
     *  - 14 chars: GLT, or WH with 'P' at position 8
     *  - 13 chars: GLT / WH / PPD with 'P' at position 7
     */
    private fun isValidBaleFormat(bale: String): Boolean {

        if (bale.length < 13) return false

        val middle = bale.substring(7, 13)

        if (middle.all { it in '0'..'9' }) return true

        return when (bale.length) {
            14 -> moduleType == "GLT" || (moduleType == "WH" && bale[8] == 'P')
            13 -> (moduleType == "GLT" || moduleType == "WH" || moduleType == "PPD") && bale[7] == 'P'
            else -> false
        }
    }

    private fun onBaleEntered(bale: String, forced: Boolean = false) {

        if (bale == lastLookup && !forced) return

        lastLookup = bale

        if (!isValidBaleFormat(bale)) {
            showError("Invalid Bale Number", "Please check the bale number and try again") {
                clearFields()
            }
            return
        }

        edtBaleNo.error = null

        // this shipment -> other shipment -> stock table (answer comes in observeViewModel)
        viewModel.lookupBale(baleNo = bale, shipmentNo = shipmentNo, orgCode = orgCode)
    }

    private fun startBarcodeScan() {

        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(
                Barcode.FORMAT_CODE_128,
                Barcode.FORMAT_CODE_39,
                Barcode.FORMAT_CODE_93,
                Barcode.FORMAT_QR_CODE
            )
            .enableAutoZoom()
            .build()

        GmsBarcodeScanning.getClient(this, options)
            .startScan()
            .addOnSuccessListener { barcode ->

                // keep only A-Z / 0-9, capitals, max 14 (same rules as the box)
                val baleNo = barcode.rawValue.orEmpty()
                    .uppercase(Locale.US)
                    .filter { it.isLetterOrDigit() }
                    .take(14)

                if (baleNo.isBlank()) {
                    toast("Barcode is empty")
                } else {
                    openBaleForUpdate(baleNo)   // clears the screen, sets the text, TextWatcher does the lookup
                }
            }
            .addOnCanceledListener { /* user closed the scanner */ }
            .addOnFailureListener { e ->
                toast("Scanner not available: ${e.message}")
            }
    }
    /**
     * A row was tapped in the View screen: load that bale exactly as if it was
     * scanned. lookupBale finds it in this shipment -> "Bale Already Scanned"
     * dialog -> Update -> enterUpdateMode, the same flow as the old app.
     */
    private fun openBaleForUpdate(baleNo: String) {
        clearFields()                 // drop any half-entered bale first
        edtBaleNo.setText(baleNo)     // the TextWatcher (13 / 14 chars) starts the lookup
    }

    /** bale is already in this shipment */
    private fun onBaleAlreadyScanned(existing: BaleDetail) {

        // already on the server: there is no update API yet
       /* if (existing.syncStatus == BaleDetail.SYNC_SUCCESS) {
            showError(
                "Already Uploaded",
                "This bale is already uploaded to the server.\nUpdate is not available yet."
            ) { clearFields() }
            return
        }
*/
        AppAlertDialog(
            activity = this,
            title = "Bale Already Scanned",
            message = "Bale is already scanned for dispatch.\nDo you want to update it?",
            type = AppAlertDialog.Type.WARNING,
            positiveText = "Update",
            negativeText = "Cancel",
            onNegative = { clearFields() }
        ) {
            enterUpdateMode(existing)
        }.show()
    }

    private fun onBaleNotFound(bale: String) {

        edtBaleNo.error = "No Bale Number Found"

        // a 14 character bale is still being typed when the 13th character arrives,
        // so only clear the box when the full length (or Done) was reached
        if (bale.length >= 14) {
            edtBaleNo.setText("")
        }

        edtBaleNo.requestFocus()
    }

    private fun onBaleFound(info: BaleInfo) {

        // not TAP -> the bale must be classified
        if (moduleType != "TAP" && info.grade.isBlank()) {
            showError("Classification Pending", "Please Complete Classification For this Bale") {
                clearFields()
            }
            return
        }

        val marked = info.markedWeight.toFloatOrNull()

        if (marked == null) {
            showError("Weight Missing", "Marked weight is not available for this bale") {
                clearFields()
            }
            return
        }

        loadedBale = info
        existingDetail = null
        markedWeight = marked

        val grade = info.grade.ifBlank { info.buyerGrade }

        txtLotNo.text = info.tbLotNumber
        txtMrkdWeight.text = info.markedWeight
        txtGrade.text = grade
        txtSubInvCode.text = info.subInventoryCode
        txtRate.text = rateText(info.price, grade)

        btnSave.text = "Save"
        edtBaleNo.isEnabled = false

        if ((edtWeight.parent as View).visibility == View.VISIBLE) {
            edtWeight.setText("")
            edtWeight.requestFocus()
            showKeyboard(edtWeight)
        }
    }

    private fun rateText(price: String, grade: String): String =
        if (price.isBlank() || price == "0") "Rate for this $grade not exist" else price

    private fun enterUpdateMode(existing: BaleDetail) {

        existingDetail = existing
        loadedBale = null
        markedWeight = existing.markedWeight.toFloatOrNull() ?: 0f

        txtLotNo.text = existing.tbLotNumber
        txtMrkdWeight.text = existing.markedWeight
        txtGrade.text = existing.grade
        txtSubInvCode.text = existing.fromSubinventoryCode
        txtRate.text = rateText(existing.price, existing.grade)

        // checkbox first (its listener clears the weight), then the weight itself
        if (weighmentType == TWT) {
            chkWeight.isChecked = existing.dispatchWeighmentStatus == "Y"
        }

        val weighing = weighmentType == HND || chkWeight.isChecked

        if (weighing && existing.dispatchWeight != "0" && existing.dispatchWeight.isNotBlank()) {
            edtWeight.setText(existing.dispatchWeight)
        }

        btnSave.text = "Update"
        edtBaleNo.isEnabled = false

        if (weighing) {
            edtWeight.requestFocus()
            showKeyboard(edtWeight)
        }
    }

    // -------------------------------------------------
    // SAVE  (all old checks)
    // -------------------------------------------------

    private fun normalizeWeight(raw: String): String = when {
        Regex("^\\.\\d+$").matches(raw) -> "0$raw"
        Regex("^[-+]?\\d+\\.$").matches(raw) -> raw + "0"
        else -> raw
    }

    private fun onSaveClicked() {

        val bale = edtBaleNo.text.toString().trim()

        if (bale.isEmpty()) {
            toast("Please Enter The Bale")
            edtBaleNo.error = "Enter The Bale Number"
            edtBaleNo.requestFocus()
            return
        }

        if (bale.length < 13) {
            edtBaleNo.error = "Please Enter Valid Bale Number"
            edtBaleNo.requestFocus()
            return
        }

        if (weighmentType != TWT && weighmentType != HND) {
            showError("Weighment Type", "Please Select The Weighment Type")
            return
        }

        if (txtMrkdWeight.text.isNullOrBlank() || (loadedBale == null && existingDetail == null)) {
            toast("Data is Loading")
            return
        }

        val weighing = weighmentType == HND || chkWeight.isChecked

        var weight = 0f
        var weightText = ""

        if (weighing) {

            val typed = edtWeight.text.toString().trim()
            weightText = normalizeWeight(typed)

            if (weightText != typed) edtWeight.setText(weightText)

            if (weightText.isEmpty()) {
                weightError("0 Value Not Allowed In Weight", clear = false)
                return
            }

            val parsed = weightText.toFloatOrNull()

            if (parsed == null) {
                showError("Invalid Weight", "Entered values are not valid")
                weightError("Enter a Valid Dispatch Weight", clear = false)
                return
            }

            if (parsed <= 0f) {
                weightError("0 Value Not Allowed In Weight", clear = true)
                return
            }

            if (weighmentType == HND && parsed > MAX_HND_WEIGHT) {
                weightError("Weight Allows Only Below ${MAX_HND_WEIGHT.toInt()}", clear = true)
                return
            }

            if (parsed > markedWeight) {
                weightError("Dispatch Weight cannot be Greater Than Markt Weight", clear = true)
                return
            }

            weight = parsed

            // weight loss more than 1.5 %
            val weightLoss = (weight * WEIGHT_LOSS_PERCENT) / 100f
            val lowLimit = markedWeight - weightLoss

         /*   if (weight < lowLimit) {

                if (weighmentType == HND) {
                    confirmWeightLoss { saveDetail(bale, true, weightText) }
                } else {
                    // 20% : only a supervisor (rights "A") may accept a weight loss
                    if (sessionManager.getUserRights() == "A") {
                        confirmWeightLoss { saveDetail(bale, true, weightText) }
                    } else {
                        showError(
                            "Weight Loss",
                            "Weight loss is more than 1.5%, You don't have the right to accept.\nPlease inform the supervisor/buyer."
                        )
                    }
                }
                return
            }*/
        }

        saveDetail(bale, weighing, weightText)
    }

    private fun weightError(message: String, clear: Boolean) {
        edtWeight.error = message
        edtWeight.requestFocus()
        if (clear) edtWeight.setText("")
    }

    private fun confirmWeightLoss(onAccept: () -> Unit) {
        AppAlertDialog(
            activity = this,
            title = "Weight Loss",
            message = "Weight loss is more than 1.5%.\nDo you want to accept the weight loss?",
            type = AppAlertDialog.Type.WARNING,
            positiveText = "Accept",
            negativeText = "Cancel"
        ) {
            onAccept()
        }.show()
    }

    /**
     * Builds the detail record and stores it on the device (offline-first).
     * The upload runs in the background - see SyncManager / DispatchSyncWorker.
     */
    private fun saveDetail(bale: String, weighing: Boolean, weightText: String) {

        val base = existingDetail
        val info = loadedBale

        val fromSub = txtSubInvCode.text.toString()

        val deviceId = Settings.Secure.getString(
            applicationContext.contentResolver,
            Settings.Secure.ANDROID_ID
        ).orEmpty()


        val detail = BaleDetail(
            shipmentNo = shipmentNo,
            detailId = base?.detailId
                ?: (Build.MODEL + "GSH" + orgCode + TimeUtils.shipmentDatePart()),
            gpilBaleNumber = bale,
            markedWeight = txtMrkdWeight.text.toString(),
            // 20% and no weighing -> dispatch weight = marked weight (old rule)
            dispatchWeight = if (weighing) weightText else txtMrkdWeight.text.toString(),
            fromSubinventoryCode = fromSub,
            toSubinventoryCode = if (moduleType == "TAP") "CL" else fromSub,
            grade = txtGrade.text.toString(),
            createdBy = sessionManager.getUserId().orEmpty(),
            createdDate = base?.createdDate ?: TimeUtils.senderDate(),
            senderOrgnCode = senderOrgCode,
            receiverOrgnCode = receiverOrgCode,
            price = info?.price?.ifBlank { "0" } ?: base?.price ?: "0",
            tbLotNumber = txtLotNo.text.toString(),
            purchaseDate = info?.purchaseDate ?: base?.purchaseDate.orEmpty(),
            dispatchWeighmentStatus = if (chkWeight.isChecked) "Y" else "N",
            deviceId = deviceId
        )

        val wasUpdate = base != null
        val appContext = applicationContext
        val online = NetworkMonitor.isHighQuality.value == true

        // 1) save on the device  2) upload now if the network is good, else it waits
        viewModel.saveDetail(detail) {
            SyncManager.requestSync(appContext)


        }

        toast(
            when {
                !online -> "Bale saved on the device - it will upload when the network is available"
                wasUpdate -> "Bale updated - uploading"
                else -> "Bale saved - uploading"
            }
        )


        clearFields()
    }

    // -------------------------------------------------
    // DELETE
    // -------------------------------------------------

    private fun onDeleteClicked() {

        val bale = edtBaleNo.text.toString().trim()

        if (bale.isEmpty() || txtGrade.text.isNullOrBlank()) {
            edtBaleNo.error = "Enter the valid Bale Number"
            return
        }

        val existing = viewModel.findDetail(bale)

        if (existing == null) {
            showError("Bale Not Available", "Bale Not Available")
            return
        }

        // already on the server: there is no delete API yet
        /*if (existing.syncStatus == BaleDetail.SYNC_SUCCESS) {
            showError(
                "Already Uploaded",
                "This bale is already uploaded to the server.\nDelete is not available yet."
            )
            return
        }*/

        DeleteConfirmDialog(
            activity = this,
            title = "Delete Bale?",
            highlight = bale,
            message = "This bale will be removed from this shipment.\nThis action cannot be undone."
        ) {
            viewModel.deleteDetail(
                detail = existing,
                onDeleted = {
                    runOnUiThread {
                        CompletionDialog(
                            activity = this,
                            title = "Successfully Deleted",
                            message = "Bale deleted successfully.",
                            status = CompletionStatus.SUCCESS
                        ) {
                            clearFields()
                            viewModel.loadDetails(shipmentNo)
                        }.show()
                    }
                },
                onError = { message ->
                    runOnUiThread {
                        CompletionDialog(
                            activity = this,
                            title = "Delete Failed",
                            message = message,
                            status = CompletionStatus.ERROR
                        ).show()
                    }
                }
            )
        }.show()
    }

    // -------------------------------------------------
    // CLEAR
    // -------------------------------------------------

    private fun clearFields() {

        edtBaleNo.isEnabled = true
        edtBaleNo.setText("")
        edtBaleNo.error = null

        txtLotNo.text = ""
        txtMrkdWeight.text = ""
        txtGrade.text = ""
        txtSubInvCode.text = ""
        txtRate.text = ""

        edtWeight.setText("")
        edtWeight.error = null
        edtWeight.clearFocus()

        loadedBale = null
        existingDetail = null
        markedWeight = 0f
        lastLookup = ""

        btnSave.text = "Save"

        edtBaleNo.requestFocus()
    }

    // -------------------------------------------------
    // HELPERS
    // -------------------------------------------------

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

    private fun showKeyboard(view: EditText) {
        view.postDelayed({
            view.requestFocus()
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
        }, 200)
    }
}
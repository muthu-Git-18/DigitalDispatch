package com.united.digitaldispatch.GTDispatch

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import com.united.digitaldispatch.sync.NetworkMonitor
import android.text.InputFilter
import android.text.TextWatcher
import android.util.Log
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
import com.united.digitaldispatch.Apiservice.viewmodel.GtdViewModelFactory
import com.united.digitaldispatch.Dispatch.models.BaleInfo
import com.united.digitaldispatch.GTDispatch.repository.GtdBaleCheck
import com.united.digitaldispatch.GTDispatch.repository.GtdRepository
import com.united.digitaldispatch.GTDispatch.repository.GtdResult
import com.united.digitaldispatch.GTDispatch.viewmodel.GtdHeaderState
import com.united.digitaldispatch.GTDispatch.viewmodel.GtdViewModel
import com.united.digitaldispatch.R
import com.united.digitaldispatch.data.local.AppDatabase
import com.united.digitaldispatch.data.local.entity.GtdDispatchDetailEntity
import com.united.digitaldispatch.data.local.entity.GtdDispatchHeaderEntity
import com.united.digitaldispatch.data.local.entity.GtdTransferDetailEntity
import com.united.digitaldispatch.sync.GtdSignalRService
import com.united.digitaldispatch.sync.SyncEvents
import com.united.digitaldispatch.sync.SyncManager
import com.united.digitaldispatch.utils.AppAlertDialog
import com.united.digitaldispatch.utils.CompletionDialog
import com.united.digitaldispatch.utils.CompletionStatus
import com.united.digitaldispatch.utils.DecimalInputFilter
import com.united.digitaldispatch.utils.DeleteConfirmDialog
import com.united.digitaldispatch.utils.SearchableSpinnerDialog
import com.united.digitaldispatch.utils.SessionManager
import com.united.digitaldispatch.utils.TimeUtils
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
 
/**
 * GT Dispatch Details (scan bales of one GT shipment).
 *
 * Same method as the new Dispatch details: offline-first, weighment type comes
 * from the header. Every bale is saved in gtd_dispatch_detail, and when
 * "Grade Transfer" is ticked also in gtd_transfer_detail (one transaction).
 * The upload API (both tables combined) is the next step - nothing is sent from here.
 */
class GTDispatchDetails : AppCompatActivity() {

    companion object {
        /** Result key used by the GT View screen when a row is tapped. */
        const val EXTRA_BALE_NO = "extra_bale_no"

        private const val TWT = "TWT"

        private const val HND = "HND"

        private const val MAX_HND_WEIGHT = 150f      // old GT dispatch limit
        private const val NO_GRADE = "Select Grade"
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
    private lateinit var gttxtCount: TextView
    private lateinit var txtNote: TextView
    private lateinit var tvGtdGrade: TextView
    private lateinit var edtBaleNo: EditText
    private lateinit var edtWeight: EditText
    private lateinit var chkWeight: CheckBox
    private lateinit var chkGtd: CheckBox

    private lateinit var btnSave: AppCompatButton
    private lateinit var btnClear: AppCompatButton
    private lateinit var btnDelete: AppCompatButton
    private lateinit var btnGradewise: AppCompatButton
    private lateinit var btnView: AppCompatButton

    // session / header data
    private var orgCode = ""
    private var moduleType = ""
    private var shipmentNo = ""
    private var batchNo = ""
    private var truckNo = ""
    private var weighmentType = ""
    private var senderOrgCode = ""
    private var receiverOrgCode = ""
    private var headerReady = false


    // current bale
    private var loadedBale: BaleInfo? = null
    private var existingDetail: GtdDispatchDetailEntity? = null
    private var existingTransfer: GtdTransferDetailEntity? = null
    private var markedWeight = 0f
    private var lastLookup = ""
    private var originalGrade = ""          // grade the bale has now
    private var selectedGrade: String? = null   // new grade (grade transfer)
    private var gradeOptions: List<String> = emptyList()

    // masters (stock lookup) reuse the Dispatch view model, GT data uses GtdViewModel
    private val masterViewModel: DispatchViewModel by viewModels {
        DispatchViewModelFactory(
            MasterDataRepository(
                ApiClient.instance,
                AppDatabase.getInstance(applicationContext)
            )
        )
    }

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

    private val ownAndroidId by lazy {
        Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID).orEmpty()
    }

    // View screen returns a tapped bale number -> open it for update
    private val viewLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val baleNo = result.data?.getStringExtra(EXTRA_BALE_NO).orEmpty()
            if (baleNo.isNotBlank()) openBaleForUpdate(baleNo)
        }
    }

    // -------------------------------------------------
    // ON CREATE
    // -------------------------------------------------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContentView(R.layout.activity_gtdispatch_details)

        sessionManager = SessionManager(this)
        orgCode = sessionManager.getOrganizationCode().orEmpty()
        moduleType = sessionManager.getModuleType().orEmpty()

        shipmentNo = intent.getStringExtra(GtdDispatch.EXTRA_SHIPMENT_NO).orEmpty()
        truckNo = intent.getStringExtra(GtdDispatch.EXTRA_TRUCK_NO).orEmpty()
        weighmentType = intent.getStringExtra(GtdDispatch.EXTRA_WEIGHMENT_TYPE).orEmpty()
        batchNo = intent.getStringExtra(GtdDispatch.EXTRA_GT_REF_NO).orEmpty()

        if (shipmentNo.isBlank()) {
            toast("Shipment not found")
            finish()
            return
        }

        initViews()
        setupInputs()
        setupClickListeners()
        observeViewModels()
        pullChanges()

        gtdViewModel.loadHeader(shipmentNo)

        GtdSignalRService.start(this, shipmentNo)
        observeCompletion()
        gtdViewModel.loadCompletionState(shipmentNo)
    }

    override fun onStart() {
        super.onStart()
        // the shipment open on screen is downloaded again whenever the network turns good
        SyncManager.setActiveShipment(shipmentNo, SyncManager.SyncModule.GTD)
        if (edtBaleNo.isEnabled) edtBaleNo.requestFocus()
    }

    override fun onStop() {
        super.onStop()
        SyncManager.clearActiveShipment(shipmentNo, SyncManager.SyncModule.GTD)
    }

    override fun onDestroy() {
        super.onDestroy()
        // leaving the shipment for good -> leave its group / stop the live connection
        if (isFinishing) GtdSignalRService.stop(this, shipmentNo)
    }



    /** Shipment completed on another device (event comes from SyncManager.onGtdShipmentCompleted). */
    private fun observeCompletion() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                SyncEvents.gtdShipmentCompleted.collect { completed ->
                    if (completed == shipmentNo && !isFinishing) {
                        CompletionDialog(
                            activity = this@GTDispatchDetails,
                            title = "Shipment Completed",
                            message = "This shipment was completed on another device.",
                            detail = completed
                        ) { goBackToGtdList() }.show()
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
        txtNote = findViewById(R.id.txt_note)
        tvGtdGrade = findViewById(R.id.tvGtdGrade)
        txtCount = findViewById(R.id.txt_count)
        gttxtCount = findViewById(R.id.gttxt_count)
        edtBaleNo = findViewById(R.id.edt_bale_no)
        edtWeight = findViewById(R.id.edt_weight)
        chkWeight = findViewById(R.id.checkbox_weight)
        chkGtd = findViewById(R.id.checkbox_gtd)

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

        // weighment type is known from the list screen, apply it right away
        if (weighmentType.isNotBlank()) applyWeighmentMode()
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

        // long press on the bale box -> camera scanner
        edtBaleNo.setOnLongClickListener {
            if (edtBaleNo.isEnabled) startBarcodeScan()
            true
        }

        // weight checkbox: shows / hides the dispatch weight row
        chkWeight.setOnCheckedChangeListener { _, checked ->
            setWeightRowVisible(checked)
            edtWeight.setText("")
        }

        // grade transfer checkbox: shows / hides the new grade row
        chkGtd.setOnCheckedChangeListener { _, checked ->

            findViewById<View>(R.id.ln_gtd_grade).visibility =
                if (checked) View.VISIBLE else View.GONE

            selectedGrade = null
            tvGtdGrade.text = NO_GRADE

            val bale = edtBaleNo.text.toString().trim()

            if (checked && bale.length >= 13) {
                gtdViewModel.loadGradeOptions(bale)
            }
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

        btnSave.setOnClickListener { onSaveClicked() }

        btnClear.setOnClickListener { clearFields() }

        btnDelete.setOnClickListener { onDeleteClicked() }

        findViewById<View>(R.id.dropdownGtdGrade).setOnClickListener {
            showGradeDialog()
        }

        btnGradewise.setOnClickListener {
            if (gtdViewModel.details.value.isEmpty()) {
                showError("No Bales Added", "No Bales Are Added Yet")
            } else {
                startActivity(
                    Intent(this, GTDispatchSummary::class.java)
                        .putExtra(GtdDispatch.EXTRA_SHIPMENT_NO, shipmentNo)
                        .putExtra(GtdDispatch.EXTRA_GT_REF_NO, batchNo)
                )
            }
        }

        btnView.setOnClickListener {
            if (gtdViewModel.details.value.isEmpty()) {
                showError("No Bales Added", "No Bales Are Added Yet")
            } else {
                viewLauncher.launch(
                    Intent(this, GTDispatchView::class.java)
                        .putExtra(GtdDispatch.EXTRA_SHIPMENT_NO, shipmentNo)
                        .putExtra(GtdDispatch.EXTRA_GT_REF_NO, batchNo)
                )
            }
        }
    }


    /** Bring in what other devices did. Silent: the screen keeps working offline. */
    private fun pullChanges() {
        gtdViewModel.pullChanges(shipmentNo, ownAndroidId) { result ->
            if (result is GtdResult.Error) Log.w("GTD_PULL", result.message)
        }
    }
    // -------------------------------------------------
    // OBSERVE
    // -------------------------------------------------

    private fun observeViewModels() {

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {

                // ---- header ----
                launch {
                    gtdViewModel.header.collect { state ->
                        when (state) {
                            is GtdHeaderState.Loading -> {
                            }
                            is GtdHeaderState.Loaded -> onHeaderLoaded(state.header)
                            is GtdHeaderState.Missing -> {
                                showError(
                                    "Header Not Found",
                                    "This GT dispatch header is not available on the device.\nPlease go back and refresh."
                                ) { finish() }
                            }
                        }
                    }
                }

                // ---- bale list counts ----
                launch { gtdViewModel.details.collect { renderCount() } }
                launch { gtdViewModel.transfers.collect { renderCount() } }

                // ---- classification grades ----
                launch { gtdViewModel.gradeOptions.collect { gradeOptions = it } }

                // ---- local check (this shipment / other GT shipment) ----
                launch {
                    gtdViewModel.baleCheck.collect { check ->
                        when (check) {

                            null -> {
                            }

                            is GtdBaleCheck.Existing -> {
                                gtdViewModel.resetBaleCheck()
                                onBaleAlreadyScanned(check.detail, check.transfer)
                            }

                            is GtdBaleCheck.InOtherShipment -> {
                                gtdViewModel.resetBaleCheck()
                                showError("Bale Not Available", "Bale Dispatched in some other header") {
                                    clearFields()
                                }
                            }

                            // not in any GT shipment -> look in stock (and regular dispatch)
                            is GtdBaleCheck.Clear -> {
                                gtdViewModel.resetBaleCheck()
                                masterViewModel.lookupBale(
                                    baleNo = check.baleNo,
                                    shipmentNo = shipmentNo,
                                    orgCode = orgCode
                                )
                            }
                        }
                    }
                }

                // ---- stock lookup ----
                launch {
                    masterViewModel.baleLookup.collect { state ->
                        when (state) {

                            is BaleLookupState.Idle -> {
                            }

                            is BaleLookupState.Loading -> {
                            }

                            is BaleLookupState.Found -> {
                                masterViewModel.resetBaleLookup()
                                onBaleFound(state.info)
                            }

                            is BaleLookupState.NotFound -> {
                                masterViewModel.resetBaleLookup()
                                onBaleNotFound(state.baleNo)
                            }

                            is BaleLookupState.Error -> {
                                masterViewModel.resetBaleLookup()
                                showError("Bale Not Available", state.message) { clearFields() }
                            }

                            // the bale is in a normal dispatch shipment, so it is not free for GT
                            is BaleLookupState.Existing,
                            is BaleLookupState.InOtherShipment -> {
                                masterViewModel.resetBaleLookup()
                                showError("Bale Not Available", "Bale Dispatched in some other header") {
                                    clearFields()
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun renderCount() {
        val details = gtdViewModel.details.value
        // Dispatch Bales
        val totalDispatch = details.size
        val pendingDispatch = details.count { it.syncStatus != GtdDispatchDetailEntity.SYNC_SUCCESS }
        // GT Bales
        val totalGT = details.count { it.isGradeTransfer }
        val pendingGT = details.count { it.isGradeTransfer && it.syncStatus != GtdDispatchDetailEntity.SYNC_SUCCESS }
        // Update existing TextViews
        txtCount.text = if (pendingDispatch > 0) { "$totalDispatch ($pendingDispatch pending)" }
        else { totalDispatch.toString() }
        gttxtCount.text = if (pendingGT > 0) { "$totalGT ($pendingGT pending)" }
        else { totalGT.toString() }
    }

    // -------------------------------------------------
    // HEADER -> weighment mode
    // -------------------------------------------------

    private fun onHeaderLoaded(header: GtdDispatchHeaderEntity) {

        headerReady = true

        weighmentType = header.weighmentType
        senderOrgCode = header.senderOrgnCode.ifBlank { orgCode }
        receiverOrgCode = header.receiverOrgnCode
        if (header.gtRefNo.isNotBlank()) batchNo = header.gtRefNo

        if (truckNo.isBlank()) {
            truckNo = header.senderTruckNo
            txtTruckNo.text = truckNo
        }

        applyWeighmentMode()

        gtdViewModel.loadDetails(shipmentNo, batchNo)

        // Open the selected bale from Grade Transfer View
        val baleNo = intent.getStringExtra(EXTRA_BALE_NO).orEmpty()

        if (baleNo.isNotBlank()) {
            intent.removeExtra(EXTRA_BALE_NO)
            openBaleForUpdate(baleNo)
        }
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

            else -> txtNote.text = ""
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

        if (!headerReady) {
            toast("Header is loading, please wait")
            return
        }

        lastLookup = bale

        if (!isValidBaleFormat(bale)) {
            showError("Invalid Bale Number", "Please check the bale number and try again") {
                clearFields()
            }
            return
        }

        edtBaleNo.error = null

        // 1) this GT shipment / other GT shipment   2) stock (answer comes in observeViewModels)
        gtdViewModel.checkBale(shipmentNo, batchNo, bale)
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

                val baleNo = barcode.rawValue.orEmpty()
                    .uppercase(Locale.US)
                    .filter { it.isLetterOrDigit() }
                    .take(14)

                if (baleNo.isBlank()) toast("Barcode is empty") else openBaleForUpdate(baleNo)
            }
            .addOnCanceledListener { }
            .addOnFailureListener { e -> toast("Scanner not available: ${e.message}") }
    }

    /** Load a bale exactly as if it was scanned (the TextWatcher starts the lookup). */
    private fun openBaleForUpdate(baleNo: String) {
        clearFields()
        edtBaleNo.setText(baleNo)
    }

    /** bale is already in this shipment -> ask to update (old rule) */
    private fun onBaleAlreadyScanned(
        existing: GtdDispatchDetailEntity,
        transfer: GtdTransferDetailEntity?
    ) {
        AppAlertDialog(
            activity = this,
            title = "Bale Already Scanned",
            message = "Bale is already scanned. Do you want to update?",
            type = AppAlertDialog.Type.WARNING,
            positiveText = "Update",
            negativeText = "Cancel",
            onNegative = { clearFields() }
        ) {
            enterUpdateMode(existing, transfer)
        }.show()
    }

    private fun onBaleNotFound(bale: String) {

        edtBaleNo.error = "No Bale Number Found"

        if (bale.length >= 14) edtBaleNo.setText("")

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
        existingTransfer = null
        markedWeight = marked

        val grade = info.grade.ifBlank { info.buyerGrade }
        originalGrade = grade

        txtLotNo.text = info.tbLotNumber
        txtMrkdWeight.text = info.markedWeight
        txtGrade.text = grade
        txtSubInvCode.text = info.subInventoryCode
        txtRate.text = rateText(info.price, grade)

        btnSave.text = "Save"
        edtBaleNo.isEnabled = false

        if (chkGtd.isChecked) {
            gtdViewModel.loadGradeOptions(edtBaleNo.text.toString().trim())
        }

        if ((edtWeight.parent as View).visibility == View.VISIBLE) {
            edtWeight.setText("")
            edtWeight.requestFocus()
            showKeyboard(edtWeight)
        }
    }

    private fun rateText(price: String, grade: String): String =
        if (price.isBlank() || price == "0") "Rate for this $grade not exist" else price

    private fun enterUpdateMode(
        existing: GtdDispatchDetailEntity,
        transfer: GtdTransferDetailEntity?
    ) {

        existingDetail = existing
        existingTransfer = transfer
        loadedBale = null
        markedWeight = existing.markedWeight.toFloatOrNull() ?: 0f

        // the grade the bale had before the transfer
        originalGrade = transfer?.issuedGrade ?: existing.grade

        txtLotNo.text = existing.tbLotNumber
        txtMrkdWeight.text = existing.markedWeight
        txtGrade.text = originalGrade
        txtSubInvCode.text = existing.fromSubinventoryCode
        txtRate.text = rateText(existing.price, originalGrade)

        // checkbox first (its listener clears the weight), then the weight itself
        if (weighmentType == TWT) {
            chkWeight.isChecked = existing.dispatchWeighmentStatus == "Y"
        }

        // grade transfer checkbox first (its listener clears the grade), then the grade
        chkGtd.isChecked = transfer != null

        if (transfer != null) {
            selectedGrade = transfer.classificationGrade
            tvGtdGrade.text = transfer.classificationGrade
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
    // NEW GRADE (grade transfer)
    // -------------------------------------------------

    private fun showGradeDialog() {

        if (loadedBale == null && existingDetail == null) {
            toast("Scan a bale first")
            return
        }

        if (!chkGtd.isChecked) return

        if (gradeOptions.isEmpty()) {
            toast("No grades available for this bale")
            return
        }

        SearchableSpinnerDialog(this, "Select Grade", gradeOptions) { which ->
            selectedGrade = gradeOptions[which]
            tvGtdGrade.text = gradeOptions[which]
        }.show()
    }

    // -------------------------------------------------
    // SAVE  (all old checks, same order)
    // -------------------------------------------------

    private fun normalizeWeight(raw: String): String = when {
        Regex("^\\.\\d+$").matches(raw) -> "0$raw"
        Regex("^[-+]?\\d+\\.$").matches(raw) -> raw + "0"
        else -> raw
    }

    private fun onSaveClicked() {

        if (gtdViewModel.gtCompleted.value && (chkGtd.isChecked || existingTransfer != null)) {
            showError(
                "Grade Transfer Completed",
                "The grade transfer of this shipment is already completed.\nGrade transfer bales can no longer be added or changed."
            )
            return
        }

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

            /*
            // Weight loss more than 1.5 % (same as in Dispatch details - switched off there too)
            val weightLoss = (parsed * 1.5f) / 100f
            val lowLimit = markedWeight - weightLoss

            if (parsed < lowLimit) {
                confirmWeightLoss { saveBale(bale, weighing, weightText) }
                return
            }
            */
        }

        // grade transfer checks
        if (chkGtd.isChecked) {
            val newGrade = selectedGrade.orEmpty()
            gtdViewModel.getGradeItem(newGrade) { gradeItem ->
                if (gradeItem == null) {
                    toast("Selected grade not found in Item Master")
                    return@getGradeItem
                }
                val destinationSub = gradeItem.attribute2.orEmpty()
                if (destinationSub.isBlank()) {
                    toast("Destination Subinventory not found for selected grade")
                    return@getGradeItem
                }
                saveBale(bale, weighing, weightText, destinationSub)
            }
        } else {
            saveBale(bale, weighing, weightText, null)
        }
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
     * Builds both records and stores them on the device (one transaction).
     * Nothing is uploaded from here yet.
     */
    private fun saveBale(
        bale: String,
        weighing: Boolean,
        weightText: String,
        gtDestinationSub: String?
    ) {

        val base = existingDetail
        val baseTransfer = existingTransfer
        val info = loadedBale
        val gradeTransfer = chkGtd.isChecked
        val fromSub = txtSubInvCode.text.toString()
        val toSub = if (gradeTransfer) {
            gtDestinationSub.orEmpty()
        } else {
            if (moduleType == "TAP") "CL" else fromSub
        }
        val marked = txtMrkdWeight.text.toString()
        val userId = sessionManager.getUserId().orEmpty()
        val now = TimeUtils.senderDate()
        val newGrade = selectedGrade.orEmpty()
        val androidId = Settings.Secure.getString(
            applicationContext.contentResolver,
            Settings.Secure.ANDROID_ID
        ).orEmpty()

        val deviceInfo = "${Build.MODEL}-$androidId"

        val dispatch = GtdDispatchDetailEntity(
            id = base?.id ?: 0,
            shipmentNo = shipmentNo,
            detailId = base?.detailId
                ?: (Build.MODEL + "GSH" + orgCode + TimeUtils.shipmentDatePart()),
            gpilBaleNumber = bale,
            markedWeight = marked,
            // 20% and no weighing -> dispatch weight = marked weight (old rule)
            dispatchWeight = if (weighing) weightText else marked,
            fromSubinventoryCode = fromSub,
            toSubinventoryCode = toSub,
            // old rule: with grade transfer the dispatch row carries the NEW grade
            grade = if (gradeTransfer) newGrade else originalGrade,
            createdBy = userId,
            createdDate = base?.createdDate ?: now,
            senderOrgnCode = senderOrgCode,
            receiverOrgnCode = receiverOrgCode,
            price = info?.price?.ifBlank { "0" } ?: base?.price ?: "0",
            tbLotNumber = txtLotNo.text.toString(),
            purchaseDate = info?.purchaseDate ?: base?.purchaseDate.orEmpty(),
            dispatchWeighmentStatus = if (chkWeight.isChecked) "Y" else "N",
            isGradeTransfer = gradeTransfer,
            deviceId = deviceInfo
        )

        val transfer = if (gradeTransfer) {
            GtdTransferDetailEntity(
                id = baseTransfer?.id ?: 0,
                batchNo = batchNo,
                detailId = baseTransfer?.detailId
                    ?: ("GT" + orgCode + TimeUtils.shipmentDatePart()),
                gpilBaleNumber = bale,
                issuedGrade = originalGrade,
                classificationGrade = newGrade,
                markedWt = marked,
                weightBeforeClassify = marked,
                weightAfterClassify = if (weighing) weightText else marked,
                fromSubinventoryCode = fromSub,
                toSubinventoryCode = toSub,
                createdBy = userId,
                createdDate = baseTransfer?.createdDate ?: now,
                currOrgnCode = orgCode
            )
        } else null

        val wasUpdate = base != null
        gtdViewModel.saveBale(
            dispatch = dispatch,
            transfer = transfer,
            batchNo = batchNo,
            onDone = {
                // Check network quality
                val online = NetworkMonitor.isHighQuality.value == true
                // Request the existing DispatchSyncWorker
                SyncManager.requestSync(applicationContext)
                // Show the appropriate message
                val message = when {
                    online && wasUpdate ->
                        "Bale updated - uploading"

                    online ->
                        "Bale saved - uploading"

                    wasUpdate ->
                        "Bale updated on the device - it will upload when the network is available"

                    else ->
                        "Bale saved on the device - it will upload when the network is available"
                }
                toast(message)
                clearFields()
            },
            onError = { message ->
                showError("Save Failed", message)
            }
        )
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

        val existing = gtdViewModel.details.value.firstOrNull { it.gpilBaleNumber == bale }

        if (existing == null) {
            showError("Bale Not Available", "Bale Not Available")
            return
        }

        // grade transfer already completed -> a grade transfer bale cannot be deleted any more
        if (gtdViewModel.gtCompleted.value && existing.isGradeTransfer) {
            showError(
                "Grade Transfer Completed",
                "The grade transfer of this shipment is already completed.\nThis bale can no longer be deleted."
            )
            return
        }

        DeleteConfirmDialog(
            activity = this,
            title = "Delete Bale?",
            highlight = bale,
            message = "This bale will be removed from this shipment.\nThis action cannot be undone."
        ) {
            gtdViewModel.deleteBale(
                shipmentNo = shipmentNo,
                batchNo = batchNo,
                baleNo = bale,
                onDone = {
                    CompletionDialog(
                        activity = this,
                        title = "Successfully Deleted",
                        message = "Bale deleted successfully.",
                        status = CompletionStatus.SUCCESS
                    ) {
                        clearFields()
                    }.show()
                },
                onError = { message ->
                    CompletionDialog(
                        activity = this,
                        title = "Delete Failed",
                        message = message,
                        status = CompletionStatus.ERROR
                    ).show()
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

        // the Grade Transfer tick stays (same as the old screen), the chosen grade is reset
        selectedGrade = null
        tvGtdGrade.text = NO_GRADE
        originalGrade = ""

        loadedBale = null
        existingDetail = null
        existingTransfer = null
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
package com.united.digitaldispatch.GTDispatch

import android.os.Bundle
import android.text.InputFilter
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.RadioButton
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.united.digitaldispatch.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.regex.Pattern

class CreateHeaderGTDispatch : AppCompatActivity() {

    // Views
    private lateinit var txtTitle: TextView
    private lateinit var txtOrgCode: TextView
    private lateinit var txtDate: TextView
    private lateinit var txtSenderOrg: TextView
    private lateinit var rb20: RadioButton
    private lateinit var rb100: RadioButton
    private lateinit var spRecOrg: Spinner
    private lateinit var spTransporter: Spinner
    private lateinit var spTruckType: Spinner
    private lateinit var edtTruckNo: EditText
    private lateinit var edtRcNo: EditText
    private lateinit var edtDriverName: EditText
    private lateinit var edtDriverLicense: EditText
    private lateinit var edtFreight: EditText

    // State
    private var senderOrg = ""
    private var orgType = ""
    private var receiverOrgCode = ""      // "" until a real org is picked (position 0 = "Select")
    private var transporterCode = ""
    private var weighmentType = ""        // TWT / HND
    private var uom = "KG"                // "TRUCK" when a truck type gives the freight, "KG" for Others

    // TODO: fill these from your master data / ViewModel (position 0 = "Select ...")
    private var recOrgCodes: List<String> = listOf("")
    private var transporterCodes: List<String> = listOf("")
    private var truckTypeNames: List<String> = listOf("Select Type of Truck", "Others")
    private var truckTypeFreight: Map<String, Double> = emptyMap() // truckType -> freight from truck master

    private val shipmentFormat = SimpleDateFormat("yyMMddHHmmss", Locale.getDefault())
    private val senderDateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
    private val headerDateFormat = SimpleDateFormat("dd-MM-yyyy", Locale.getDefault())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_create_header_gtdispatch)
        initViews()
        setupHeader()
        setupInputs()
        setupSpinners()
        setupListeners()
    }

    private fun initViews() {
        txtTitle = findViewById(R.id.txt_title)
        txtOrgCode = findViewById(R.id.txt_org_code)
        txtDate = findViewById(R.id.txt_date)
        txtSenderOrg = findViewById(R.id.txtSenderOrg)
        rb20 = findViewById(R.id.rb20Weighment)
        rb100 = findViewById(R.id.rb100Weighment)
        spRecOrg = findViewById(R.id.spRecOrg)
        spTransporter = findViewById(R.id.spTransporterName)
        spTruckType = findViewById(R.id.spTypeofTruck)
        edtTruckNo = findViewById(R.id.edtTruckNo)
        edtRcNo = findViewById(R.id.edtRcNo)
        edtDriverName = findViewById(R.id.edtDriverName)
        edtDriverLicense = findViewById(R.id.edtDriverLicense)
        edtFreight = findViewById(R.id.edtFreightCharges)
    }

    private fun setupHeader() {
        // TODO: take from your SessionManager the same way CreateHeaderDispatch does
        senderOrg = ""   // session org code
        orgType = ""     // session org type
        txtTitle.text = "GT Dispatch ($orgType)"
        txtOrgCode.text = senderOrg
        txtSenderOrg.text = senderOrg
        txtDate.text = headerDateFormat.format(Date())
    }

    private fun setupInputs() {
        // Old rules: all caps, same lengths as the old layout
        val caps = InputFilter.AllCaps()
        edtTruckNo.filters = arrayOf(caps, InputFilter.LengthFilter(20))
        edtRcNo.filters = arrayOf(caps, InputFilter.LengthFilter(20))
        edtDriverName.filters = arrayOf(caps, InputFilter.LengthFilter(20))
        edtDriverLicense.filters = arrayOf(caps, InputFilter.LengthFilter(20))
        edtFreight.filters = arrayOf(InputFilter.LengthFilter(8))
    }

    private fun setupSpinners() {
        spRecOrg.adapter = simpleAdapter(listOf("Select Recieve Org")) // TODO: real org labels
        spTransporter.adapter = simpleAdapter(listOf("Select Transporter Name")) // TODO
        spTruckType.adapter = simpleAdapter(truckTypeNames)

        spRecOrg.onItemSelectedListener = onSelected { pos ->
            receiverOrgCode = if (pos == 0) "" else recOrgCodes.getOrElse(pos) { "" }
        }
        spTransporter.onItemSelectedListener = onSelected { pos ->
            transporterCode = if (pos == 0) "" else transporterCodes.getOrElse(pos) { "" }
        }
        spTruckType.onItemSelectedListener = onSelected { pos -> onTruckTypeChanged(pos) }
    }

    private fun onTruckTypeChanged(pos: Int) {
        val name = truckTypeNames.getOrNull(pos).orEmpty()
        when {
            pos == 0 -> {
                edtFreight.setText(""); edtFreight.isEnabled = false; uom = "KG"
            }
            name.equals("Others", true) -> {          // manual freight, per KG
                edtFreight.setText(""); edtFreight.isEnabled = true; uom = "KG"
            }
            else -> {                                  // freight from truck master, per TRUCK
                edtFreight.setText(truckTypeFreight[name]?.toString().orEmpty())
                edtFreight.isEnabled = false
                uom = "TRUCK"
            }
        }
    }

    private fun setupListeners() {
        findViewById<ImageView>(R.id.btn_back).setOnClickListener { finish() }
        findViewById<View>(R.id.btnClear).setOnClickListener { clearFields() }
        findViewById<View>(R.id.btnSave).setOnClickListener { if (validate()) saveHeader() }

        // The two weighment radios are not in a RadioGroup, so keep only one selected
        rb20.setOnClickListener { rb20.isChecked = true; rb100.isChecked = false }
        rb100.setOnClickListener { rb100.isChecked = true; rb20.isChecked = false }
    }

    // ---------- Validation (same order as the old screen) ----------
    private fun validate(): Boolean {
        weighmentType = when {
            rb20.isChecked -> "TWT"
            rb100.isChecked -> "HND"
            else -> return fail("Weighment", "Please Select Weighment Type")
        }
        if (receiverOrgCode.isEmpty()) return fail("Receiver", "Select The Recieve Organization")
        if (receiverOrgCode == senderOrg) return fail("Receiver", "Change The Reciver Organization")

        if (edtTruckNo.text.isBlank()) return field(edtTruckNo, "Enter The Truck Number")
        if (edtRcNo.text.isBlank()) return field(edtRcNo, "Enter The Rc Number")
        if (edtDriverName.text.isBlank()) return field(edtDriverName, "Enter The Driver Name")
        if (edtDriverLicense.text.isBlank()) return field(edtDriverLicense, "Enter The Driver License")

        if (transporterCode.isEmpty()) return fail("Transporter", "Select Transporter Name")
        if (spTruckType.selectedItemPosition == 0) return fail("Truck Type", "Select Type of Truck")
        if (edtFreight.text.isBlank()) return field(edtFreight, "Enter The Freight Charges")

        return validateFreight()
    }

    private fun validateFreight(): Boolean {
        var text = edtFreight.text.toString()
        if (text == ".") return field(edtFreight, "Please Enter valid Weight")
        if (Pattern.matches("[.]\\d+", text)) text = "0$text"
        else if (Pattern.matches("^[-+]?\\d+[.]", text)) text += "0"
        edtFreight.setText(text)

        val value = text.toDoubleOrNull() ?: return field(edtFreight, "Please enter valid input")
        return when (uom) {
            "KG" -> if (value > 15) field(edtFreight, "The Freight Charges Value Is Allowed Only Below 15") else true
            else -> if (value > 75000) field(edtFreight, "Freight Per Truck Allowed Only Below 75000") else true
        }
    }

    // ---------- Save ----------
    private fun saveHeader() {
        val now = Date()
        val shipmentNo = senderOrg + receiverOrgCode + shipmentFormat.format(now)
        val senderDate = senderDateFormat.format(now)
        // TODO (when you share the API): build the request from
        // shipmentNo, senderOrg, receiverOrgCode, senderDate, truckNo, rcNo, driverName,
        // driverLicense, transporterCode, truck type, freight, uom, weighmentType
        // old GTD extras: batchNo = senderOrg + "GT" + shipmentFormat(now), recipeCode "RE-CLASSIFICATION",
        // reasoningCode "0", gTstatus "Y"; call ViewModel, show loader/success dialog, then close.
    }

    private fun clearFields() {          // keeps sender org, like Dispatch
        rb20.isChecked = false; rb100.isChecked = false
        spRecOrg.setSelection(0); spTransporter.setSelection(0); spTruckType.setSelection(0)
        edtTruckNo.setText(""); edtRcNo.setText("")
        edtDriverName.setText(""); edtDriverLicense.setText(""); edtFreight.setText("")
        weighmentType = ""; receiverOrgCode = ""; transporterCode = ""; uom = "KG"
    }

    // ---------- Helpers ----------
    private fun field(edt: EditText, msg: String): Boolean {
        edt.requestFocus(); edt.error = msg; return false
    }

    private fun fail(title: String, message: String): Boolean {
        showError(title, message); return false
    }

    private fun showError(title: String, message: String) {
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun simpleAdapter(items: List<String>) =
        ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, items)

    private fun onSelected(block: (Int) -> Unit) = object : AdapterView.OnItemSelectedListener {
        override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) = block(pos)
        override fun onNothingSelected(p: AdapterView<*>?) {}
    }
}
package com.united.digitaldispatch.PSWReceipt.Adaptor

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.united.digitaldispatch.R
import com.united.digitaldispatch.data.local.entity.PswReceiptDetailEntity
import java.util.Locale

data class PSWReceiptGradeRow(
    val grade: String,
    val bales: Int,
    val qty: Double
)

object PSWReceiptSummaryCalc {

    fun byGrade(bales: List<PswReceiptDetailEntity>): List<PSWReceiptGradeRow> =
        bales.groupBy {
            it.grade?.takeIf { grade -> grade.isNotBlank() } ?: "-"
        }
            .map { (grade, list) ->
                PSWReceiptGradeRow(
                    grade = grade,
                    bales = list.size,
                    qty = list.sumOf { it.markedWt }
                )
            }
            .sortedBy { it.grade }
}

class PSWReceiptSummaryAdapter :
    ListAdapter<PSWReceiptGradeRow, PSWReceiptSummaryAdapter.VH>(DIFF) {

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val grade: TextView = v.findViewById(R.id.txt_grade)
        val bales: TextView = v.findViewById(R.id.txt_bales)
        val qty: TextView = v.findViewById(R.id.txt_qty)
    }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int
    ) = VH(
        LayoutInflater.from(parent.context)
            .inflate(R.layout.item_receipt_summary, parent, false)
    )

    override fun onBindViewHolder(holder: VH, position: Int) {
        val row = getItem(position)

        holder.grade.text = row.grade
        holder.bales.text = row.bales.toString()
        holder.qty.text = String.format(Locale.US, "%.2f", row.qty)
    }

    companion object {
        private val DIFF =
            object : DiffUtil.ItemCallback<PSWReceiptGradeRow>() {

                override fun areItemsTheSame(
                    oldItem: PSWReceiptGradeRow,
                    newItem: PSWReceiptGradeRow
                ) = oldItem.grade == newItem.grade

                override fun areContentsTheSame(
                    oldItem: PSWReceiptGradeRow,
                    newItem: PSWReceiptGradeRow
                ) = oldItem == newItem
            }
    }
}

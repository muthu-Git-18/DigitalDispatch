package com.united.digitaldispatch.GTDispatch.Adaptor

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.united.digitaldispatch.R
import java.util.Locale

data class GTGradeSummary(
    val grade: String,
    val bales: Int,
    val qty: Double
)

class GTSummaryAdapter :
    ListAdapter<GTGradeSummary, GTSummaryAdapter.VH>(Diff) {

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val grade: TextView = view.findViewById(R.id.txt_grade)
        val bales: TextView = view.findViewById(R.id.txt_bales)
        val qty: TextView = view.findViewById(R.id.txt_qty)
        val rate: TextView = view.findViewById(R.id.txt_rate)
        val value: TextView = view.findViewById(R.id.txt_value)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.dispatch_summary_row, parent, false)
        return VH(view)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = getItem(position)

        holder.grade.text = item.grade
        holder.bales.text = item.bales.toString()
        holder.qty.text = String.format(Locale.US, "%.2f", item.qty)

        holder.rate.visibility = View.GONE
        holder.value.visibility = View.GONE
    }

    private object Diff : DiffUtil.ItemCallback<GTGradeSummary>() {
        override fun areItemsTheSame(
            oldItem: GTGradeSummary,
            newItem: GTGradeSummary
        ) = oldItem.grade == newItem.grade

        override fun areContentsTheSame(
            oldItem: GTGradeSummary,
            newItem: GTGradeSummary
        ) = oldItem == newItem
    }
}
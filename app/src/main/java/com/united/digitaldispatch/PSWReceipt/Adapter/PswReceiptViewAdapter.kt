package com.united.digitaldispatch.PSWReceipt.Adaptor

import android.graphics.Color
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

class PswReceiptViewAdapter(
    private val onLongClick: (PswReceiptDetailEntity) -> Unit
) : ListAdapter<PswReceiptDetailEntity, PswReceiptViewAdapter.VH>(DIFF) {

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val slNo: TextView = v.findViewById(R.id.txt_sl_no)
        val baleNo: TextView = v.findViewById(R.id.txt_bale_no)
        val status: TextView = v.findViewById(R.id.txt_status)
        val weight: TextView = v.findViewById(R.id.txt_received_weight)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_psw_receipt_view, parent, false)

        return VH(view)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = getItem(position)

        holder.slNo.text = (position + 1).toString()
        holder.baleNo.text = item.baleNumber

        val isReceived = item.status.equals("RCV", ignoreCase = true)

        if (isReceived) {
            holder.status.text = "RECEIVED"
            holder.status.setTextColor(Color.parseColor("#2E7D32"))

            holder.weight.text = item.receiptWeight?.let {
                String.format(Locale.US, "%.2f", it)
            } ?: "-"
        } else {
            holder.status.text = "NOT RECEIVED"
            holder.status.setTextColor(Color.parseColor("#C0392B"))
            holder.weight.text = "-"
        }

        holder.itemView.setOnLongClickListener {
            onLongClick(item)
            true
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<PswReceiptDetailEntity>() {

            override fun areItemsTheSame(
                oldItem: PswReceiptDetailEntity,
                newItem: PswReceiptDetailEntity
            ): Boolean {
                return oldItem.id == newItem.id
            }

            override fun areContentsTheSame(
                oldItem: PswReceiptDetailEntity,
                newItem: PswReceiptDetailEntity
            ): Boolean {
                return oldItem == newItem
            }
        }
    }
}

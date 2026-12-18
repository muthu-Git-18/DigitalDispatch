package com.united.digitaldispatch.GTDispatch.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.united.digitaldispatch.R
import com.united.digitaldispatch.data.local.entity.GtdDispatchDetailEntity

class GTDispatchViewAdapter(
    private val onClick: (GtdDispatchDetailEntity) -> Unit,
    private val onLongClick: (GtdDispatchDetailEntity) -> Unit = {}
) : ListAdapter<GtdDispatchDetailEntity, GTDispatchViewAdapter.VH>(Diff) {

    var showPurchaseDate: Boolean = false

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val sno: TextView = view.findViewById(R.id.txt_sno)
        val baleNo: TextView = view.findViewById(R.id.txt_bale_no)
        val markedWt: TextView = view.findViewById(R.id.txt_mrkd_weight)
        val dispatchWt: TextView = view.findViewById(R.id.txt_dispatch_wt)
        val grade: TextView = view.findViewById(R.id.txt_ship_no)
        val date: TextView = view.findViewById(R.id.txt_created_date)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        return VH(
            LayoutInflater.from(parent.context)
                .inflate(R.layout.dispatch_view_row, parent, false)
        )
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = getItem(position)

        holder.sno.text = (position + 1).toString()
        holder.baleNo.text = item.gpilBaleNumber
        holder.markedWt.text = item.markedWeight
        holder.dispatchWt.text = item.dispatchWeight
        holder.grade.text = item.grade

        holder.date.text = item.purchaseDate
        holder.date.visibility =
            if (showPurchaseDate) View.VISIBLE else View.GONE

        holder.itemView.setOnClickListener {
            onClick(item)
        }

        holder.itemView.setOnLongClickListener {
            onLongClick(item)
            true
        }
    }

    private object Diff : DiffUtil.ItemCallback<GtdDispatchDetailEntity>() {

        override fun areItemsTheSame(
            oldItem: GtdDispatchDetailEntity,
            newItem: GtdDispatchDetailEntity
        ): Boolean {
            return oldItem.id == newItem.id
        }

        override fun areContentsTheSame(
            oldItem: GtdDispatchDetailEntity,
            newItem: GtdDispatchDetailEntity
        ): Boolean {
            return oldItem == newItem
        }
    }
}

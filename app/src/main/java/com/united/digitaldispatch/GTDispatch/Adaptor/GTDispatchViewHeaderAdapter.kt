package com.united.digitaldispatch.GTDispatch.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.united.digitaldispatch.R

class GTDispatchViewHeaderAdapter(
    private val showPurchaseDate: Boolean
) : RecyclerView.Adapter<GTDispatchViewHeaderAdapter.VH>() {

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val date: TextView = v.findViewById(R.id.txt_created_date)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(
            LayoutInflater.from(parent.context)
                .inflate(R.layout.dispatch_view_header_row, parent, false)
        )

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.date.visibility =
            if (showPurchaseDate) View.VISIBLE else View.GONE
    }

    override fun getItemCount(): Int = 1
}

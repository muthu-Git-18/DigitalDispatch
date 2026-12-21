package com.united.digitaldispatch.GTDispatch.Adaptor

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.united.digitaldispatch.R

class GTSummaryHeaderAdapter :
    RecyclerView.Adapter<GTSummaryHeaderAdapter.VH>() {

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val rate: TextView = view.findViewById(R.id.hdr_rate)
        val value: TextView = view.findViewById(R.id.hdr_value)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.dispatch_summary_header_row, parent, false)

        return VH(view)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.rate.visibility = View.GONE
        holder.value.visibility = View.GONE
    }

    override fun getItemCount(): Int = 1
}
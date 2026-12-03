package com.united.digitaldispatch.Receipt.Adaptor

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.united.digitaldispatch.R

class ReceiptViewHeaderAdapter :
    RecyclerView.Adapter<ReceiptViewHeaderAdapter.VH>() {

    class VH(v: View) : RecyclerView.ViewHolder(v)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.receipt_view_header_row, parent, false)

        return VH(view)
    }

    override fun onBindViewHolder(holder: VH, position: Int) = Unit

    override fun getItemCount(): Int = 1
}
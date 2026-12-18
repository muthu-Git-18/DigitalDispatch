package com.united.digitaldispatch.GTDispatch.Adaptor

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.united.digitaldispatch.R

class GTGradeTransferHeaderAdapter :
    RecyclerView.Adapter<GTGradeTransferHeaderAdapter.HeaderViewHolder>() {

    inner class HeaderViewHolder(itemView: View) :
        RecyclerView.ViewHolder(itemView)

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int
    ): HeaderViewHolder {

        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.gt_transfer_header_row, parent, false)

        return HeaderViewHolder(view)
    }

    override fun onBindViewHolder(
        holder: HeaderViewHolder,
        position: Int
    ) {
        // Static header. No binding required.
    }

    override fun getItemCount(): Int = 1
}
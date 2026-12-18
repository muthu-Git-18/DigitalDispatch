package com.united.digitaldispatch.GTDispatch

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.united.digitaldispatch.R
import com.united.digitaldispatch.data.local.entity.GtdTransferDetailEntity

class GTGradeTransferAdapter(
    private val onClick: (GtdTransferDetailEntity) -> Unit,
    private val onLongClick: (GtdTransferDetailEntity) -> Unit
) : RecyclerView.Adapter<GTGradeTransferAdapter.TransferViewHolder>() {

    private val transferList = mutableListOf<GtdTransferDetailEntity>()

    inner class TransferViewHolder(itemView: View) :
        RecyclerView.ViewHolder(itemView) {

        val txtSno: TextView = itemView.findViewById(R.id.txt_sno)
        val txtBaleNo: TextView = itemView.findViewById(R.id.txt_bale_no)
        val txtIssuedGrade: TextView =
            itemView.findViewById(R.id.txt_issued_grade)
        val txtClassificationGrade: TextView =
            itemView.findViewById(R.id.txt_classification_grade)
        val txtWeightBefore: TextView =
            itemView.findViewById(R.id.txt_weight_before)
        val txtWeightAfter: TextView =
            itemView.findViewById(R.id.txt_weight_after)
    }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int
    ): TransferViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.gt_transfer_item_row, parent, false)

        return TransferViewHolder(view)
    }

    override fun onBindViewHolder(
        holder: TransferViewHolder,
        position: Int
    ) {
        val item = transferList[position]

        holder.txtSno.text = (position + 1).toString()
        holder.txtBaleNo.text = item.gpilBaleNumber
        holder.txtIssuedGrade.text = item.issuedGrade
        holder.txtClassificationGrade.text = item.classificationGrade
        holder.txtWeightBefore.text = item.weightBeforeClassify
        holder.txtWeightAfter.text = item.weightAfterClassify

        holder.itemView.setOnClickListener {
            onClick(item)
        }

        holder.itemView.setOnLongClickListener {
            onLongClick(item)
            true
        }
    }

    override fun getItemCount(): Int = transferList.size

    fun submitList(newList: List<GtdTransferDetailEntity>) {
        transferList.clear()
        transferList.addAll(newList)
        notifyDataSetChanged()
    }
}
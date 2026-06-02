package com.example.gestionturnosapp.ui.medicamentos

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.gestionturnosapp.data.model.Medicamento
import com.example.gestionturnosapp.databinding.ItemMedicationHomeBinding

class MedicamentosAdapter(
    private val onItemClick: (Medicamento) -> Unit,
    private val onDeleteClick: (Medicamento) -> Unit
) : ListAdapter<Medicamento, MedicamentosAdapter.ViewHolder>(DiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemMedicationHomeBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding, onItemClick, onDeleteClick)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    class ViewHolder(
        private val binding: ItemMedicationHomeBinding,
        private val onItemClick: (Medicamento) -> Unit,
        private val onDeleteClick: (Medicamento) -> Unit
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(med: Medicamento) {
            val context = binding.root.context
            binding.tvMedName.text = context.getString(com.example.gestionturnosapp.R.string.label_medication_format, med.nombre, med.dosis)
            
            val stockText = if (med.stockActual > 0) " | Stock: ${med.stockActual}" else " | ¡SIN STOCK!"
            binding.tvMedSchedule.text = med.frecuencia + context.getString(com.example.gestionturnosapp.R.string.label_next_dose, med.proximaToma) + stockText
            
            if (med.stockActual <= med.stockMinimo) {
                binding.tvMedSchedule.setTextColor(android.graphics.Color.RED)
            } else {
                binding.tvMedSchedule.setTextColor(context.getColor(com.example.gestionturnosapp.R.color.text_secondary))
            }
            
            binding.btnDeleteMed.visibility = android.view.View.VISIBLE
            binding.ivMedInfo.visibility = android.view.View.GONE
            
            binding.root.setOnClickListener {
                onItemClick(med)
            }

            binding.btnDeleteMed.setOnClickListener {
                onDeleteClick(med)
            }
        }
    }

    class DiffCallback : DiffUtil.ItemCallback<Medicamento>() {
        override fun areItemsTheSame(oldItem: Medicamento, newItem: Medicamento): Boolean = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: Medicamento, newItem: Medicamento): Boolean = oldItem == newItem
    }
}

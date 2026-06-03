package com.example.gestionturnosapp.ui.medicamentos

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.gestionturnosapp.R
import com.example.gestionturnosapp.data.model.Medicamento
import com.example.gestionturnosapp.util.Resource
import com.example.gestionturnosapp.databinding.FragmentMedicamentosBinding
import com.example.gestionturnosapp.notifications.ReminderReceiver
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import dagger.hilt.android.AndroidEntryPoint
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@AndroidEntryPoint
class MedicamentosFragment : Fragment() {

    private var _binding: FragmentMedicamentosBinding? = null
    private val binding get() = _binding!!

    private val viewModel: MedicamentosViewModel by viewModels()
    private lateinit var adapter: MedicamentosAdapter

    private val cameraLauncher = registerForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap ->
        bitmap?.let {
            val uri = saveBitmapToTempFile(it)
            uri?.let { tempUri ->
                analyzeLabel(tempUri)
            }
        }
    }

    private val scanLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let {
            analyzeLabel(it)
        }
    }

    @javax.inject.Inject
    lateinit var reminderManager: com.example.gestionturnosapp.notifications.ReminderManager

    private fun analyzeLabel(uri: android.net.Uri) {
        Toast.makeText(context, getString(R.string.msg_analyzing_label), Toast.LENGTH_SHORT).show()
        com.example.gestionturnosapp.util.MedicineScanner.scanLabel(requireContext(), uri) { name, dose ->
            if (name != null) {
                binding.etMedName.setText(name)
                binding.etMedDose.setText(dose)
                com.google.android.material.snackbar.Snackbar.make(binding.root, getString(R.string.msg_info_extracted, name), com.google.android.material.snackbar.Snackbar.LENGTH_LONG).show()
            } else {
                Toast.makeText(context, getString(R.string.msg_label_read_error), Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun saveBitmapToTempFile(bitmap: android.graphics.Bitmap): android.net.Uri? {
        val file = java.io.File(requireContext().cacheDir, "temp_med_scan.jpg")
        return try {
            val out = java.io.FileOutputStream(file)
            bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 100, out)
            out.flush()
            out.close()
            android.net.Uri.fromFile(file)
        } catch (e: Exception) {
            null
        }
    }

    @javax.inject.Inject
    lateinit var userManager: com.example.gestionturnosapp.data.UserManager

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentMedicamentosBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupRecyclerView()
        setupListeners()
        setupObservers()
        setupEmptyState()
    }

    private fun setupEmptyState() {
        binding.layoutEmpty.apply {
            tvEmptyTitle.text = getString(R.string.title_no_meds)
            tvEmptyMessage.text = getString(R.string.msg_no_medication)
            ivEmptyIcon.setImageResource(R.drawable.ic_medical_logo) // Or a pill icon if exists
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.syncPendingMeds()
        viewModel.loadMedicamentos()
    }

    private fun setupRecyclerView() {
        adapter = MedicamentosAdapter(
            onItemClick = { med ->
                showMedicationDetailDialog(med)
            },
            onDeleteClick = { med ->
                com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                    .setTitle(getString(R.string.title_delete_medication))
                    .setMessage(getString(R.string.msg_confirm_delete_medication, med.nombre))
                    .setPositiveButton(getString(R.string.btn_delete_confirm)) { _, _ ->
                        viewModel.eliminarMedicamento(med.id)
                    }
                    .setNegativeButton(getString(R.string.btn_cancel_dialog), null)
                    .show()
            }
        )
        binding.rvMedicamentos.layoutManager = LinearLayoutManager(context)
        binding.rvMedicamentos.adapter = adapter
    }

    private fun showMedicationDetailDialog(med: Medicamento) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(med.nombre)
            .setMessage("${getString(R.string.hint_med_dose)}: ${med.dosis}\n" +
                     "${getString(R.string.hint_med_freq)}: ${med.frecuencia}\n" +
                     "${getString(R.string.hint_med_next)}: ${med.proximaToma}")
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun setupListeners() {
        binding.toolbar.setNavigationOnClickListener {
            findNavController().navigateUp()
        }

        binding.btnScanMed.setOnClickListener {
            it.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.title_scan_medication)
                .setMessage(R.string.msg_scan_med_desc)
                .setPositiveButton(R.string.btn_camera) { _, _ -> cameraLauncher.launch(null) }
                .setNeutralButton(R.string.btn_gallery) { _, _ -> scanLauncher.launch("image/*") }
                .show()
        }

        binding.btnSaveMed.setOnClickListener {
            it.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
            val nombre = binding.etMedName.text.toString()
            val dosis = binding.etMedDose.text.toString()
            val frecuencia = binding.etMedFreq.text.toString()
            val proxima = binding.etMedNext.text.toString()
            val stock = binding.etMedStock.text.toString().toIntOrNull() ?: 30

            binding.tilMedName.error = null
            binding.tilMedDose.error = null

            if (nombre.isBlank()) {
                binding.tilMedName.error = getString(R.string.msg_complete_fields)
                return@setOnClickListener
            }
            if (dosis.isBlank()) {
                binding.tilMedDose.error = getString(R.string.msg_complete_fields)
                return@setOnClickListener
            }

            binding.btnSaveMed.isEnabled = false // Prevenir duplicados
            viewModel.agregarMedicamento(nombre, dosis, frecuencia, proxima, stock)
        }

        binding.etMedNext.setOnClickListener {
            val picker = MaterialTimePicker.Builder()
                .setTimeFormat(TimeFormat.CLOCK_12H)
                .setHour(Calendar.getInstance().get(Calendar.HOUR_OF_DAY))
                .setMinute(Calendar.getInstance().get(Calendar.MINUTE))
                .setTitleText(R.string.hint_med_next)
                .build()

            picker.addOnPositiveButtonClickListener {
                val calendar = Calendar.getInstance()
                calendar.set(Calendar.HOUR_OF_DAY, picker.hour)
                calendar.set(Calendar.MINUTE, picker.minute)
                val sdf = SimpleDateFormat("hh:mm a", Locale.getDefault())
                binding.etMedNext.setText(sdf.format(calendar.time))
            }
            picker.show(parentFragmentManager, "MED_TIME_PICKER")
        }
    }

    private fun setupObservers() {
        viewModel.medicamentosResource.observe(viewLifecycleOwner) { resource ->
            when (resource) {
                is Resource.Success -> {
                    val list = resource.data
                    adapter.submitList(list)
                    binding.progressBar.isVisible = false
                    binding.layoutEmpty.root.isVisible = list.isEmpty()
                }
                is Resource.Error -> {
                    binding.progressBar.isVisible = false
                    val msg = resource.message
                    if (msg.contains("401") || 
                        msg.contains(other = "token", ignoreCase = true) ||
                        msg.contains("SESSION_EXPIRED")) {
                        handleSessionExpired()
                    } else {
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                }
                is Resource.Loading -> {
                    binding.progressBar.isVisible = true
                }
                else -> {}
            }
        }

        viewModel.isLoading.observe(viewLifecycleOwner) { isLoading ->
            binding.btnSaveMed.isEnabled = !isLoading
        }

        viewModel.operationResource.observe(viewLifecycleOwner) { resource ->
            when (resource) {
                is Resource.Success -> {
                    Toast.makeText(context, getString(R.string.msg_medication_saved), Toast.LENGTH_SHORT).show()
                    // PROGRAMAR ALERTA usando el ReminderManager centralizado
                    reminderManager.scheduleMedicationReminder(resource.data)
                    clearFields()
                    viewModel.resetOperationState()
                }
                is Resource.Error -> {
                    Toast.makeText(context, resource.message, Toast.LENGTH_SHORT).show()
                    viewModel.resetOperationState()
                }
                else -> {}
            }
        }
    }

    private fun handleSessionExpired() {
        if (userManager.token == null) return

        userManager.logout()
        Toast.makeText(requireContext(), getString(R.string.msg_session_expired), Toast.LENGTH_SHORT).show()
        findNavController().navigate(R.id.loginFragment, null, androidx.navigation.NavOptions.Builder()
            .setPopUpTo(R.id.nav_graph, true)
            .build())
    }

    private fun clearFields() {
        binding.etMedName.text?.clear()
        binding.etMedDose.text?.clear()
        binding.etMedFreq.text?.clear()
        binding.etMedNext.text?.clear()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

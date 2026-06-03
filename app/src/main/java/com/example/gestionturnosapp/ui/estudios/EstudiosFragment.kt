package com.example.gestionturnosapp.ui.estudios

import android.app.DatePickerDialog
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import coil.load
import com.example.gestionturnosapp.R
import com.example.gestionturnosapp.util.Resource
import com.example.gestionturnosapp.data.model.EstudioMedico
import com.example.gestionturnosapp.data.local.ImageStorageManager
import com.example.gestionturnosapp.databinding.FragmentEstudiosBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint
import java.util.Calendar
import java.util.Locale

@AndroidEntryPoint
class EstudiosFragment : Fragment() {

    private var _binding: FragmentEstudiosBinding? = null
    private val binding get() = _binding!!

    private val viewModel: EstudiosViewModel by viewModels()
    private lateinit var adapter: EstudiosAdapter

    @javax.inject.Inject
    lateinit var userManager: com.example.gestionturnosapp.data.UserManager

    @javax.inject.Inject
    lateinit var imageStorageManager: com.example.gestionturnosapp.data.local.ImageStorageManager

    @javax.inject.Inject
    lateinit var preferenceManager: com.example.gestionturnosapp.data.local.PreferenceManager

    private var selectedImageUri: Uri? = null
    private var dialogImageView: ImageView? = null

    private var filterStart: String? = null
    private var filterEnd: String? = null

    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            selectedImageUri = uri
            dialogImageView?.let {
                it.isVisible = true
                it.load(uri)
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentEstudiosBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupRecyclerView()
        setupListeners()
        setupObservers()
    }

    override fun onResume() {
        super.onResume()
        viewModel.syncPendingEstudios()
        viewModel.loadEstudios()
    }

    private fun setupRecyclerView() {
        adapter = EstudiosAdapter(
            onItemClick = { estudio ->
                if (preferenceManager.isBiometricEnabled()) {
                    com.example.gestionturnosapp.util.BiometricHelper.showBiometricPrompt(
                        this,
                        "Acceso a Bóveda Médica",
                        "Autentícate para ver este estudio sensible",
                        onSuccess = { showEstudioDetailDialog(estudio) },
                        onError = { Toast.makeText(context, "Error de autenticación", Toast.LENGTH_SHORT).show() }
                    )
                } else {
                    showEstudioDetailDialog(estudio)
                }
            },
            onDeleteClick = { estudio ->
                com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                    .setTitle(getString(R.string.title_delete_study))
                    .setMessage(getString(R.string.msg_confirm_delete_study, estudio.titulo))
                    .setPositiveButton(getString(R.string.btn_delete_confirm)) { _, _ ->
                        viewModel.eliminarEstudio(estudio.id)
                    }
                    .setNegativeButton(getString(R.string.btn_cancel_dialog), null)
                    .show()
            }
        )
        binding.rvEstudios.layoutManager = LinearLayoutManager(context)
        binding.rvEstudios.adapter = adapter
    }

    private fun showEstudioDetailDialog(estudio: EstudioMedico) {
        val detailLayout = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_estudio_detail, null)
        val ivDetail = detailLayout.findViewById<ImageView>(R.id.ivEstudioDetail)
        val tvTitulo = detailLayout.findViewById<android.widget.TextView>(R.id.tvDetailTitulo)
        val tvInfo = detailLayout.findViewById<android.widget.TextView>(R.id.tvDetailInfo)
        val tvResultado = detailLayout.findViewById<android.widget.TextView>(R.id.tvDetailResultado)

        tvTitulo.text = estudio.titulo
        tvInfo.text = "${estudio.tipo.uppercase()} • ${estudio.fecha}"
        tvResultado.text = estudio.resultadoBreve

        if (!estudio.urlDocumento.isNullOrEmpty()) {
            ivDetail.isVisible = true
            ivDetail.load(estudio.urlDocumento)
        } else {
            ivDetail.isVisible = false
        }

        MaterialAlertDialogBuilder(requireContext())
            .setView(detailLayout)
            .setPositiveButton(getString(android.R.string.ok), null)
            .show()
    }

    private fun setupListeners() {
        binding.toolbar.setNavigationOnClickListener {
            findNavController().navigateUp()
        }

        binding.etSearchEstudios.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                viewModel.setSearchQuery(s?.toString() ?: "")
            }
        })

        binding.swipeRefresh.setOnRefreshListener {
            viewModel.loadEstudios()
        }

        binding.fabAddEstudio.setOnClickListener {
            it.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
            showAddEstudioDialog()
        }

        binding.chipDateStart.setOnClickListener {
            it.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
            showDatePicker { date ->
                filterStart = date
                binding.chipDateStart.text = getString(R.string.filter_from_date, date)
                applyFilters()
            }
        }

        binding.chipDateEnd.setOnClickListener {
            it.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
            showDatePicker { date ->
                filterEnd = date
                binding.chipDateEnd.text = getString(R.string.filter_to_date, date)
                applyFilters()
            }
        }

        binding.btnClearFilters.setOnClickListener {
            it.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
            filterStart = null
            filterEnd = null
            binding.chipDateStart.text = getString(R.string.filter_from_date, getString(R.string.all_dates))
            binding.chipDateEnd.text = getString(R.string.filter_to_date, getString(R.string.all_dates))
            applyFilters()
        }
    }

    private fun applyFilters() {
        binding.btnClearFilters.isVisible = filterStart != null || filterEnd != null
        viewModel.setDateFilter(filterStart, filterEnd)
    }

    private fun showDatePicker(onDateSelected: (String) -> Unit) {
        val c = Calendar.getInstance()
        DatePickerDialog(requireContext(), { _, year, month, day ->
            val formatted = String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, day)
            onDateSelected(formatted)
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
    }

    private fun setupObservers() {
        viewModel.estudios.observe(viewLifecycleOwner) { resource ->
            binding.swipeRefresh.isRefreshing = resource is Resource.Loading
            
            when (resource) {
                is Resource.Success -> {
                    val list = resource.data
                    adapter.submitList(list)
                    binding.layoutEmpty.isVisible = list.isEmpty()
                }
                is Resource.Error -> {
                    val msg = resource.message
                    if (msg.contains("401") || 
                        msg.contains("token", true) ||
                        msg.contains("SESSION_EXPIRED")) {
                        handleSessionExpired()
                    } else {
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                }
                else -> {}
            }
        }

        viewModel.createResource.observe(viewLifecycleOwner) { resource ->
            when (resource) {
                is Resource.Success -> {
                    Toast.makeText(context, getString(R.string.msg_study_saved), Toast.LENGTH_SHORT).show()
                    viewModel.resetCreateState()
                }
                is Resource.Error -> {
                    Toast.makeText(context, resource.message, Toast.LENGTH_LONG).show()
                    viewModel.resetCreateState()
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

    private fun showAddEstudioDialog() {
        selectedImageUri = null
        
        val layout = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(60, 20, 60, 0)
        }

        val etTitulo = EditText(requireContext()).apply { hint = getString(R.string.hint_study_title) }
        val etTipo = EditText(requireContext()).apply { hint = getString(R.string.label_studies_type) }
        val etResultado = EditText(requireContext()).apply { hint = getString(R.string.label_brief_result) }
        val etFecha = EditText(requireContext()).apply {
            hint = getString(R.string.label_study_date)
            isFocusable = false
            setText(java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Calendar.getInstance().time))
            setOnClickListener {
                val c = java.util.Calendar.getInstance()
                android.app.DatePickerDialog(requireContext(), { _, y, m, d ->
                    setText(String.format(java.util.Locale.US, "%04d-%02d-%02d", y, m + 1, d))
                }, c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH), c.get(java.util.Calendar.DAY_OF_MONTH)).show()
            }
        }
        
        val btnPick = Button(requireContext()).apply {
            text = getString(R.string.btn_attach_photo)
            setOnClickListener { pickImageLauncher.launch("image/*") }
        }

        dialogImageView = ImageView(requireContext()).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                400
            ).apply { topMargin = 20 }
            scaleType = ImageView.ScaleType.CENTER_CROP
            isVisible = false
        }

        layout.addView(etTitulo)
        layout.addView(etTipo)
        layout.addView(etResultado)
        layout.addView(etFecha)
        layout.addView(btnPick)
        layout.addView(dialogImageView)

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.btn_upload_study))
            .setView(layout)
            .setPositiveButton(getString(R.string.btn_save)) { dialog, _ ->
                val titulo = etTitulo.text.toString().trim()
                val tipo = etTipo.text.toString().trim()
                val resultado = etResultado.text.toString().trim()
                val fecha = etFecha.text.toString().trim()
                
                if (titulo.isEmpty()) {
                    Toast.makeText(requireContext(), R.string.msg_complete_fields, Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                
                // PERSISTENCIA DE IMAGEN: Copiar a almacenamiento interno antes de guardar
                var finalPhotoPath: String? = null
                selectedImageUri?.let { uri ->
                    finalPhotoPath = imageStorageManager.saveStudyImage(uri)
                }
                
                viewModel.agregarEstudio(titulo, fecha, tipo, resultado, finalPhotoPath)
            }
            .setNegativeButton(getString(R.string.btn_cancel_dialog), null)
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

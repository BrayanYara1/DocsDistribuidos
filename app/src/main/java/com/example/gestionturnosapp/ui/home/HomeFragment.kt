package com.example.gestionturnosapp.ui.home

import android.content.Intent
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import coil.load
import coil.transform.CircleCropTransformation
import com.example.gestionturnosapp.R
import com.example.gestionturnosapp.data.local.ImageStorageManager
import com.example.gestionturnosapp.data.UserManager
import com.example.gestionturnosapp.databinding.FragmentHomeBinding
import com.example.gestionturnosapp.util.DateUtils
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import java.util.Calendar
import javax.inject.Inject
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.example.gestionturnosapp.data.local.OfflineCacheManager
import com.example.gestionturnosapp.data.model.Medicamento
import com.google.android.material.transition.MaterialFadeThrough
import dagger.hilt.android.AndroidEntryPoint
import java.io.File

@AndroidEntryPoint
class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    private val viewModel: HomeViewModel by viewModels()

    @Inject
    lateinit var userManager: UserManager

    @Inject
    lateinit var imageStorageManager: ImageStorageManager

    @Inject
    lateinit var offlineCacheManager: OfflineCacheManager

    @Inject
    lateinit var emergencyManager: com.example.gestionturnosapp.util.EmergencyManager

    private val requestEmergencyPermissions = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.all { it.value }) {
            triggerEmergency()
        } else {
            Toast.makeText(requireContext(), "Se requieren permisos para enviar la alerta", Toast.LENGTH_LONG).show()
        }
    }

    private val voiceLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val spokenText = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.get(0)
            spokenText?.let { processVoiceCommand(it) }
        }
    }

    private fun processVoiceCommand(command: String) {
        val cmd = command.lowercase()
        when {
            cmd.contains("turno") || cmd.contains("cita") -> {
                findNavController().navigate(R.id.action_homeFragment_to_solicitarTurnoFragment)
            }
            cmd.contains("medicamento") || cmd.contains("pastilla") -> {
                findNavController().navigate(R.id.action_homeFragment_to_medicamentosFragment)
            }
            cmd.contains("perfil") -> {
                findNavController().navigate(R.id.action_homeFragment_to_userProfileFragment)
            }
            cmd.contains("agua") -> {
                viewModel.addWater(250)
                Snackbar.make(binding.root, getString(R.string.msg_voice_water_added), Snackbar.LENGTH_SHORT).show()
            }
            else -> {
                Toast.makeText(requireContext(), getString(R.string.msg_voice_not_recognized, command), Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enterTransition = MaterialFadeThrough()
        exitTransition = MaterialFadeThrough()
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupUI()
        setupObservers()
        applyEntranceAnimations()
        startEmergencyPulse()
    }

    private fun startEmergencyPulse() {
        val pulse = android.view.animation.AnimationUtils.loadAnimation(requireContext(), android.R.anim.fade_in).apply {
            duration = 1000
            repeatCount = android.view.animation.Animation.INFINITE
            repeatMode = android.view.animation.Animation.REVERSE
        }
        // Micro-animación sutil para urgencias
        binding.cardUrgencias.startAnimation(pulse)
    }

    private fun applyEntranceAnimations() {
        binding.cardNextAppointment.alpha = 0f
        binding.cardNextAppointment.translationY = 50f
        binding.cardNextAppointment.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(500)
            .setStartDelay(200)
            .start()

        binding.gridActions.alpha = 0f
        binding.gridActions.animate()
            .alpha(1f)
            .setDuration(600)
            .setStartDelay(400)
            .start()
    }

    private fun setupUI() {
        updateUI()

        binding.swipeRefresh.setOnRefreshListener {
            viewModel.refreshData()
        }

        val navigateTo = { actionId: Int ->
            view?.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            findNavController().navigate(actionId)
        }

        binding.cardHomeProfile.setOnClickListener { navigateTo(R.id.action_homeFragment_to_userProfileFragment) }
        binding.cardSearch.setOnClickListener { navigateTo(R.id.action_homeFragment_to_especialidadesFragment) }
        binding.cardSolicitarTurno.setOnClickListener { navigateTo(R.id.action_homeFragment_to_solicitarTurnoFragment) }
        binding.cardMisTurnos.setOnClickListener { navigateTo(R.id.action_homeFragment_to_turnosListFragment) }
        binding.cardEspecialidades.setOnClickListener { navigateTo(R.id.action_homeFragment_to_especialidadesFragment) }
        binding.cardMedication.setOnClickListener { navigateTo(R.id.action_homeFragment_to_medicamentosFragment) }
        binding.btnAddMedHome.setOnClickListener { navigateTo(R.id.action_homeFragment_to_medicamentosFragment) }
        binding.cardEstudios.setOnClickListener { navigateTo(R.id.action_homeFragment_to_estudiosFragment) }
        binding.cardChat.setOnClickListener { navigateTo(R.id.action_homeFragment_to_chatFragment) }
        binding.cardHealthStatsHome.setOnClickListener {
            view?.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            findNavController().navigate(R.id.action_homeFragment_to_healthStatsFragment)
        }

        binding.cardMedicalId.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            showMedicalIdDialog()
        }

        binding.btnToggleTheme.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            val currentMode = resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
            val newMode = if (currentMode == android.content.res.Configuration.UI_MODE_NIGHT_YES) {
                androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_NO
            } else {
                androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES
            }
            androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(newMode)
        }

        binding.btnAddWater.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            viewModel.addWater(250) // Añadir 250ml por defecto
            Snackbar.make(binding.root, getString(R.string.msg_water_added), Snackbar.LENGTH_SHORT).show()
        }

        binding.btnQuickSymptom.setOnClickListener {
            view?.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            findNavController().navigate(R.id.action_homeFragment_to_healthStatsFragment)
        }

        binding.cardUrgencias.setOnClickListener {
            val phone = getString(R.string.emergency_phone_number)
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.label_emergency_call))
                .setMessage(getString(R.string.msg_emergency_confirm, phone))
                .setPositiveButton(getString(R.string.btn_call)) { _, _ ->
                    val intent = Intent(Intent.ACTION_DIAL)
                    intent.data = "tel:$phone".toUri()
                    startActivity(intent)
                }
                .setNegativeButton(getString(R.string.btn_cancel), null)
                .show()
        }

        binding.cardUrgencias.setOnLongClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.msg_emergency_mode_title))
                .setMessage(getString(R.string.msg_emergency_mode_body))
                .setPositiveButton(getString(R.string.btn_send_alert)) { _, _ ->
                    checkPermissionsAndSendAlert()
                }
                .setNegativeButton(getString(R.string.btn_only_call)) { _, _ ->
                    val phone = getString(R.string.emergency_phone_number)
                    val intent = Intent(Intent.ACTION_DIAL)
                    intent.data = "tel:$phone".toUri()
                    startActivity(intent)
                }
                .show()
            true
        }

        binding.cardShareSummary.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            shareHealthSummary()
        }

        binding.fabVoiceAssistant.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            startVoiceRecognition()
        }
    }

    private fun startVoiceRecognition() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, java.util.Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_PROMPT, getString(R.string.label_voice_prompt))
        }
        try {
            voiceLauncher.launch(intent)
        } catch (e: Exception) {
            Toast.makeText(requireContext(), getString(R.string.msg_voice_not_supported), Toast.LENGTH_SHORT).show()
        }
    }

    private fun updateUI() {
        updateAvatar()
    }

    private fun updateAvatar() {
        val savedImageUri = imageStorageManager.getProfileImageUri()
        binding.ivUserAvatar.load(savedImageUri) {
            crossfade(true)
            placeholder(R.drawable.ic_nav_profile)
            error(R.drawable.ic_nav_profile)
            transformations(CircleCropTransformation())
        }
    }

    private fun setupObservers() {
        viewModel.userName.observe(viewLifecycleOwner) { cleanName ->
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val greetingRes = when (hour) {
                in 6..11 -> R.string.greeting_morning
                in 12..18 -> R.string.greeting_afternoon
                in 19..23 -> R.string.greeting_evening
                else -> R.string.welcome
            }
            
            val nextTurno = viewModel.nextTurno.value
            if (nextTurno != null && DateUtils.isToday(nextTurno.fecha)) {
                binding.tvGreeting.text = getString(R.string.msg_today_appointment_greeting, cleanName)
            } else {
                binding.tvGreeting.text = getString(greetingRes, cleanName)
            }
        }

        viewModel.isLoading.observe(viewLifecycleOwner) { isLoading ->
            val isRefreshing = binding.swipeRefresh.isRefreshing
            
            if (isLoading && !isRefreshing) {
                binding.shimmerHome.isVisible = true
                binding.shimmerHome.startShimmer()
            } else {
                binding.shimmerHome.stopShimmer()
                binding.shimmerHome.isVisible = false
                binding.swipeRefresh.isRefreshing = false
            }
        }

        viewModel.errorMessage.observe(viewLifecycleOwner) { error ->
            error?.takeIf { it.isNotBlank() }?.let {
                if (it.contains("401") || it.contains("token", true)) {
                    handleSessionExpired()
                } else {
                    Snackbar.make(binding.root, it, Snackbar.LENGTH_LONG).show()
                }
            }
        }

        viewModel.turnosCount.observe(viewLifecycleOwner) { count ->
            binding.tvBadgeTurnos.text = count.toString()
            binding.tvBadgeTurnos.isVisible = count > 0
        }

        viewModel.nextTurno.observe(viewLifecycleOwner) { turno ->
            if (turno != null) {
                binding.cardNextAppointment.setCardBackgroundColor(requireContext().getColor(R.color.surface))
                binding.tvNextAppointLabel.text = getString(R.string.title_next_appointment)
                binding.tvNextAppointLabel.setTextColor(requireContext().getColor(R.color.text_secondary))
                
                binding.tvNextAppointName.text = getString(
                    R.string.label_next_appointment_format,
                    turno.especialidad ?: getString(R.string.label_default_specialty),
                    turno.doctor ?: getString(R.string.label_default_doctor)
                )
                binding.tvNextAppointName.setTextColor(requireContext().getColor(R.color.text_primary))
                
                val displayTime = DateUtils.formatDisplayTime(turno.hora)
                val displayDate = DateUtils.formatDisplayDate(requireContext(), turno.fecha)

                binding.tvNextAppointDate.text = getString(
                    R.string.detail_date_time_format,
                    displayDate,
                    displayTime
                )
                binding.tvNextAppointDate.setTextColor(requireContext().getColor(R.color.text_secondary))
                binding.ivNextAppointIcon.imageTintList = ColorStateList.valueOf(requireContext().getColor(R.color.primary))
                binding.ivNextAppointIconContainer.setCardBackgroundColor(ColorStateList.valueOf(requireContext().getColor(R.color.primary_container)))
                
                binding.cardNextAppointment.setOnClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    val bundle = Bundle().apply {
                        putString("TURNO_ID", turno.id)
                    }
                    findNavController().navigate(R.id.action_homeFragment_to_turnoDetailFragment, bundle)
                }
            } else {
                binding.cardNextAppointment.setCardBackgroundColor(requireContext().getColor(R.color.primary_container))
                binding.tvNextAppointLabel.text = getString(R.string.no_upcoming_appointments).uppercase()
                binding.tvNextAppointLabel.setTextColor(requireContext().getColor(R.color.primary))
                
                binding.tvNextAppointName.text = getString(R.string.schedule_appointment_prompt)
                binding.tvNextAppointName.setTextColor(requireContext().getColor(R.color.text_primary))
                
                binding.tvNextAppointDate.text = getString(R.string.menu_request_appointment)
                binding.tvNextAppointDate.setTextColor(requireContext().getColor(R.color.primary))
                binding.ivNextAppointIcon.imageTintList = ColorStateList.valueOf(requireContext().getColor(R.color.white))
                binding.ivNextAppointIconContainer.setCardBackgroundColor(ColorStateList.valueOf(requireContext().getColor(R.color.primary)))

                binding.cardNextAppointment.setOnClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    findNavController().navigate(R.id.action_homeFragment_to_solicitarTurnoFragment)
                }
            }
        }

        viewModel.medicamentos.observe(viewLifecycleOwner) { meds ->
            binding.tvNoMeds.isVisible = meds.isEmpty()
            displayMedicamentos(meds)
        }

        viewModel.healthTipResId.observe(viewLifecycleOwner) { resId ->
            binding.tvHealthTip.text = getString(resId)
        }

        viewModel.healthStatus.observe(viewLifecycleOwner) { status ->
            binding.tvHealthStatus.text = status.status
            binding.tvHealthStatus.setTextColor(requireContext().getColor(status.colorRes))
            binding.ivHealthStatus.setImageResource(status.iconRes)
            binding.ivHealthStatus.imageTintList = android.content.res.ColorStateList.valueOf(requireContext().getColor(status.colorRes))
            binding.tvHealthStatusMsg.text = status.message
            
            if (status.status != "Normal") {
                val pulse = android.view.animation.AnimationUtils.loadAnimation(requireContext(), android.R.anim.fade_in).apply {
                    duration = 500
                    repeatCount = 3
                    repeatMode = android.view.animation.Animation.REVERSE
                }
                binding.ivHealthStatus.startAnimation(pulse)
            }
        }

        viewModel.healthScore.observe(viewLifecycleOwner) { score ->
            binding.tvHealthScore.text = getString(R.string.label_health_score_format, score)
            binding.cpHealthScore.setProgress(score, true)
            
            val color = when {
                score >= 80 -> R.color.success
                score >= 50 -> R.color.warning
                else -> R.color.error
            }
            binding.cpHealthScore.setIndicatorColor(requireContext().getColor(color))

            // Animación de pulso si el score es bajo
            if (score < 40) {
                binding.tvHealthScore.animate().scaleX(1.1f).scaleY(1.1f).setDuration(500).setInterpolator(android.view.animation.CycleInterpolator(1f)).start()
            }
        }

        viewModel.healthInsights.observe(viewLifecycleOwner) { insight ->
            if (insight.isNotEmpty()) {
                binding.cardInsight.visibility = View.VISIBLE
                binding.tvHealthInsight.text = insight
            } else {
                binding.cardInsight.visibility = View.GONE
            }
        }

        viewModel.weightRecords.observe(viewLifecycleOwner) { records ->
            val latest = records.lastOrNull()
            binding.tvHomeWeight.text = latest?.let { "${it.value}" } ?: "--"
        }

        viewModel.glucoseRecords.observe(viewLifecycleOwner) { records ->
            val latest = records.lastOrNull()
            binding.tvHomeGlucose.text = latest?.let { "${it.value.toInt()}" } ?: "--"
        }

        viewModel.bloodPressureRecords.observe(viewLifecycleOwner) { records ->
            val latest = records.lastOrNull()
            binding.tvHomePressure.text = latest?.let { "${it.value.toInt()}/${it.valueSecondary?.toInt()}" } ?: "--"
        }

        viewModel.waterRecords.observe(viewLifecycleOwner) { records ->
            val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
            val totalToday = records.filter { 
                java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(it.date)) == today
            }.sumOf { it.value.toInt() }
            
            binding.tvWaterCount.text = getString(R.string.water_intake_format, totalToday)
            binding.pbWater.progress = totalToday
        }

        viewModel.pdfFile.observe(viewLifecycleOwner) { file ->
            if (file != null) {
                sharePdf(file)
                viewModel.clearPdfState()
            }
        }
    }

    private fun handleSessionExpired() {
        if (userManager.token == null) return

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                offlineCacheManager.clearCache()
                userManager.logout()
                Toast.makeText(requireContext(), R.string.msg_session_expired, Toast.LENGTH_SHORT).show()
                findNavController().navigate(R.id.loginFragment, null, androidx.navigation.NavOptions.Builder()
                    .setPopUpTo(R.id.nav_graph, true)
                    .build())
            } catch (_: Exception) { }
        }
    }

    private fun checkPermissionsAndSendAlert() {
        val permissions = arrayOf(
            android.Manifest.permission.ACCESS_FINE_LOCATION,
            android.Manifest.permission.SEND_SMS
        )
        requestEmergencyPermissions.launch(permissions)
    }

    private fun triggerEmergency() {
        emergencyManager.sendEmergencyAlert { success, message ->
            if (success) {
                Snackbar.make(binding.root, message, Snackbar.LENGTH_INDEFINITE)
                    .setAction("LLAMAR") {
                        val phone = getString(R.string.emergency_phone_number)
                        val intent = Intent(Intent.ACTION_DIAL)
                        intent.data = "tel:$phone".toUri()
                        startActivity(intent)
                    }.show()
            } else {
                Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showMedicalIdDialog() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.title_medical_id))
            .setMessage("${getString(R.string.hint_name)}: ${userManager.getUser()?.nombre ?: getString(R.string.label_anonymous)}\n" +
                     "${getString(R.string.label_medical_id_blood)}\n" +
                     "${getString(R.string.label_medical_id_allergies)}\n" +
                     "${getString(R.string.label_medical_id_conditions)}\n" +
                     getString(R.string.label_medical_id_emergency))
            .setPositiveButton(getString(R.string.btn_close), null)
            .setNeutralButton(getString(R.string.btn_edit)) { _, _ ->
                findNavController().navigate(R.id.action_homeFragment_to_userProfileFragment)
            }
            .show()
    }

    private fun shareHealthSummary() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.title_health_summary)
            .setMessage(R.string.label_share_health_question)
            .setPositiveButton(R.string.label_share_pdf) { _, _ ->
                viewModel.generateHealthPdf(requireContext())
                Toast.makeText(context, getString(R.string.msg_generating_pdf), Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.label_share_text) { _, _ ->
                shareTextSummary()
            }
            .show()
    }

    private fun sharePdf(file: File) {
        val uri = FileProvider.getUriForFile(
            requireContext(),
            "${requireContext().packageName}.fileprovider",
            file
        )

        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, getString(R.string.label_share_via)))
    }

    private fun shareTextSummary() {
        val nextTurno = viewModel.nextTurno.value
        val meds = viewModel.medicamentos.value ?: emptyList()
        val user = userManager.getUser()
        
        val summary = StringBuilder()
        summary.append(getString(R.string.label_share_appointment_header)).append("\n")
        summary.append(getString(R.string.label_share_patient, user?.nombre ?: getString(R.string.label_anonymous))).append("\n\n")
        
        if (nextTurno != null) {
            val displayTime = DateUtils.formatDisplayTime(nextTurno.hora)
            val displayDate = DateUtils.formatDisplayDate(requireContext(), nextTurno.fecha)

            summary.append(getString(R.string.title_next_appointment)).append(":\n")
            summary.append("- ").append(getString(R.string.label_share_date, displayDate)).append("\n")
            summary.append("- ").append(getString(R.string.label_share_time, displayTime)).append("\n")
            summary.append("- ").append(getString(R.string.label_share_reason, nextTurno.especialidad ?: getString(R.string.label_default_specialty))).append("\n")
            summary.append("- ").append(getString(R.string.label_dr_prefix, nextTurno.doctor ?: getString(R.string.label_default_doctor))).append("\n\n")
        }
        
        if (meds.isNotEmpty()) {
            summary.append(getString(R.string.title_your_medications)).append(":\n")
            meds.forEach { med ->
                summary.append("- ").append(getString(R.string.label_medication_format, med.nombre, med.dosis))
                summary.append(": ${med.frecuencia}\n")
            }
        }
        
        // Add stats
        val w = viewModel.weightRecords.value?.lastOrNull()
        val g = viewModel.glucoseRecords.value?.lastOrNull()
        val p = viewModel.bloodPressureRecords.value?.lastOrNull()
        
        if (w != null || g != null || p != null) {
            summary.append("\n").append(getString(R.string.label_health_signs)).append(":\n")
            w?.let { summary.append("- ").append(getString(R.string.label_weight_unit)).append(": ${it.value} kg\n") }
            g?.let { summary.append("- ").append(getString(R.string.label_glucose_unit)).append(": ${it.value.toInt()} mg/dL\n") }
            p?.let { summary.append("- ").append(getString(R.string.label_pressure_unit)).append(": ${it.value.toInt()}/${it.valueSecondary?.toInt()} ").append(getString(R.string.label_unit_mmhg)).append("\n") }
        }

        summary.append("\n_").append(getString(R.string.app_name)).append("_")
        
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, summary.toString())
        }
        startActivity(Intent.createChooser(intent, getString(R.string.label_share_via)))
    }

    private fun displayMedicamentos(meds: List<Medicamento>) {
        val hasMeds = meds.isNotEmpty()
        binding.tvNoMeds.visibility = if (hasMeds) View.GONE else View.VISIBLE
        binding.lottieMeds.visibility = if (hasMeds) View.GONE else View.VISIBLE

        binding.layoutMedication.apply {
            val childrenToRemove = mutableListOf<View>()
            for (i in 0 until childCount) {
                val child = getChildAt(i)
                if (child.id != R.id.tvNoMeds && child.id != R.id.lottieMeds) {
                    childrenToRemove.add(child)
                }
            }
            childrenToRemove.forEach { removeView(it) }

            if (hasMeds) {
                meds.take(3).forEach { med ->
                    try {
                        val medView = LayoutInflater.from(context).inflate(R.layout.item_medication_home, this, false)
                        medView.findViewById<TextView>(R.id.tvMedName).text = getString(R.string.label_medication_format, med.nombre, med.dosis)
                        
                        val scheduleText = if (med.proximaToma.isNotBlank()) {
                            "${med.frecuencia} • ${getString(R.string.hint_med_next)}: ${med.proximaToma}\n${getString(R.string.label_stock, med.stockActual)}"
                        } else {
                            "${med.frecuencia} • ${getString(R.string.label_stock, med.stockActual)}"
                        }
                        medView.findViewById<TextView>(R.id.tvMedSchedule).text = scheduleText
                        
                        if (med.stockActual <= med.stockMinimo) {
                            medView.findViewById<TextView>(R.id.tvMedSchedule).setTextColor(android.graphics.Color.RED)
                        }
                        
                        medView.findViewById<View>(R.id.btnDeleteMed).visibility = View.GONE
                        val btnTomar = medView.findViewById<ImageView>(R.id.ivMedInfo)
                        btnTomar.setImageResource(android.R.drawable.checkbox_off_background)
                        btnTomar.setOnClickListener {
                            it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            btnTomar.animate().scaleX(1.3f).scaleY(1.3f).setDuration(200).withEndAction {
                                btnTomar.animate().scaleX(1f).scaleY(1f).setDuration(200).start()
                                btnTomar.setImageResource(android.R.drawable.checkbox_on_background)
                                btnTomar.imageTintList = ColorStateList.valueOf(requireContext().getColor(R.color.success))
                            }.start()

                            // Vibración Premium de éxito
                            val vibrator = requireContext().getSystemService(android.content.Context.VIBRATOR_SERVICE) as android.os.Vibrator
                            if (vibrator.hasVibrator()) {
                                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                                    vibrator.vibrate(android.os.VibrationEffect.createOneShot(50, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
                                } else {
                                    @Suppress("DEPRECATION")
                                    vibrator.vibrate(50)
                                }
                            }

                            viewModel.marcarComoTomado(med)
                            val doseTakenMsg = getString(R.string.msg_medication_saved) // Reuse or add new
                            Snackbar.make(binding.root, doseTakenMsg, Snackbar.LENGTH_SHORT).show()
                        }
                        
                        addView(medView)
                    } catch (_: Exception) { }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.syncAll()
        updateUI()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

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
class HomeFragment : Fragment(), android.speech.tts.TextToSpeech.OnInitListener {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    private val viewModel: HomeViewModel by viewModels()

    private var tts: android.speech.tts.TextToSpeech? = null
    private var isTtsReady = false

    @Inject
    lateinit var userManager: UserManager

    @Inject
    lateinit var imageStorageManager: ImageStorageManager

    @Inject
    lateinit var offlineCacheManager: OfflineCacheManager

    @Inject
    lateinit var preferenceManager: com.example.gestionturnosapp.data.local.PreferenceManager

    @Inject
    lateinit var emergencyManager: com.example.gestionturnosapp.util.EmergencyManager

    @Inject
    lateinit var smartAssistant: com.example.gestionturnosapp.util.SmartAssistant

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
        
        // Obtener respuesta contextual de la IA para hablarla
        val response = smartAssistant.generateResponse(
            query = cmd,
            turnos = viewModel.allTurnos.value ?: emptyList(),
            meds = viewModel.medicamentos.value ?: emptyList(),
            records = (viewModel.weightRecords.value ?: emptyList()) + (viewModel.glucoseRecords.value ?: emptyList()) + (viewModel.bloodPressureRecords.value ?: emptyList())
        )
        
        speak(response)

        when {
            cmd.contains("turno") || cmd.contains("cita") -> {
                if (cmd.contains("nuevo") || cmd.contains("agendar") || cmd.contains("solicitar")) {
                    findNavController().navigate(R.id.action_homeFragment_to_solicitarTurnoFragment)
                } else {
                    findNavController().navigate(R.id.action_homeFragment_to_turnosListFragment)
                }
            }
            cmd.contains("medicamento") || cmd.contains("pastilla") -> {
                findNavController().navigate(R.id.action_homeFragment_to_medicamentosFragment)
            }
            cmd.contains("perfil") -> {
                findNavController().navigate(R.id.action_homeFragment_to_userProfileFragment)
            }
            cmd.contains("ayuda") || cmd.contains("asistente") || cmd.contains("chat") -> {
                findNavController().navigate(R.id.action_homeFragment_to_chatFragment)
            }
            cmd.contains("agua") -> {
                viewModel.addWater(250)
                Snackbar.make(binding.root, getString(R.string.msg_voice_water_added), Snackbar.LENGTH_SHORT).show()
            }
            else -> {
                // Ya se habló la respuesta genérica de la IA arriba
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
        tts = android.speech.tts.TextToSpeech(requireContext(), this)
        setupUI()
        setupObservers()
        applyEntranceAnimations()
        startEmergencyPulse()
        startSubtleFloating()
    }

    private fun startSubtleFloating() {
        val anim = android.view.animation.TranslateAnimation(0f, 0f, 0f, -10f).apply {
            duration = 3000
            repeatMode = android.view.animation.Animation.REVERSE
            repeatCount = android.view.animation.Animation.INFINITE
            interpolator = android.view.animation.AccelerateDecelerateInterpolator()
        }
        binding.ivNextAppointIconContainer.startAnimation(anim)
    }

    override fun onInit(status: Int) {
        if (status == android.speech.tts.TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(java.util.Locale.getDefault())
            if (result != android.speech.tts.TextToSpeech.LANG_MISSING_DATA && result != android.speech.tts.TextToSpeech.LANG_NOT_SUPPORTED) {
                isTtsReady = true
            }
        }
    }

    private fun speak(text: String) {
        if (isTtsReady) {
            tts?.speak(text, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, null)
        }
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
        val views = listOf(
            binding.topBar,
            binding.cardNextAppointment,
            binding.cardSearch,
            binding.gridActions,
            binding.cardMedicalId,
            binding.cardHealthStatsHome,
            binding.cardWaterTracker
        )

        views.forEachIndexed { index, view ->
            view.alpha = 0f
            view.translationY = 40f
            view.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(600)
                .setStartDelay(100L * index)
                .setInterpolator(android.view.animation.DecelerateInterpolator())
                .start()
        }
            
        // FAB Spring Animation
        binding.fabVoiceAssistant.scaleX = 0f
        binding.fabVoiceAssistant.scaleY = 0f
        binding.fabVoiceAssistant.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(800)
            .setInterpolator(android.view.animation.OvershootInterpolator())
            .setStartDelay(800)
            .start()
    }

    private fun setupUI() {
        updateUI()

        binding.swipeRefresh.setOnRefreshListener {
            viewModel.refreshData()
        }

        val navigateTo = { actionId: Int, view: View ->
            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            view.animate()
                .scaleX(0.95f)
                .scaleY(0.95f)
                .setDuration(100)
                .withEndAction {
                    view.animate().scaleX(1f).scaleY(1f).setDuration(100).start()
                    findNavController().navigate(actionId)
                }
                .start()
        }

        binding.cardSearch.setOnClickListener { navigateTo(R.id.action_homeFragment_to_especialidadesFragment, it) }
        binding.cardSolicitarTurno.setOnClickListener { navigateTo(R.id.action_homeFragment_to_solicitarTurnoFragment, it) }
        binding.cardMisTurnos.setOnClickListener { navigateTo(R.id.action_homeFragment_to_turnosListFragment, it) }
        binding.cardEspecialidades.setOnClickListener { navigateTo(R.id.action_homeFragment_to_especialidadesFragment, it) }
        binding.cardMedication.setOnClickListener { navigateTo(R.id.action_homeFragment_to_medicamentosFragment, it) }
        binding.btnAddMedHome.setOnClickListener { navigateTo(R.id.action_homeFragment_to_medicamentosFragment, it) }
        binding.cardEstudios.setOnClickListener { navigateTo(R.id.action_homeFragment_to_estudiosFragment, it) }
        binding.cardChat.setOnClickListener { navigateTo(R.id.action_homeFragment_to_chatFragment, it) }
        
        binding.cardHealthStatsHome.setOnClickListener {
            navigateTo(R.id.action_homeFragment_to_healthStatsFragment, it)
        }

        binding.cardHomeProfile.setOnClickListener { 
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            val extras = androidx.navigation.fragment.FragmentNavigatorExtras(
                binding.cardHomeProfile to "profile_avatar_transition"
            )
            findNavController().navigate(R.id.action_homeFragment_to_userProfileFragment, null, null, extras)
        }

        binding.cardMedicalId.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            showMedicalIdDialog()
        }

        binding.btnToggleTheme.setOnClickListener {
            view?.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            findNavController().navigate(R.id.action_homeFragment_to_userProfileFragment)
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
        speak(getString(R.string.msg_voice_intro))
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
        viewModel.updateUserData()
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
        viewModel.user.observe(viewLifecycleOwner) { user ->
            user?.let {
                binding.tvIdBloodType.text = "${getString(R.string.label_medical_id_blood).split(":")[0]}: ${it.tipoSanguineo ?: "--"}"
                binding.tvIdAllergies.text = "${getString(R.string.label_medical_id_allergies).split(":")[0]}: ${it.alergias ?: getString(R.string.label_not_specified)}"
            }
        }

        viewModel.dynamicGreeting.observe(viewLifecycleOwner) { greeting ->
            binding.tvGreeting.text = greeting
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
                    val extras = androidx.navigation.fragment.FragmentNavigatorExtras(
                        binding.cardNextAppointment to "appointment_card_transition"
                    )
                    findNavController().navigate(R.id.action_homeFragment_to_turnoDetailFragment, bundle, null, extras)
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

        viewModel.healthStreak.observe(viewLifecycleOwner) { streak ->
            if (streak > 0) {
                binding.tvHealthStreak.isVisible = true
                val dayLabel = if (streak == 1) getString(R.string.day_singular) else getString(R.string.day_plural)
                binding.tvHealthStreak.text = getString(R.string.label_streak_format, streak, dayLabel)
                // Animación de entrada para la racha
                binding.tvHealthStreak.scaleX = 0f
                binding.tvHealthStreak.scaleY = 0f
                binding.tvHealthStreak.animate().scaleX(1.1f).scaleY(1.1f).setDuration(300).withEndAction {
                    binding.tvHealthStreak.animate().scaleX(1f).scaleY(1f).setDuration(100).start()
                }.start()
            } else {
                binding.tvHealthStreak.isVisible = false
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
        val user = userManager.getUser()
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.title_medical_id))
            .setMessage("${getString(R.string.hint_name)}: ${user?.nombre ?: getString(R.string.label_anonymous)}\n" +
                     "${getString(R.string.label_medical_id_blood).split(":")[0]}: ${user?.tipoSanguineo ?: "--"}\n" +
                     "${getString(R.string.label_medical_id_allergies).split(":")[0]}: ${user?.alergias ?: getString(R.string.label_not_specified)}\n" +
                     "${getString(R.string.label_medical_id_conditions).split(":")[0]}: ${user?.condiciones ?: getString(R.string.label_not_specified)}\n" +
                     "${getString(R.string.title_emergency_contact)}: ${user?.contactoEmergencia ?: preferenceManager.getTrustedContact() ?: getString(R.string.label_not_specified)}")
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
        tts?.stop()
        tts?.shutdown()
        _binding = null
    }
}

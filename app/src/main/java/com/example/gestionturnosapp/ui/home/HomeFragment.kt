package com.example.gestionturnosapp.ui.home

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.speech.RecognizerIntent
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import coil.load
import coil.transform.CircleCropTransformation
import com.example.gestionturnosapp.R
import com.example.gestionturnosapp.data.UserManager
import com.example.gestionturnosapp.data.local.ImageStorageManager
import com.example.gestionturnosapp.databinding.FragmentHomeBinding
import com.example.gestionturnosapp.util.DateUtils
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.transition.MaterialFadeThrough
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

@AndroidEntryPoint
class HomeFragment : Fragment(), android.speech.tts.TextToSpeech.OnInitListener {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    private val viewModel: HomeViewModel by viewModels()

    @Inject lateinit var userManager: UserManager
    @Inject lateinit var imageStorageManager: ImageStorageManager
    @Inject lateinit var smartAssistant: com.example.gestionturnosapp.util.SmartAssistant

    private var tts: android.speech.tts.TextToSpeech? = null
    private var isTtsReady = false

    private val voiceLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val spokenText = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.get(0)
            spokenText?.let { processVoiceCommand(it) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enterTransition = MaterialFadeThrough()
        exitTransition = MaterialFadeThrough()
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        tts = android.speech.tts.TextToSpeech(requireContext(), this)
        setupUI()
        observeUiState()
        applyEntranceAnimations()
    }

    private fun setupUI() {
        binding.swipeRefresh.setOnRefreshListener { viewModel.refreshData() }

        val navigateTo = { actionId: Int, view: View, bundle: Bundle? ->
            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            findNavController().navigate(actionId, bundle)
        }

        binding.cardSolicitarTurno.setOnClickListener { navigateTo(R.id.action_homeFragment_to_solicitarTurnoFragment, it, null) }
        binding.cardMisTurnos.setOnClickListener { navigateTo(R.id.action_homeFragment_to_turnosListFragment, it, null) }
        binding.cardMedication.setOnClickListener { navigateTo(R.id.action_homeFragment_to_medicamentosFragment, it, null) }
        binding.btnAddMedHome.setOnClickListener { navigateTo(R.id.action_homeFragment_to_medicamentosFragment, it, null) }
        
        binding.cardHealthStatsHome.setOnClickListener { navigateTo(R.id.action_homeFragment_to_healthStatsFragment, it, null) }
        binding.btnQuickSymptom.setOnClickListener { navigateTo(R.id.action_homeFragment_to_healthStatsFragment, it, null) }

        binding.cardHomeProfile.setOnClickListener { 
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            val extras = androidx.navigation.fragment.FragmentNavigatorExtras(binding.cardHomeProfile to "profile_avatar_transition")
            findNavController().navigate(R.id.action_homeFragment_to_userProfileFragment, null, null, extras)
        }

        binding.fabVoiceAssistant.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            startVoiceRecognition()
        }
    }

    private fun observeUiState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    updateHeader(state)
                    updateNextAppointment(state)
                    updateHealthStats(state)
                    updateMedication(state)
                    
                    binding.swipeRefresh.isRefreshing = false
                    binding.shimmerHome.isVisible = state.isLoading
                    
                    state.errorMessage?.let {
                        Snackbar.make(binding.root, it, Snackbar.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    private fun updateHeader(state: HomeUiState) {
        binding.tvGreeting.text = getString(R.string.greeting_morning, state.userName)
        binding.tvHealthScore.text = "${state.healthScore}% Salud"
        binding.cpHealthScore.setProgress(state.healthScore, true)
        binding.tvHealthStreak.text = "🔥 ${state.healthStreak} días"
        binding.tvHealthStreak.isVisible = state.healthStreak > 0
        
        val avatar = imageStorageManager.getProfileImageUri()
        binding.ivUserAvatar.load(avatar) {
            transformations(CircleCropTransformation())
            placeholder(R.drawable.ic_nav_profile)
        }
    }

    private fun updateNextAppointment(state: HomeUiState) {
        val next = state.nextTurno
        if (next != null) {
            binding.tvNextAppointName.text = "${next.especialidad} - ${next.doctor}"
            binding.tvNextAppointDate.text = "${DateUtils.formatDisplayDate(requireContext(), next.fecha)} • ${DateUtils.formatDisplayTime(next.hora)}"
            binding.cardNextAppointment.setOnClickListener {
                val bundle = Bundle().apply {
                    putString("TURNO_ID", next.id)
                    putString("PACIENTE_NOMBRE", next.pacienteNombre)
                    putString("TURNO_FECHA", next.fecha)
                    putString("TURNO_HORA", next.hora)
                    putString("TURNO_MOTIVO", next.motivo)
                    putString("TURNO_ESTADO", next.estado)
                }
                findNavController().navigate(R.id.action_homeFragment_to_turnoDetailFragment, bundle)
            }
        } else {
            binding.tvNextAppointName.text = getString(R.string.no_upcoming_appointments)
            binding.tvNextAppointDate.text = getString(R.string.menu_request_appointment)
            binding.cardNextAppointment.setOnClickListener {
                findNavController().navigate(R.id.action_homeFragment_to_solicitarTurnoFragment)
            }
        }
    }

    private fun updateHealthStats(state: HomeUiState) {
        binding.tvHomeWeight.text = state.weightRecords.lastOrNull()?.value?.toString() ?: "--"
        binding.tvHomeGlucose.text = state.glucoseRecords.lastOrNull()?.value?.toInt()?.toString() ?: "--"
        binding.tvHomePressure.text = state.pressureRecords.lastOrNull()?.let { "${it.value.toInt()}/${it.valueSecondary?.toInt()}" } ?: "--"
        
        state.healthStatus?.let {
            binding.tvHealthStatus.text = it.status
            binding.tvHealthStatus.setTextColor(requireContext().getColor(it.colorRes))
            binding.ivHealthStatus.setImageResource(it.iconRes)
            binding.ivHealthStatus.imageTintList = ColorStateList.valueOf(requireContext().getColor(it.colorRes))
            binding.tvHealthStatusMsg.text = it.message
        }
        
        if (state.healthInsights.isNotEmpty()) {
            binding.cardInsight.isVisible = true
            binding.tvHealthInsight.text = state.healthInsights
        } else {
            binding.cardInsight.isVisible = false
        }
    }

    private fun updateMedication(state: HomeUiState) {
        binding.tvNoMeds.isVisible = state.medicamentos.isEmpty()
        binding.layoutMedication.apply {
            // Limpiar solo los items de medicación, no el título ni botón
            val viewsToRemove = mutableListOf<View>()
            for (i in 0 until childCount) {
                val child = getChildAt(i)
                if (child.id != R.id.tvNoMeds) viewsToRemove.add(child)
            }
            viewsToRemove.forEach { removeView(it) }

            state.medicamentos.take(3).forEach { med ->
                val medView = LayoutInflater.from(context).inflate(R.layout.item_medication_home, this, false)
                medView.findViewById<TextView>(R.id.tvMedName).text = med.nombre
                medView.findViewById<TextView>(R.id.tvMedSchedule).text = "${med.frecuencia} • Próxima: ${med.proximaToma}"
                
                val btnTomar = medView.findViewById<ImageView>(R.id.ivMedInfo)
                btnTomar.setOnClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    viewModel.marcarComoTomado(med)
                }
                addView(medView)
            }
        }
    }

    private fun startVoiceRecognition() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, java.util.Locale.getDefault())
        }
        try { voiceLauncher.launch(intent) } catch (e: Exception) { }
    }

    private fun processVoiceCommand(command: String) {
        val cmd = command.lowercase()
        // Implementación rápida de navegación por voz
        when {
            cmd.contains("turno") -> {
                speak(getString(R.string.navigating_to_appointments))
                findNavController().navigate(R.id.action_homeFragment_to_turnosListFragment)
            }
            cmd.contains("perfil") -> {
                speak(getString(R.string.navigating_to_profile))
                findNavController().navigate(R.id.action_homeFragment_to_userProfileFragment)
            }
            cmd.contains("salud") || cmd.contains("estadística") -> {
                speak(getString(R.string.navigating_to_stats))
                findNavController().navigate(R.id.action_homeFragment_to_healthStatsFragment)
            }
        }
    }

    private fun speak(text: String) {
        if (isTtsReady) {
            tts?.speak(text, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, null)
        }
    }

    private fun applyEntranceAnimations() {
        val views = listOf(binding.topBar, binding.cardNextAppointment, binding.gridActions, binding.cardHealthStatsHome, binding.cardMedication)
        views.forEachIndexed { index, view ->
            view.alpha = 0f
            view.translationY = 50f
            view.animate().alpha(1f).translationY(0f).setDuration(700).setStartDelay(100L * index).start()
        }
    }

    override fun onInit(status: Int) {
        if (status == android.speech.tts.TextToSpeech.SUCCESS) {
            tts?.language = java.util.Locale.getDefault()
            isTtsReady = true
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        tts?.shutdown()
        _binding = null
    }
}

package com.example.gestionturnosapp.ui.turnos

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.net.toUri
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.example.gestionturnosapp.R
import com.example.gestionturnosapp.data.UserManager
import com.example.gestionturnosapp.databinding.FragmentTurnoDetailBinding
import com.example.gestionturnosapp.notifications.ReminderManager
import com.example.gestionturnosapp.notifications.ReminderReceiver
import com.example.gestionturnosapp.util.DateUtils
import com.example.gestionturnosapp.data.model.Turno
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import java.util.Calendar
import javax.inject.Inject

@AndroidEntryPoint
class TurnoDetailFragment : Fragment() {

    private var _binding: FragmentTurnoDetailBinding? = null
    private val binding get() = _binding!!

    private val viewModel: TurnosListViewModel by activityViewModels()

    @Inject
    lateinit var userManager: UserManager

    @Inject
    lateinit var reminderManager: ReminderManager

    @Inject
    lateinit var offlineCacheManager: com.example.gestionturnosapp.data.local.OfflineCacheManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sharedElementEnterTransition = android.transition.TransitionInflater.from(requireContext())
            .inflateTransition(android.R.transition.move)
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentTurnoDetailBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Limpiar estados de éxito anteriores para evitar cierres automáticos por estados residuales
        if (savedInstanceState == null) {
            viewModel.resetState()
        }

        val id = arguments?.getString("TURNO_ID") ?: ""
        val transitionName = arguments?.getString("TRANSITION_NAME") ?: "appointment_card_transition"
        binding.cardDetail.transitionName = transitionName

        val fromNotification = arguments?.getBoolean("FROM_NOTIFICATION") ?: false

        if (fromNotification) {
            // Intentar encontrar el turno en el estado del ViewModel
            val turno = viewModel.uiState.value.allTurnos.find { it.id == id }
            if (turno != null) {
                setupUI(id, turno.pacienteNombre, turno.fecha, turno.hora, turno.motivo, turno.estado)
            } else {
                // Si no está, mostrar cargando y esperar (o podrías disparar un fetch específico)
                setupUI(id, getString(R.string.label_anonymous), "0000-00-00", "00:00", "...", "...")
            }
        } else {
            val paciente = arguments?.getString("PACIENTE_NOMBRE") ?: getString(R.string.label_anonymous)
            val fecha = arguments?.getString("TURNO_FECHA") ?: "0000-00-00"
            val hora = arguments?.getString("TURNO_HORA") ?: "00:00"
            val motivo = arguments?.getString("TURNO_MOTIVO") ?: getString(R.string.no_appointments)
            val estado = arguments?.getString("TURNO_ESTADO") ?: "Pendiente"
            setupUI(id, paciente, fecha, hora, motivo, estado)
        }

        observeUiState()
    }

    private fun setupUI(id: String, paciente: String, fecha: String, hora: String, motivo: String, estado: String) {
        binding.apply {
            tvDetailNombre.text = paciente
            
            // Llenar Badge de Fecha (Shared Element)
            try {
                val sdfInput = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                val date = sdfInput.parse(fecha)
                if (date != null) {
                    val cal = Calendar.getInstance()
                    cal.time = date
                    tvDetailDia.text = cal.get(Calendar.DAY_OF_MONTH).toString()
                    tvDetailMes.text = java.text.SimpleDateFormat("MMM", java.util.Locale.getDefault()).format(date).uppercase()
                }
            } catch (_: Exception) {}

            // Formatear hora para mostrar AM/PM siempre (Resiliente)
            val displayTime = DateUtils.formatDisplayTime(hora)
            val displayDate = DateUtils.formatDisplayDate(requireContext(), fecha)

            tvDetailFechaHora.text = getString(R.string.detail_date_time_format, displayDate, displayTime)
            tvDetailMotivo.text = motivo
            
            // Configurar Estado Visual
            val statusClean = estado.lowercase()
            val isCancelled = statusClean.contains("cancelado") || statusClean.contains("cancelled")
            
            tvDetailStatus.text = when {
                statusClean.contains("completado") || statusClean.contains("completed") -> getString(R.string.status_completed)
                isCancelled -> getString(R.string.status_cancelled)
                else -> getString(R.string.status_pending)
            }
            
            val statusBg = when {
                statusClean.contains("completado") || statusClean.contains("completed") -> R.drawable.bg_status_completed
                isCancelled -> R.drawable.bg_status_cancelled
                else -> R.drawable.bg_status_pending
            }
            tvDetailStatus.setBackgroundResource(statusBg)
            
            // Animación de pulso para el estado si está pendiente, o fade si está cancelado
            if (isCancelled) {
                binding.cardDetail.alpha = 0.8f
                binding.tvDetailTitle.alpha = 0.7f
            }

            btnCancelarTurno.visibility = if (statusClean.contains("pendiente") || statusClean.contains("pending")) {
                View.VISIBLE
            } else {
                View.GONE
            }

            btnReagendar.visibility = if (isCancelled) View.VISIBLE else View.GONE
            btnReagendar.setOnClickListener {
                if (isAdded && findNavController().currentDestination?.id == R.id.turnoDetailFragment) {
                    it.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                    findNavController().navigate(R.id.action_turnoDetailFragment_to_solicitarTurnoFragment)
                }
            }

            binding.toolbar.setNavigationOnClickListener {
                findNavController().popBackStack()
            }

            btnVolver.setOnClickListener {
                findNavController().popBackStack()
            }

            btnAddToCalendar.setOnClickListener {
                it.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                addToCalendar(paciente, fecha, hora, motivo)
            }

            btnShareTurno.setOnClickListener {
                it.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                shareTurno(paciente, fecha, hora, motivo)
            }

            btnOpenMap.setOnClickListener {
                it.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                openMap()
            }

            btnSetReminder.setOnClickListener {
                it.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                val turno = Turno(id, paciente, fecha, hora, motivo, estado)
                reminderManager.scheduleAppointmentReminder(turno)
                Snackbar.make(binding.root, R.string.msg_reminder_set, Snackbar.LENGTH_SHORT).show()
            }

            btnCancelarTurno.setOnClickListener {
                it.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.title_delete_appointment)
                    .setMessage(R.string.msg_delete_confirm)
                    .setPositiveButton(R.string.btn_delete) { _, _ ->
                        viewModel.eliminarTurno(id)
                    }
                    .setNegativeButton(R.string.btn_cancel, null)
                    .show()
            }
        }
    }

    private fun observeUiState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    binding.btnCancelarTurno.isEnabled = !state.isLoading
                    binding.btnVolver.isEnabled = !state.isLoading

                    if (state.isDeleteSuccessful) {
                        Snackbar.make(binding.root, R.string.msg_cancel_success, Snackbar.LENGTH_LONG)
                            .setAction(R.string.btn_schedule_appointment) {
                                if (isAdded && findNavController().currentDestination?.id == R.id.turnoDetailFragment) {
                                    findNavController().navigate(R.id.action_turnoDetailFragment_to_solicitarTurnoFragment)
                                }
                            }
                            .show()
                        viewModel.resetState()
                        findNavController().popBackStack()
                    }

                    state.errorMessage?.let { error ->
                        if (error.contains("401") || error.contains("token", true)) {
                            handleSessionExpired()
                        } else {
                            Snackbar.make(binding.root, error, Snackbar.LENGTH_LONG).show()
                        }
                        viewModel.resetState()
                    }
                }
            }
        }
    }

    private fun handleSessionExpired() {
        viewLifecycleOwner.lifecycleScope.launch {
            try { offlineCacheManager.clearCache() } catch (_: Exception) {}
            userManager.logout()
            Toast.makeText(requireContext(), getString(R.string.msg_session_expired), Toast.LENGTH_SHORT).show()
            findNavController().navigate(R.id.loginFragment, null, androidx.navigation.NavOptions.Builder()
                .setPopUpTo(R.id.nav_graph, true)
                .build())
        }
    }

    private fun shareTurno(paciente: String, fecha: String, hora: String, motivo: String) {
        val displayDate = DateUtils.formatDisplayDate(requireContext(), fecha)
        val displayTime = DateUtils.formatDisplayTime(hora)

        val message = "${getString(R.string.label_share_appointment_header)}\n" +
                "${getString(R.string.label_share_patient, paciente)}\n" +
                "${getString(R.string.label_share_date, displayDate)}\n" +
                "${getString(R.string.label_share_time, displayTime)}\n" +
                getString(R.string.label_share_reason, motivo)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, message)
        }
        startActivity(Intent.createChooser(intent, getString(R.string.label_share_via)))
    }

    private fun openMap() {
        val intent = Intent(Intent.ACTION_VIEW, "geo:0,0?q=Clinica+Salud+Activa".toUri())
        intent.setPackage("com.google.android.apps.maps")
        try { startActivity(intent) } catch (e: Exception) { 
            Snackbar.make(binding.root, R.string.msg_install_maps, Snackbar.LENGTH_SHORT).show()
        }
    }

    private fun addToCalendar(paciente: String, fecha: String, hora: String, motivo: String) {
        val cal = Calendar.getInstance()
        try {
            val d = fecha.split("-")
            val timeDate = DateUtils.parseTime(hora)

            if ((d.size == 3) && (timeDate != null)) {
                val timeCal = Calendar.getInstance()
                timeCal.time = timeDate
                
                cal.set(d[0].toInt(), d[1].toInt()-1, d[2].toInt(), 
                    timeCal.get(Calendar.HOUR_OF_DAY), timeCal.get(Calendar.MINUTE))

                val intent = Intent(Intent.ACTION_INSERT)
                    .setData(android.provider.CalendarContract.Events.CONTENT_URI)
                    .putExtra(android.provider.CalendarContract.Events.TITLE, getString(R.string.label_calendar_event_title, paciente))
                    .putExtra(android.provider.CalendarContract.Events.DESCRIPTION, getString(R.string.label_calendar_event_desc, motivo))
                    .putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, cal.timeInMillis)
                
                try {
                    startActivity(intent)
                } catch (_: Exception) {
                    Snackbar.make(binding.root, R.string.msg_no_calendar_app, Snackbar.LENGTH_LONG).show()
                }
            }
        } catch (e: Exception) {}
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

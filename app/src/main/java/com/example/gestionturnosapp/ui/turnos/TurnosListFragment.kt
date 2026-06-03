package com.example.gestionturnosapp.ui.turnos

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import com.example.gestionturnosapp.R
import com.example.gestionturnosapp.util.Resource
import com.example.gestionturnosapp.data.model.Turno
import com.example.gestionturnosapp.databinding.FragmentTurnosListBinding

import com.example.gestionturnosapp.data.local.OfflineCacheManager
import com.example.gestionturnosapp.data.UserManager
import com.google.android.material.transition.MaterialFadeThrough
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class TurnosListFragment : Fragment() {

    private var _binding: FragmentTurnosListBinding? = null
    private val binding get() = _binding!!

    private val viewModel: TurnosListViewModel by activityViewModels()
    private lateinit var adapter: TurnosAdapter

    @Inject
    lateinit var userManager: UserManager

    @Inject
    lateinit var offlineCacheManager: OfflineCacheManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enterTransition = MaterialFadeThrough()
        exitTransition = MaterialFadeThrough()
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentTurnosListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupRecyclerView()
        setupListeners()
        setupObservers()
        setupEmptyState()
        
        if (savedInstanceState == null) {
            viewModel.fetchTurnos()
        }
    }

    private fun setupEmptyState() {
        binding.layoutEmpty.apply {
            tvEmptyTitle.text = getString(R.string.title_no_appointments)
            tvEmptyMessage.text = getString(R.string.msg_no_appointments_desc)
            ivEmptyIcon.setImageResource(R.drawable.ic_nav_calendar)
            btnEmptyAction.isVisible = true
            btnEmptyAction.text = getString(R.string.btn_schedule_appointment)
            btnEmptyAction.setOnClickListener {
                findNavController().navigate(R.id.action_turnosListFragment_to_solicitarTurnoFragment)
            }
        }

        binding.layoutError.apply {
            tvEmptyTitle.text = getString(R.string.title_error_loading)
            tvEmptyMessage.text = getString(R.string.msg_error_loading_desc)
            ivEmptyIcon.setImageResource(android.R.drawable.stat_notify_error)
            btnEmptyAction.isVisible = true
            btnEmptyAction.text = getString(R.string.btn_retry)
            btnEmptyAction.setOnClickListener {
                viewModel.fetchTurnos()
            }
        }
    }

    private fun setupRecyclerView() {
        adapter = TurnosAdapter(
            onTurnoClick = { turno, itemBinding ->
                view?.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                val bundle = Bundle().apply {
                    putString("TURNO_ID", turno.id)
                    putString("PACIENTE_NOMBRE", turno.pacienteNombre)
                    putString("TURNO_FECHA", turno.fecha)
                    putString("TURNO_HORA", turno.hora)
                    putString("TURNO_MOTIVO", turno.motivo)
                    putString("TURNO_ESTADO", turno.estado)
                    putString("TRANSITION_NAME", itemBinding.root.transitionName)
                }
                val extras = androidx.navigation.fragment.FragmentNavigatorExtras(
                    itemBinding.root to itemBinding.root.transitionName
                )
                findNavController().navigate(R.id.action_turnosListFragment_to_turnoDetailFragment, bundle, null, extras)
            },
            onDeleteClick = { turno ->
                showDeleteConfirmationDialog(turno)
            }
        )
        binding.rvTurnos.adapter = adapter
    }

    private fun showDeleteConfirmationDialog(turno: Turno) {
        com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.title_delete_appointment))
            .setMessage(getString(R.string.msg_delete_confirm_with_name, turno.pacienteNombre))
            .setPositiveButton(getString(R.string.btn_delete)) { _, _ ->
                viewModel.eliminarTurno(turno.id)
            }
            .setNegativeButton(getString(R.string.btn_cancel), null)
            .show()
    }

    private fun setupListeners() {
        binding.fabAddTurno.setOnClickListener {
            it.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
            findNavController().navigate(R.id.action_turnosListFragment_to_solicitarTurnoFragment)
        }

        binding.swipeRefresh.setOnRefreshListener {
            binding.swipeRefresh.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
            viewModel.fetchTurnos()
        }

        binding.searchView.setOnQueryTextListener(object : androidx.appcompat.widget.SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String?): Boolean = false
            override fun onQueryTextChange(newText: String?): Boolean {
                viewModel.setSearchQuery(newText ?: "")
                return true
            }
        })

        binding.chipGroupFilters.setOnCheckedStateChangeListener { _, checkedIds ->
            val status = when (checkedIds.firstOrNull()) {
                R.id.chipPending -> "PENDIENTE"
                R.id.chipCompleted -> "COMPLETADO"
                else -> "TODOS"
            }
            viewModel.setFilterStatus(status)
        }
    }

    private fun setupObservers() {
        viewModel.filteredTurnos.observe(viewLifecycleOwner) { list ->
            adapter.submitList(list)
            binding.layoutEmpty.root.isVisible = list.isEmpty()
        }

        viewModel.turnosResource.observe(viewLifecycleOwner) { resource ->
            val isRefreshing = binding.swipeRefresh.isRefreshing
            
            if (resource is Resource.Loading && !isRefreshing) {
                binding.shimmerViewContainer.isVisible = true
                binding.shimmerViewContainer.startShimmer()
            } else {
                binding.shimmerViewContainer.stopShimmer()
                binding.shimmerViewContainer.isVisible = false
                binding.swipeRefresh.isRefreshing = false
            }
            
            when (resource) {
                is Resource.Error -> {
                    if (resource.message == "SESSION_EXPIRED") {
                        handleSessionExpired()
                    } else {
                        Toast.makeText(requireContext(), resource.message, Toast.LENGTH_SHORT).show()
                    }
                }
                else -> {}
            }
        }

        viewModel.deleteResource.observe(viewLifecycleOwner) { resource ->
            when (resource) {
                is Resource.Success -> {
                    Toast.makeText(requireContext(), R.string.msg_cancel_success, Toast.LENGTH_SHORT).show()
                    viewModel.resetDeleteState()
                }
                is Resource.Error -> {
                    Toast.makeText(requireContext(), resource.message, Toast.LENGTH_SHORT).show()
                    viewModel.resetDeleteState()
                }
                else -> {}
            }
        }
    }

    private fun handleSessionExpired() {
        userManager.logout()
        Toast.makeText(requireContext(), R.string.msg_session_expired, Toast.LENGTH_SHORT).show()
        findNavController().navigate(R.id.loginFragment, null, androidx.navigation.NavOptions.Builder()
            .setPopUpTo(R.id.nav_graph, true)
            .build())
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

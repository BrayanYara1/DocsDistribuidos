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

import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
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
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentTurnosListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupToolbar()
        setupRecyclerView()
        setupSwipeRefresh()
        setupSearchView()
        setupFilters()
        setupObservers()
        setupFab()
        
        viewModel.syncPendingTurnos()
        viewModel.fetchTurnos()
    }

    private fun setupToolbar() {
        // La Toolbar ahora se gestiona desde MainActivity para mayor consistencia en M3
    }

    private fun setupFilters() {
        // Restaurar estado del filtro
        when (viewModel.filterStatus.value) {
            "PENDIENTE" -> binding.chipPending.isChecked = true
            "COMPLETADO" -> binding.chipCompleted.isChecked = true
            else -> binding.chipAll.isChecked = true
        }

        binding.chipGroupFilters.setOnCheckedStateChangeListener { group, _ ->
            val status = when (group.checkedChipId) {
                R.id.chipPending -> "PENDIENTE"
                R.id.chipCompleted -> "COMPLETADO"
                else -> "TODOS"
            }
            viewModel.setFilterStatus(status)
        }
    }

    private fun setupSearchView() {
        // Restaurar estado si ya había una búsqueda en el ViewModel (compartido)
        val currentQuery = viewModel.searchQuery.value
        if (!currentQuery.isNullOrEmpty()) {
            binding.searchView.setQuery(currentQuery, false)
            binding.searchView.isIconified = false
        }

        binding.searchView.setOnQueryTextListener(object : androidx.appcompat.widget.SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String?): Boolean = false
            override fun onQueryTextChange(newText: String?): Boolean {
                viewModel.setSearchQuery(newText ?: "")
                return true
            }
        })
    }

    private fun setupRecyclerView() {
        adapter = TurnosAdapter(
            onTurnoClick = { turno, bindingItems ->
                view?.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                val bundle = Bundle().apply {
                    putString("TURNO_ID", turno.id)
                    putString("PACIENTE_NOMBRE", turno.pacienteNombre)
                    putString("TURNO_FECHA", turno.fecha)
                    putString("TURNO_HORA", turno.hora)
                    putString("TURNO_MOTIVO", turno.motivo)
                    putString("TURNO_ESTADO", turno.estado)
                }
                
                val extras = androidx.navigation.fragment.FragmentNavigatorExtras(
                    bindingItems.tvItemNombre to "patient_name_detail",
                    bindingItems.dateContainer to "date_container_shared"
                )
                
                findNavController().navigate(
                    R.id.action_turnosListFragment_to_turnoDetailFragment, 
                    bundle,
                    null,
                    extras
                )
            },
            onDeleteClick = { turno ->
                showDeleteConfirmation(turno)
            }
        )
        binding.rvTurnos.adapter = adapter
    }

    private fun setupSwipeRefresh() {
        binding.swipeRefresh.setOnRefreshListener {
            viewModel.fetchTurnos()
        }
        binding.swipeRefresh.setColorSchemeResources(R.color.primary)
    }

    private fun showDeleteConfirmation(turno: Turno) {
        com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.title_delete_appointment))
            .setMessage(getString(R.string.msg_delete_confirm_with_name, turno.pacienteNombre))
            .setPositiveButton(getString(R.string.btn_delete)) { _, _ ->
                view?.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                viewModel.eliminarTurno(turno.id)
            }
            .setNegativeButton(getString(R.string.btn_cancel), null)
            .show()
    }

    private fun setupObservers() {
        viewModel.turnoEliminadoExitosamente.observe(viewLifecycleOwner) { exito ->
            if (exito) {
                com.google.android.material.snackbar.Snackbar.make(
                    binding.root,
                    getString(R.string.msg_cancel_success),
                    com.google.android.material.snackbar.Snackbar.LENGTH_LONG
                ).show()
                viewModel.resetNavegacion()
            }
        }

        viewModel.filteredTurnos.observe(viewLifecycleOwner) { turnos ->
            adapter.submitList(turnos) {
                if (isAdded) binding.rvTurnos.scheduleLayoutAnimation()
            }
            
            val turnosResource = viewModel.turnosResource.value
            val isInitialListEmpty = turnosResource is Resource.Success && turnosResource.data.isEmpty()
            val noResultsFound = turnos.isEmpty() && !isInitialListEmpty && turnosResource is Resource.Success
            
            binding.layoutEmpty.root.isVisible = (turnos.isEmpty() && isInitialListEmpty)
            
            // Si no hay resultados de búsqueda pero sí hay turnos en total
            if (noResultsFound) {
                binding.layoutEmpty.root.isVisible = true
                binding.layoutEmpty.tvEmptyTitle.text = getString(R.string.no_appointments)
                binding.layoutEmpty.tvEmptyMessage.text = getString(R.string.dash_search_hint)
            } else if (isInitialListEmpty) {
                binding.layoutEmpty.root.isVisible = true
                binding.layoutEmpty.tvEmptyTitle.text = getString(R.string.no_appointments)
                binding.layoutEmpty.tvEmptyMessage.text = getString(R.string.msg_empty_appointments)
            } else {
                binding.layoutEmpty.root.isVisible = false
            }

            binding.swipeRefresh.isRefreshing = false
        }

        viewModel.turnosResource.observe(viewLifecycleOwner) { resource ->
            binding.shimmerViewContainer.isVisible = resource is Resource.Loading && !binding.swipeRefresh.isRefreshing
            if (resource is Resource.Loading && !binding.swipeRefresh.isRefreshing) {
                binding.shimmerViewContainer.startShimmer()
                binding.rvTurnos.isVisible = false
            } else {
                binding.shimmerViewContainer.stopShimmer()
                binding.rvTurnos.isVisible = true
            }

            when (resource) {
                is Resource.Loading -> {
                    if (!binding.swipeRefresh.isRefreshing) {
                        binding.progressBar.isVisible = true
                    }
                    binding.layoutError.root.isVisible = false
                    binding.layoutEmpty.root.isVisible = false
                }
                is Resource.Success<*> -> {
                    binding.progressBar.isVisible = false
                    binding.swipeRefresh.isRefreshing = false
                    binding.layoutError.root.isVisible = false
                    binding.layoutEmpty.root.isVisible = (resource.data as List<*>).isEmpty()
                }
                is Resource.Error -> {
                    binding.progressBar.isVisible = false
                    binding.swipeRefresh.isRefreshing = false
                    
                    val errorMessage = resource.message
                    if (errorMessage.contains("401") || 
                        errorMessage.contains("token", true) || 
                        errorMessage.contains("SESSION_EXPIRED")) {
                        handleSessionExpired()
                        return@observe
                    }

                    if (adapter.currentList.isEmpty()) {
                        binding.layoutError.root.isVisible = true
                        binding.layoutError.tvEmptyTitle.text = getString(R.string.error_connection)
                        binding.layoutError.tvEmptyMessage.text = errorMessage
                        binding.layoutError.btnEmptyAction.isVisible = true
                        binding.layoutError.btnEmptyAction.text = getString(R.string.btn_retry)
                        binding.layoutError.btnEmptyAction.setOnClickListener { viewModel.fetchTurnos() }
                        binding.layoutEmpty.root.isVisible = false
                    } else {
                        com.google.android.material.snackbar.Snackbar.make(
                            binding.root,
                            errorMessage,
                            com.google.android.material.snackbar.Snackbar.LENGTH_LONG
                        ).show()
                    }
                }
                is Resource.Idle -> {
                    binding.progressBar.isVisible = false
                    binding.swipeRefresh.isRefreshing = false
                }
            }
        }
    }

    private fun handleSessionExpired() {
        if (userManager.token == null) return // Ya se está procesando el logout

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                offlineCacheManager.clearCache()
                userManager.logout()
                Toast.makeText(requireContext(), R.string.msg_session_expired, Toast.LENGTH_SHORT).show()
                findNavController().navigate(R.id.loginFragment, null, androidx.navigation.NavOptions.Builder()
                    .setPopUpTo(R.id.nav_graph, true)
                    .build())
            } catch (_: Exception) {
                // Navegación fallida o contexto perdido, al menos el usuario ya está deslogueado
            }
        }
    }

    private fun setupFab() {
        binding.fabAddTurno.setOnClickListener {
            it.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
            findNavController().navigate(R.id.action_turnosListFragment_to_solicitarTurnoFragment)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

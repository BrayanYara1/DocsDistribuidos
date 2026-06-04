package com.example.gestionturnosapp

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.AppBarConfiguration
import androidx.navigation.ui.setupWithNavController
import com.example.gestionturnosapp.data.local.PreferenceManager
import com.example.gestionturnosapp.data.UserManager
import com.example.gestionturnosapp.data.remote.ApiService
import com.example.gestionturnosapp.databinding.ActivityMainBinding
import com.example.gestionturnosapp.util.NetworkMonitor
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private var navController: NavController? = null

    @Inject
    lateinit var networkMonitor: NetworkMonitor

    @Inject
    lateinit var userManager: UserManager

    @Inject
    lateinit var apiService: ApiService

    @Inject
    lateinit var preferenceManager: PreferenceManager

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        
        // Configuración de UI insets
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }
        
        // Aplicar Modo Privacidad
        if (preferenceManager.isPrivacyModeEnabled()) {
            window.setFlags(
                android.view.WindowManager.LayoutParams.FLAG_SECURE,
                android.view.WindowManager.LayoutParams.FLAG_SECURE
            )
        }

        setupNavigation()
        
        observeNetworkStatus()
        observeUserAndSyncFcm()
        pedirPermisoNotificaciones()
        handleIntent(intent)
        setupWorkManagerSync()
        applyInsets()
    }

    private fun applyInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.toolbar.updatePadding(top = systemBars.top)
            binding.bottomNavigation.updatePadding(bottom = systemBars.bottom)
            insets
        }
    }

    private fun observeUserAndSyncFcm() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                userManager.userState.collect { user ->
                    if (user != null) {
                        sincronizarFcmToken()
                    }
                }
            }
        }
    }

    private fun setupNavigation() {
        val navHostFragment = supportFragmentManager
            .findFragmentById(R.id.nav_host_fragment) as? NavHostFragment ?: return
            
        val controller = navHostFragment.navController
        navController = controller

        val appBarConfiguration = AppBarConfiguration(
            setOf(R.id.welcomeFragment, R.id.homeFragment, R.id.turnosListFragment, R.id.userProfileFragment, R.id.especialidadesFragment)
        )
        
        binding.toolbar.setupWithNavController(controller, appBarConfiguration)
        binding.bottomNavigation.setupWithNavController(controller)

        controller.addOnDestinationChangedListener { _, destination, _ ->
            // Visibilidad del BottomNav
            val showBottomNav = when (destination.id) {
                R.id.homeFragment, R.id.userProfileFragment, R.id.turnosListFragment, R.id.especialidadesFragment -> true
                else -> false
            }
            
            // Visibilidad del Toolbar
            val showToolbar = when (destination.id) {
                R.id.welcomeFragment, R.id.loginFragment, R.id.registerFragment, R.id.verifyAccountFragment, R.id.homeFragment, R.id.userProfileFragment -> false
                else -> true
            }

            updateBottomNavVisibility(showBottomNav)
            binding.toolbar.visibility = if (showToolbar) View.VISIBLE else View.GONE
        }
    }

    private fun updateBottomNavVisibility(visible: Boolean) {
        val targetVisibility = if (visible) View.VISIBLE else View.GONE
        if (binding.bottomNavigation.visibility != targetVisibility) {
            if (visible) {
                binding.bottomNavigation.visibility = View.VISIBLE
                binding.bottomNavigation.alpha = 0f
                val height = if (binding.bottomNavigation.height > 0) binding.bottomNavigation.height.toFloat() else 200f
                binding.bottomNavigation.translationY = height
                binding.bottomNavigation.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(300)
                    .start()
            } else {
                val height = if (binding.bottomNavigation.height > 0) binding.bottomNavigation.height.toFloat() else 200f
                binding.bottomNavigation.animate()
                    .alpha(0f)
                    .translationY(height)
                    .setDuration(300)
                    .withEndAction { 
                        binding.bottomNavigation.visibility = View.GONE 
                    }
                    .start()
            }
        }
    }

    private fun setupWorkManagerSync() {
        try {
            val constraints = androidx.work.Constraints.Builder()
                .setRequiredNetworkType(androidx.work.NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()

            val syncRequest = androidx.work.PeriodicWorkRequestBuilder<com.example.gestionturnosapp.util.SyncWorker>(
                15, java.util.concurrent.TimeUnit.MINUTES
            )
            .setConstraints(constraints)
            .build()

            androidx.work.WorkManager.getInstance(this).enqueueUniquePeriodicWork(
                "PeriodicHealthSync",
                androidx.work.ExistingPeriodicWorkPolicy.KEEP,
                syncRequest
            )
        } catch (e: Exception) {
            Log.e("MainActivity", "WorkManager sync setup failed", e)
        }
    }

    private fun observeNetworkStatus() {
        networkMonitor.isOnline
            .onEach { isOnline ->
                binding.tvOfflineBanner.visibility = if (isOnline) View.GONE else View.VISIBLE
            }
            .launchIn(lifecycleScope)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent) {
        val type = intent.getStringExtra("TYPE") ?: intent.getStringExtra("type") ?: return
        val navTo = intent.getStringExtra("NAVIGATE_TO")
        
        if (userManager.getUser() == null) return

        when (type.lowercase()) {
            "chat" -> navController?.navigate(R.id.chatFragment)
            "turno", "medicamento" -> {
                if (navTo == "TURNO_DETAIL") {
                    val turnoId = intent.getStringExtra("TURNO_ID")
                    val bundle = Bundle().apply { putString("TURNO_ID", turnoId) }
                    navController?.navigate(R.id.turnoDetailFragment, bundle)
                } else {
                    navController?.navigate(R.id.turnosListFragment)
                }
            }
            "new_appointment" -> navController?.navigate(R.id.solicitarTurnoFragment)
            "emergency" -> navController?.navigate(R.id.homeFragment)
        }
    }

    private fun sincronizarFcmToken() {
        if (userManager.getUser() == null) return

        try {
            com.google.firebase.messaging.FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val token = task.result
                    userManager.saveFcmToken(token)
                    
                    if (!userManager.isFcmSynced()) {
                        lifecycleScope.launch {
                            try {
                                apiService.updateFcmToken(mapOf("token" to token))
                                userManager.markFcmAsSynced()
                                Log.d("FCM", "Token synced successfully")
                            } catch (e: Exception) {
                                Log.e("FCM", "Sync error", e)
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("MainActivity", "FCM token sync failed", e)
        }
    }

    private fun pedirPermisoNotificaciones() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        return navController?.navigateUp() ?: super.onSupportNavigateUp()
    }
}

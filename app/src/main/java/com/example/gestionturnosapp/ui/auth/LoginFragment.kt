package com.example.gestionturnosapp.ui.auth

import android.os.Bundle
import android.util.Patterns
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.example.gestionturnosapp.R
import com.example.gestionturnosapp.data.UserManager
import com.example.gestionturnosapp.data.local.PreferenceManager
import com.example.gestionturnosapp.util.Resource
import com.example.gestionturnosapp.databinding.FragmentLoginBinding
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class LoginFragment : Fragment() {

    private var _binding: FragmentLoginBinding? = null
    private val binding get() = _binding!!

    private val viewModel: AuthViewModel by viewModels()

    @Inject
    lateinit var userManager: UserManager

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentLoginBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupObservers()
        setupListeners()
        checkBiometricAvailability()
    }

    private fun checkBiometricAvailability() {
        val hasToken = userManager.token != null
        val isBiometricEnabled = PreferenceManager.isBiometricEnabled(requireContext())
        
        val biometricManager = BiometricManager.from(requireContext())
        val canAuthenticate = biometricManager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        
        if (canAuthenticate == BiometricManager.BIOMETRIC_SUCCESS && hasToken && isBiometricEnabled) {
            binding.btnBiometricLogin.visibility = View.VISIBLE
            showBiometricPrompt()
        } else {
            binding.btnBiometricLogin.visibility = View.GONE
        }
    }

    private fun showBiometricPrompt() {
        val executor = ContextCompat.getMainExecutor(requireContext())
        val biometricPrompt = BiometricPrompt(this, executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    // No hacemos nada, el usuario puede loguearse manualmente
                }

                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    findNavController().navigate(R.id.action_loginFragment_to_homeFragment)
                }

                override fun onAuthenticationFailed() {
                    super.onAuthenticationFailed()
                }
            })

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(getString(R.string.title_biometric_login))
            .setSubtitle(getString(R.string.subtitle_biometric_login))
            .setNegativeButtonText(getString(R.string.btn_use_password))
            .build()

        biometricPrompt.authenticate(promptInfo)
    }

    private fun setupListeners() {
        binding.btnBiometricLogin.setOnClickListener {
            showBiometricPrompt()
        }
        // Enlace bidireccional manual (sin DataBinding para mayor control)
        binding.etEmail.doAfterTextChanged { 
            viewModel.loginEmail.value = it.toString()
            binding.tilEmail.error = null 
        }
        binding.etPassword.doAfterTextChanged { 
            viewModel.loginPassword.value = it.toString()
            binding.tilPassword.error = null 
        }

        binding.btnLogin.setOnClickListener {
            viewModel.login()
        }

        binding.tvGoToRegister.setOnClickListener {
            findNavController().navigate(R.id.action_loginFragment_to_registerFragment)
        }
    }

    private fun setupObservers() {
        viewModel.isLoginValid.observe(viewLifecycleOwner) { isValid ->
            binding.btnLogin.isEnabled = isValid
            // Opción: Cambiar opacidad del botón si no es válido
            binding.btnLogin.alpha = if (isValid) 1.0f else 0.5f
        }

        viewModel.authState.observe(viewLifecycleOwner) { resource ->
            when (resource) {
                is Resource.Loading -> {
                    binding.progressBar.isVisible = true
                    binding.btnLogin.isEnabled = false
                }
                is Resource.Success<*> -> {
                    binding.progressBar.isVisible = false
                    binding.btnLogin.isEnabled = true
                    viewModel.resetAuthState() // Limpiar estado para evitar re-navegación
                    findNavController().navigate(R.id.action_loginFragment_to_homeFragment)
                }
                is Resource.Error -> {
                    binding.progressBar.isVisible = false
                    binding.btnLogin.isEnabled = true
                    Toast.makeText(requireContext(), resource.message, Toast.LENGTH_LONG).show()
                }
                else -> {
                    binding.progressBar.isVisible = false
                    binding.btnLogin.isEnabled = true
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

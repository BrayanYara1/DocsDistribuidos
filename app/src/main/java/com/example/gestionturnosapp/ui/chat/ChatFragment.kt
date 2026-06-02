package com.example.gestionturnosapp.ui.chat

import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.example.gestionturnosapp.R
import com.example.gestionturnosapp.util.Resource
import com.example.gestionturnosapp.data.model.Mensaje
import com.example.gestionturnosapp.data.UserManager
import com.example.gestionturnosapp.databinding.FragmentChatBinding
import dagger.hilt.android.AndroidEntryPoint
import java.util.Locale
import android.speech.RecognizerIntent
import android.content.Intent

@AndroidEntryPoint
class ChatFragment : Fragment(), TextToSpeech.OnInitListener {

    private var _binding: FragmentChatBinding? = null
    private val binding get() = _binding!!

    private val viewModel: ChatViewModel by viewModels()
    private lateinit var adapter: ChatAdapter
    private var tts: TextToSpeech? = null
    private var isTtsEnabled = false

    @javax.inject.Inject
    lateinit var userManager: UserManager

    private val speechLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val spokenText = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.get(0)
            if (!spokenText.isNullOrBlank()) {
                binding.etMessage.setText(spokenText)
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentChatBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        tts = TextToSpeech(requireContext(), this)
        
        setupRecyclerView()
        setupListeners()
        setupObservers()
        viewModel.fetchMensajes()
    }

    private fun setupRecyclerView() {
        adapter = ChatAdapter()
        binding.rvChat.adapter = adapter
    }

    private fun setupListeners() {
        binding.toolbar.setNavigationOnClickListener {
            findNavController().navigateUp()
        }

        binding.btnSend.setOnClickListener {
            val text = binding.etMessage.text.toString().trim()
            if (text.isNotEmpty()) {
                viewModel.enviarMensaje(text)
                binding.etMessage.text?.clear()
            }
        }

        binding.btnVoice.setOnClickListener {
            startVoiceRecognition()
        }
    }

    private fun startVoiceRecognition() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Dime cómo te sientes...")
        }
        try {
            speechLauncher.launch(intent)
        } catch (e: Exception) {
            Toast.makeText(context, "Tu dispositivo no soporta reconocimiento de voz", Toast.LENGTH_SHORT).show()
        }
    }

    private fun setupObservers() {
        viewModel.isAiAssistantMode.observe(viewLifecycleOwner) { isAi ->
            binding.toolbar.title = if (isAi) "Asistente Inteligente" else "Chat Médico"
            binding.tvTypingIndicator.text = if (isAi) "El asistente está analizando..." else "El doctor está escribiendo..."
        }

        viewModel.mensajes.observe(viewLifecycleOwner) { resource ->
            binding.progressBar.isVisible = resource is Resource.Loading && adapter.currentList.isEmpty()
            
            when (resource) {
                is Resource.Success<List<Mensaje>> -> {
                    val isNewMessage = resource.data.size > adapter.itemCount
                    adapter.submitList(resource.data) {
                        binding.rvChat.scrollToPosition(adapter.itemCount - 1)
                        
                        // Si el último mensaje es del DOCTOR y es nuevo, lo leemos
                        if (isNewMessage && resource.data.isNotEmpty()) {
                            val lastMsg = resource.data.last()
                            if (lastMsg.remitente == "DOCTOR" && isTtsEnabled) {
                                speak(lastMsg.texto)
                            }
                        }
                    }
                    binding.layoutEmptyChat.isVisible = resource.data.isEmpty()
                }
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

        viewModel.isDoctorTyping.observe(viewLifecycleOwner) { isTyping ->
            binding.tvTypingIndicator.isVisible = isTyping
            if (isTyping) {
                binding.rvChat.scrollToPosition(adapter.itemCount - 1)
            }
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(Locale("es", "ES"))
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                Toast.makeText(requireContext(), "Lenguaje TTS no soportado", Toast.LENGTH_SHORT).show()
            } else {
                isTtsEnabled = true
            }
        }
    }

    private fun speak(text: String) {
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, null)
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
        tts?.stop()
        tts?.shutdown()
        _binding = null
    }
}

package com.example.gestionturnosapp.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.example.gestionturnosapp.R
import com.example.gestionturnosapp.data.UserManager
import com.example.gestionturnosapp.data.local.OfflineCacheManager
import com.example.gestionturnosapp.data.local.PreferenceManager
import com.example.gestionturnosapp.databinding.FragmentSettingsBinding
import com.example.gestionturnosapp.util.BiometricHelper
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class SettingsFragment : Fragment() {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!

    @Inject
    lateinit var preferenceManager: PreferenceManager

    @Inject
    lateinit var userManager: UserManager

    @Inject
    lateinit var offlineCacheManager: OfflineCacheManager

    @Inject
    lateinit var backupManager: com.example.gestionturnosapp.util.BackupManager

    @Inject
    lateinit var reminderManager: com.example.gestionturnosapp.notifications.ReminderManager

    private val exportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        uri?.let {
            if (backupManager.exportDatabase(it)) {
                Snackbar.make(binding.root, getString(R.string.msg_backup_success), Snackbar.LENGTH_LONG).show()
            } else {
                Snackbar.make(binding.root, getString(R.string.msg_backup_error), Snackbar.LENGTH_LONG).show()
            }
        }
    }

    private val importLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.title_restore_data))
                .setMessage(getString(R.string.msg_restore_confirm))
                .setPositiveButton(getString(R.string.btn_import)) { _, _ ->
                    if (backupManager.importDatabase(it)) {
                        android.os.Process.killProcess(android.os.Process.myPid())
                    }
                }
                .setNegativeButton(getString(R.string.btn_cancel), null)
                .show()
        }
    }

    private val pickContactLauncher = registerForActivityResult(ActivityResultContracts.PickContact()) { uri ->
        uri?.let { contactUri ->
            val projection = arrayOf(android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER)
            requireContext().contentResolver.query(contactUri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val phoneIndex = cursor.getColumnIndex(android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER)
                    if (phoneIndex != -1) {
                        val number = cursor.getString(phoneIndex)
                        preferenceManager.setTrustedContact(number)
                        Snackbar.make(binding.root, getString(R.string.msg_contact_saved), Snackbar.LENGTH_SHORT).show()
                    } else {
                        // El contacto podría no tener teléfono en la URI base, intentar buscar por ID
                        val idIndex = cursor.getColumnIndex(android.provider.ContactsContract.Contacts._ID)
                        val contactId = cursor.getString(idIndex)
                        fetchPhoneNumber(contactId)
                    }
                }
            }
        }
    }

    private fun fetchPhoneNumber(contactId: String) {
        val phoneCursor = requireContext().contentResolver.query(
            android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            null,
            android.provider.ContactsContract.CommonDataKinds.Phone.CONTACT_ID + " = ?",
            arrayOf(contactId),
            null
        )
        phoneCursor?.use {
            if (it.moveToFirst()) {
                val number = it.getString(it.getColumnIndexOrThrow(android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER))
                preferenceManager.setTrustedContact(number)
                Snackbar.make(binding.root, getString(R.string.msg_contact_saved), Snackbar.LENGTH_SHORT).show()
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupToolbar()
        setupUI()
        applyAnimations()
    }

    private fun setupToolbar() {
        binding.toolbar.setNavigationOnClickListener {
            findNavController().navigateUp()
        }
    }

    private fun setupUI() {
        // Inicializar Switches sin disparar listeners
        binding.switchNotifications.setOnCheckedChangeListener(null)
        binding.switchNotifications.isChecked = preferenceManager.areNotificationsEnabled()
        
        binding.switchDarkMode.setOnCheckedChangeListener(null)
        binding.switchDarkMode.isChecked = preferenceManager.isDarkMode()

        // BIOMETRÍA
        val isBiometricAvailable = BiometricHelper.isBiometricAvailable(requireContext())
        binding.layoutBiometric.isVisible = isBiometricAvailable
        if (isBiometricAvailable) {
            binding.switchBiometric.setOnCheckedChangeListener(null)
            binding.switchBiometric.isChecked = preferenceManager.isBiometricEnabled()
            binding.switchBiometric.setOnCheckedChangeListener { _, isChecked ->
                preferenceManager.setBiometricEnabled(isChecked)
                val msg = if (isChecked) getString(R.string.msg_biometric_enabled) else getString(R.string.msg_biometric_disabled)
                Snackbar.make(binding.root, msg, Snackbar.LENGTH_SHORT).show()
            }
        }

        // LISTENERS
        binding.switchNotifications.setOnCheckedChangeListener { _, isChecked ->
            preferenceManager.setNotificationsEnabled(isChecked)
            val msg = if (isChecked) getString(R.string.msg_notifications_on) else getString(R.string.msg_notifications_off)
            Snackbar.make(binding.root, msg, Snackbar.LENGTH_SHORT).show()
        }

        binding.switchDarkMode.setOnCheckedChangeListener { _, isChecked ->
            preferenceManager.setDarkMode(isChecked)
            // El cambio de tema recreará la actividad automáticamente
        }

        // PRIVACIDAD
        binding.switchPrivacy.setOnCheckedChangeListener(null)
        binding.switchPrivacy.isChecked = preferenceManager.isPrivacyModeEnabled()
        binding.switchPrivacy.setOnCheckedChangeListener { _, isChecked ->
            preferenceManager.setPrivacyMode(isChecked)
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.title_change_privacy))
                .setMessage(getString(R.string.msg_privacy_restart))
                .setPositiveButton(getString(R.string.btn_close_now)) { _, _ ->
                    android.os.Process.killProcess(android.os.Process.myPid())
                }
                .setNegativeButton(getString(R.string.btn_later), null)
                .show()
        }

        // HIDRATACIÓN
        binding.switchHydration.setOnCheckedChangeListener(null)
        binding.switchHydration.isChecked = preferenceManager.isHydrationReminderEnabled()
        binding.switchHydration.setOnCheckedChangeListener { _, isChecked ->
            preferenceManager.setHydrationReminderEnabled(isChecked)
            if (isChecked) {
                reminderManager.scheduleHydrationReminder()
                Snackbar.make(binding.root, getString(R.string.msg_hydration_on), Snackbar.LENGTH_SHORT).show()
            } else {
                reminderManager.cancelHydrationReminder()
                Snackbar.make(binding.root, getString(R.string.msg_hydration_off), Snackbar.LENGTH_SHORT).show()
            }
        }

        // IDIOMA
        val currentLang = preferenceManager.getLocale()
        binding.btnChangeLanguage.text = if (currentLang == "es") "Idioma: Español (ES)" else "Language: English (EN)"
        
        binding.btnChangeLanguage.setOnClickListener {
            val options = arrayOf("Español (ES)", "English (EN)")
            val checkedItem = if (currentLang == "es") 0 else 1
            
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.label_language))
                .setSingleChoiceItems(options, checkedItem) { dialog, which ->
                    val langTag = if (which == 0) "es" else "en"
                    if (langTag != currentLang) {
                        viewLifecycleOwner.lifecycleScope.launch {
                            offlineCacheManager.clearCache()
                            preferenceManager.setLocale(langTag)
                            // setLocale recreará la actividad
                        }
                    }
                    dialog.dismiss()
                }
                .show()
        }

        // ACERCA DE
        binding.btnAbout.setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.label_about))
                .setMessage(getString(R.string.version_info) + "\n\n" + getString(R.string.msg_about_app))
                .setPositiveButton(getString(android.R.string.ok), null)
                .show()
        }

        // CERRAR SESIÓN
        binding.btnLogout.setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.btn_logout))
                .setMessage(getString(R.string.msg_logout_confirm))
                .setPositiveButton(getString(R.string.btn_yes)) { _, _ ->
                    viewLifecycleOwner.lifecycleScope.launch {
                        offlineCacheManager.clearCache()
                        userManager.logout()
                        findNavController().navigate(R.id.action_settingsFragment_to_loginFragment)
                    }
                }
                .setNegativeButton(getString(R.string.btn_cancel), null)
                .show()
        }

        // AYUDA
        binding.btnHelp.setOnClickListener {
            val user = userManager.usuarioActual
            val intent = Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("mailto:soporte@saludactiva.com")
                val subject = getString(R.string.label_help_subject, user?.nombre ?: getString(R.string.label_anonymous))
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, "Versión de la App: ${getString(R.string.version_info)}\nID Usuario: ${user?.id ?: "N/A"}\n\nEscribe tu consulta aquí:")
            }
            try {
                startActivity(intent)
            } catch (e: Exception) {
                Snackbar.make(binding.root, getString(R.string.msg_no_mail_app), Snackbar.LENGTH_SHORT).show()
            }
        }

        binding.btnTrustedContact.setOnClickListener {
            val currentContact = preferenceManager.getTrustedContact() ?: ""
            val input = android.widget.EditText(requireContext()).apply {
                setText(currentContact)
                inputType = android.text.InputType.TYPE_CLASS_PHONE
                hint = getString(R.string.hint_phone_number)
            }

            MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.msg_emergency_contact_config))
                .setMessage(getString(R.string.msg_emergency_contact_desc))
                .setView(input)
                .setNeutralButton("ELEGIR DE CONTACTOS") { _, _ ->
                    pickContactLauncher.launch(null)
                }
                .setPositiveButton(getString(R.string.btn_save_simple)) { _, _ ->
                    val phone = input.text.toString().trim()
                    if (phone.isNotEmpty()) {
                        preferenceManager.setTrustedContact(phone)
                        Snackbar.make(binding.root, getString(R.string.msg_contact_saved), Snackbar.LENGTH_SHORT).show()
                    }
                }
                .setNegativeButton(getString(R.string.btn_cancel), null)
                .show()
        }

        binding.btnBackup.setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.label_data_management))
                .setMessage(getString(R.string.label_backup_local))
                .setPositiveButton(getString(R.string.btn_export)) { _, _ -> exportLauncher.launch("SaludActiva_Backup.db") }
                .setNeutralButton(getString(R.string.btn_import)) { _, _ -> importLauncher.launch(arrayOf("application/octet-stream", "*/*")) }
                .show()
        }
    }

    private fun applyAnimations() {
        val fadeIn = AnimationUtils.loadAnimation(requireContext(), android.R.anim.fade_in)
        binding.root.startAnimation(fadeIn)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

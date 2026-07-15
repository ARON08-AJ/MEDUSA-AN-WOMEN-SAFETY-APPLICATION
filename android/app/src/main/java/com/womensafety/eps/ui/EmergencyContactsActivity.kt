package com.womensafety.eps.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.womensafety.eps.BuildConfig
import com.womensafety.eps.data.local.SafetyDatabase
import com.womensafety.eps.data.model.EmergencyContact
import com.womensafety.eps.databinding.ActivityEmergencyContactsBinding
import com.womensafety.eps.databinding.DialogAddContactBinding
import com.womensafety.eps.repository.ContactsRepository
import com.womensafety.eps.util.applySystemBarInsets
import kotlinx.coroutines.launch

/**
 * Activity for managing emergency contacts in local Room storage.
 */
class EmergencyContactsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityEmergencyContactsBinding
    private lateinit var contactsAdapter: ContactsAdapter
    private val db by lazy { SafetyDatabase.getDatabase(this) }
    private var pendingCallContact: EmergencyContact? = null

    private val callPermissionRequest = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        pendingCallContact?.let { contact ->
            if (granted) {
                startDirectCall(contact)
            } else {
                openDialer(contact)
            }
        }
        pendingCallContact = null
    }

    private val contactsRepository by lazy {
        ContactsRepository(
            this,
            db.emergencyContactDao()
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityEmergencyContactsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsets()

        setupToolbar()
        setupRecyclerView()
        setupFab()
        observeContacts()
        // Initial load (local-first in standalone mode).
        lifecycleScope.launch { contactsRepository.loadContacts() }
    }

    private fun setupToolbar() {
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = "👥 SOS Contacts"
        binding.toolbar.setNavigationOnClickListener { finish() }
    }

    private fun setupRecyclerView() {
        contactsAdapter = ContactsAdapter(
            onDeleteClick = { contact -> showDeleteConfirmation(contact) },
            onCallClick = { contact -> dialContact(contact) }
        )
        binding.recyclerViewContacts.apply {
            layoutManager = LinearLayoutManager(this@EmergencyContactsActivity)
            adapter = contactsAdapter
        }
    }

    private fun setupFab() {
        binding.fabAddContact.setOnClickListener { showAddContactDialog() }
    }

    private fun observeContacts() {
        lifecycleScope.launch {
            contactsRepository.observeContacts().collect { contacts ->
                contactsAdapter.submitList(contacts)
                binding.tvEmptyState.visibility = if (contacts.isEmpty()) View.VISIBLE else View.GONE
                binding.recyclerViewContacts.visibility = if (contacts.isEmpty()) View.GONE else View.VISIBLE
            }
        }
    }

    private fun showAddContactDialog() {
        val dialogBinding = DialogAddContactBinding.inflate(layoutInflater)
        AlertDialog.Builder(this)
            .setView(dialogBinding.root)
            .setPositiveButton("Add") { _, _ ->
                val name = dialogBinding.etName.text.toString().trim()
                val phone = dialogBinding.etPhone.text.toString().trim()
                val email = dialogBinding.etEmail.text.toString().trim()
                val relationship = dialogBinding.etRelationship.text.toString().trim()
                if (name.isNotBlank() && (phone.isNotBlank() || email.isNotBlank())) {
                    lifecycleScope.launch {
                        val ok = contactsRepository.addContact(name, phone, email, relationship)
                        Toast.makeText(
                            this@EmergencyContactsActivity,
                            if (ok) {
                                if (BuildConfig.STANDALONE_MODE) {
                                    "✅ Contact saved on this device"
                                } else {
                                    "✅ Contact saved"
                                }
                            } else {
                                "⚠️ Could not save contact"
                            },
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                } else {
                    Toast.makeText(this, "Enter name + phone or email", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showDeleteConfirmation(contact: EmergencyContact) {
        AlertDialog.Builder(this)
            .setTitle("Remove Contact")
            .setMessage("Remove ${contact.name} from emergency contacts?")
            .setPositiveButton("Remove") { _, _ ->
                lifecycleScope.launch {
                    contactsRepository.deleteContact(contact.contactId)
                    Toast.makeText(this@EmergencyContactsActivity, "Contact removed", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun dialContact(contact: EmergencyContact) {
        if (contact.phone.isNotBlank()) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
                startDirectCall(contact)
            } else {
                pendingCallContact = contact
                callPermissionRequest.launch(Manifest.permission.CALL_PHONE)
            }
        } else {
            Toast.makeText(this, "No phone number", Toast.LENGTH_SHORT).show()
        }
    }

    private fun startDirectCall(contact: EmergencyContact) {
        val phone = contact.phone.trim()
        if (phone.isBlank()) {
            Toast.makeText(this, "No phone number", Toast.LENGTH_SHORT).show()
            return
        }

        runCatching {
            startActivity(
                Intent(Intent.ACTION_CALL).apply {
                    data = Uri.parse("tel:$phone")
                }
            )
        }.onFailure {
            openDialer(contact)
        }
    }

    private fun openDialer(contact: EmergencyContact) {
        startActivity(
            Intent(Intent.ACTION_DIAL).apply {
                data = Uri.parse("tel:${contact.phone}")
            }
        )
    }
}

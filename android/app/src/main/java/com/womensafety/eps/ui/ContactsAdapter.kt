package com.womensafety.eps.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.womensafety.eps.data.model.EmergencyContact
import com.womensafety.eps.databinding.ItemContactBinding

/**
 * RecyclerView Adapter for Emergency Contacts
 */
class ContactsAdapter(
    private val onDeleteClick: (EmergencyContact) -> Unit,
    private val onCallClick: (EmergencyContact) -> Unit
) : ListAdapter<EmergencyContact, ContactsAdapter.ContactViewHolder>(ContactDiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ContactViewHolder {
        val binding = ItemContactBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return ContactViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ContactViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ContactViewHolder(
        private val binding: ItemContactBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(contact: EmergencyContact) {
            binding.apply {
                tvName.text = contact.name
                tvPhone.text = contact.phone.ifBlank { "No phone" }
                tvEmail.text = contact.email.ifBlank { "No email" }
                tvRelationship.text = contact.relationship.ifBlank { "Contact" }

                // Call button
                btnCall.setOnClickListener {
                    onCallClick(contact)
                }

                // Delete button
                btnDelete.setOnClickListener {
                    onDeleteClick(contact)
                }

                // Show call button only if phone exists
                btnCall.isEnabled = contact.phone.isNotBlank()
            }
        }
    }

    class ContactDiffCallback : DiffUtil.ItemCallback<EmergencyContact>() {
        override fun areItemsTheSame(oldItem: EmergencyContact, newItem: EmergencyContact): Boolean {
            return oldItem.contactId == newItem.contactId
        }

        override fun areContentsTheSame(oldItem: EmergencyContact, newItem: EmergencyContact): Boolean {
            return oldItem == newItem
        }
    }
}
package com.purpleindustries.aicallnotes.contacts

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract

/** Resolves only the contact URI explicitly returned by the system picker; no broad contacts permission. */
object ContactPicker {
    data class Identity(val name: String, val lookupKey: String?)

    fun resolve(context: Context, uri: Uri): Identity {
        context.contentResolver.query(
            uri,
            arrayOf(ContactsContract.Contacts.DISPLAY_NAME, ContactsContract.Contacts.LOOKUP_KEY),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val name = cursor.getString(0)?.trim().orEmpty()
                if (name.isNotEmpty()) return Identity(name.take(200), cursor.getString(1))
            }
        }
        throw IllegalArgumentException("The selected contact is unavailable")
    }
}

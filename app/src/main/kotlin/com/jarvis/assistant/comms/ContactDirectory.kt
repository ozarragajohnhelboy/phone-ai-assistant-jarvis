package com.jarvis.assistant.comms

import android.Manifest
import android.content.Context
import android.provider.ContactsContract
import com.jarvis.assistant.platform.FeaturePermissions
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

data class MatchedContact(val name: String, val number: String)

@Singleton
class ContactDirectory @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun resolve(who: String): ContactLookup {
        val trimmed = who.trim()
        if (trimmed.isEmpty()) return ContactLookup.NotFound
        digitsOnly(trimmed)?.let { return ContactLookup.Match(MatchedContact(it, it)) }
        if (!FeaturePermissions.granted(context, Manifest.permission.READ_CONTACTS)) {
            return ContactLookup.NeedsPermission
        }
        val needle = normalize(trimmed)
        val matches = queryPhones().filter { it.normalized.contains(needle) || needle.contains(it.normalized) }
        val best = matches.minByOrNull { it.normalized.length }
            ?: return ContactLookup.NotFound
        return ContactLookup.Match(MatchedContact(best.name, best.number))
    }

    private fun queryPhones(): List<StoredPhone> {
        val out = ArrayList<StoredPhone>()
        val cursor = context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
            ),
            null,
            null,
            null,
        ) ?: return out
        cursor.use {
            val nameIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val numIdx = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            if (nameIdx < 0 || numIdx < 0) return out
            while (it.moveToNext()) {
                val name = it.getString(nameIdx)?.trim().orEmpty()
                val number = it.getString(numIdx)?.trim().orEmpty()
                if (name.isEmpty() || number.isEmpty()) continue
                out += StoredPhone(name, number, normalize(name))
            }
        }
        return out
    }

    private fun digitsOnly(who: String): String? {
        val digits = who.filter { it.isDigit() }
        if (digits.length in 7..15 && digits.length >= who.length / 2) return digits
        return null
    }

    private fun normalize(name: String): String =
        name.lowercase().filter { it.isLetterOrDigit() }

    private data class StoredPhone(val name: String, val number: String, val normalized: String)
}

sealed interface ContactLookup {
    data class Match(val contact: MatchedContact) : ContactLookup
    data object NotFound : ContactLookup
    data object NeedsPermission : ContactLookup
}

package com.example.utils

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.FileProvider
import com.example.data.model.FileCategory
import com.example.data.model.SelectedFileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class DeviceContact(
    val id: String,
    val name: String,
    val phones: List<String>,
    val emails: List<String>,
    val sourceLabel: String = "Teléfono",
    val rawVcard: String? = null
)

object ContactHelper {

    suspend fun loadDeviceContacts(context: Context): List<DeviceContact> = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val namesMap = linkedMapOf<String, String>()
        val phonesMap = mutableMapOf<String, LinkedHashSet<String>>()
        val emailsMap = mutableMapOf<String, LinkedHashSet<String>>()

        resolver.query(
            ContactsContract.Contacts.CONTENT_URI,
            arrayOf(
                ContactsContract.Contacts._ID,
                ContactsContract.Contacts.DISPLAY_NAME_PRIMARY
            ),
            null,
            null,
            "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} COLLATE NOCASE ASC"
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndex(ContactsContract.Contacts._ID)
            val nameIdx = cursor.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)
            while (cursor.moveToNext()) {
                val id = if (idIdx >= 0) cursor.getString(idIdx).orEmpty() else ""
                val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty().trim() else ""
                if (id.isNotBlank()) {
                    namesMap[id] = name.ifBlank { "Sin nombre" }
                }
            }
        }

        if (namesMap.isEmpty()) return@withContext emptyList()

        resolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            ),
            null,
            null,
            null
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
            val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (cursor.moveToNext()) {
                val id = if (idIdx >= 0) cursor.getString(idIdx).orEmpty() else ""
                val num = if (numIdx >= 0) cursor.getString(numIdx).orEmpty().trim() else ""
                if (id in namesMap && num.isNotBlank()) {
                    phonesMap.getOrPut(id) { linkedSetOf() }.add(num)
                }
            }
        }

        resolver.query(
            ContactsContract.CommonDataKinds.Email.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Email.CONTACT_ID,
                ContactsContract.CommonDataKinds.Email.ADDRESS
            ),
            null,
            null,
            null
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Email.CONTACT_ID)
            val mailIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Email.ADDRESS)
            while (cursor.moveToNext()) {
                val id = if (idIdx >= 0) cursor.getString(idIdx).orEmpty() else ""
                val mail = if (mailIdx >= 0) cursor.getString(mailIdx).orEmpty().trim() else ""
                if (id in namesMap && mail.isNotBlank()) {
                    emailsMap.getOrPut(id) { linkedSetOf() }.add(mail)
                }
            }
        }

        namesMap.entries.mapNotNull { (id, name) ->
            val phones = phonesMap[id]?.toList().orEmpty()
            val emails = emailsMap[id]?.toList().orEmpty()
            if (name == "Sin nombre" && phones.isEmpty() && emails.isEmpty()) {
                null
            } else {
                DeviceContact(
                    id = "phone_$id",
                    name = name,
                    phones = phones,
                    emails = emails,
                    sourceLabel = "Teléfono"
                )
            }
        }
    }

    suspend fun parseVcfUris(context: Context, uris: List<Uri>): List<DeviceContact> = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val collected = mutableListOf<DeviceContact>()
        for (uri in uris) {
            runCatching {
                resolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                    val content = reader.readText()
                    collected.addAll(parseVcfText(content))
                }
            }
        }
        collected
    }

    fun parseVcfText(rawText: String): List<DeviceContact> {
        if (rawText.isBlank()) return emptyList()
        // Unfold RFC 2426 / 6350 folded lines
        val unfolded = rawText
            .replace("\r\n ", "")
            .replace("\r\n\t", "")
            .replace("\n ", "")
            .replace("\n\t", "")

        val blockRegex = Regex("(?is)BEGIN:VCARD.*?END:VCARD")
        return blockRegex.findAll(unfolded).mapIndexedNotNull { idx, match ->
            val block = match.value.trim()
            val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }

            var formattedName = ""
            var structuredName = ""
            val phones = linkedSetOf<String>()
            val emails = linkedSetOf<String>()

            for (line in lines) {
                val colonIndex = line.indexOf(':')
                if (colonIndex <= 0) continue
                val keyPart = line.substring(0, colonIndex).uppercase(Locale.US)
                val valuePart = line.substring(colonIndex + 1).trim()
                val propertyName = keyPart.substringBefore(';')
                when (propertyName) {
                    "FN" -> if (valuePart.isNotBlank()) formattedName = unescapeVcard(valuePart)
                    "N" -> {
                        if (structuredName.isBlank() && valuePart.isNotBlank()) {
                            val parts = valuePart.split(';').map { unescapeVcard(it.trim()) }.filter { it.isNotEmpty() }
                            structuredName = parts.reversed().joinToString(" ").trim()
                        }
                    }
                    "TEL" -> if (valuePart.isNotBlank()) phones.add(valuePart)
                    "EMAIL" -> if (valuePart.isNotBlank()) emails.add(valuePart)
                }
            }

            val resolvedName = formattedName.ifBlank { structuredName }.ifBlank {
                phones.firstOrNull() ?: emails.firstOrNull() ?: "Contacto ${idx + 1}"
            }
            if (resolvedName.isBlank() && phones.isEmpty() && emails.isEmpty()) {
                null
            } else {
                DeviceContact(
                    id = "vcf_${UUID.randomUUID()}",
                    name = resolvedName,
                    phones = phones.toList(),
                    emails = emails.toList(),
                    sourceLabel = "Archivo .vcf",
                    rawVcard = block
                )
            }
        }.toList()
    }

    fun buildSingleVcfString(contacts: List<DeviceContact>): String {
        val sb = StringBuilder()
        contacts.forEachIndexed { index, contact ->
            if (index > 0) sb.append("\r\n")
            val raw = contact.rawVcard?.trim()
            if (!raw.isNullOrBlank()) {
                val normalized = raw.replace("\r\n", "\n").replace("\n", "\r\n")
                sb.append(normalized)
            } else {
                sb.append("BEGIN:VCARD\r\n")
                sb.append("VERSION:3.0\r\n")
                val safeName = escapeVcard(contact.name)
                sb.append("FN:").append(safeName).append("\r\n")
                sb.append("N:;").append(safeName).append(";;;\r\n")
                contact.phones.forEach { phone ->
                    sb.append("TEL;TYPE=CELL:").append(phone.trim()).append("\r\n")
                }
                contact.emails.forEach { email ->
                    sb.append("EMAIL;TYPE=INTERNET:").append(email.trim()).append("\r\n")
                }
                sb.append("END:VCARD")
            }
        }
        sb.append("\r\n")
        return sb.toString()
    }

    suspend fun writeSingleVcfFile(
        context: Context,
        contacts: List<DeviceContact>
    ): SelectedFileItem = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "generated_vcf")
        if (!dir.exists()) dir.mkdirs()
        // Clean up previous generated vcf files so cache stays tidy
        dir.listFiles()?.forEach { it.delete() }

        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "contactos_toto_switch_$timestamp.vcf"
        val outFile = File(dir, fileName)
        val vcfContent = buildSingleVcfString(contacts)
        outFile.writeText(vcfContent, Charsets.UTF_8)

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
        SelectedFileItem(
            id = "contacts_bundle_${UUID.randomUUID()}",
            uri = uri,
            name = fileName,
            sizeBytes = outFile.length(),
            mimeType = "text/vcard",
            category = FileCategory.CONTACTS,
            itemCount = contacts.size
        )
    }

    fun countVcardsInFile(localFilePath: String): Int? {
        return runCatching {
            val file = File(localFilePath)
            if (!file.exists()) return null
            val text = file.readText(Charsets.UTF_8)
            val count = Regex("(?im)^BEGIN:VCARD").findAll(text).count()
            count.takeIf { it > 0 }
        }.getOrNull()
    }

    private fun escapeVcard(value: String): String {
        return value
            .replace("\\", "\\\\")
            .replace(";", "\\;")
            .replace(",", "\\,")
            .replace("\n", "\\n")
    }

    private fun unescapeVcard(value: String): String {
        return value
            .replace("\\n", " ")
            .replace("\\,", ",")
            .replace("\\;", ";")
            .replace("\\\\", "\\")
    }
}

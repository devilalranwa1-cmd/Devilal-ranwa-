package com.example.data

import kotlinx.coroutines.flow.Flow

class VartaRepository(private val dao: VartaDao) {

    val contacts: Flow<List<ContactEntity>> = dao.observeContacts()
    val favorites: Flow<List<ContactEntity>> = dao.observeFavorites()
    val callLogs: Flow<List<CallLogEntity>> = dao.observeCallLogs()

    suspend fun saveContact(contact: ContactEntity): Long {
        return if (contact.id == 0L) {
            dao.insertContact(contact)
        } else {
            dao.updateContact(contact)
            contact.id
        }
    }

    suspend fun deleteContact(contact: ContactEntity) = dao.deleteContact(contact)

    suspend fun toggleFavorite(id: Long, isFavorite: Boolean) = dao.setFavorite(id, isFavorite)

    suspend fun logCall(log: CallLogEntity): Long = dao.insertCallLog(log)

    suspend fun deleteCallLog(id: Long) = dao.deleteCallLogById(id)

    suspend fun clearCallLogs() = dao.clearCallLogs()
}

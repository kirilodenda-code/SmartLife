package ua.edu.mobile.smartlife.data.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import ua.edu.mobile.smartlife.data.local.RecordDao
import ua.edu.mobile.smartlife.data.local.RecordEntity
import ua.edu.mobile.smartlife.data.local.toEntity
import ua.edu.mobile.smartlife.data.local.toModel
import ua.edu.mobile.smartlife.data.model.HealthRecord
import ua.edu.mobile.smartlife.data.model.RecordType
import ua.edu.mobile.smartlife.data.security.TokenCipher

/** Реалізація репозиторію на базі Room: дані зберігаються між запусками, а нотатки шифруються через TokenCipher. */
class RoomRecordRepository(
    private val dao: RecordDao,
    private val cipher: TokenCipher
) : RecordRepository {

    private fun encryptNote(note: String): String =
        if (note.isEmpty()) "" else cipher.encrypt(note)

    private fun decryptEntity(entity: RecordEntity): HealthRecord {
        // Якщо запис було збережено до ввімкнення шифрування, decrypt() поверне null — лишаємо як є
        val decryptedNote = if (entity.note.isEmpty()) "" else (cipher.decrypt(entity.note) ?: entity.note)
        return entity.toModel().copy(note = decryptedNote)
    }

    override fun observeRecords(): Flow<List<HealthRecord>> =
        dao.observeAll().map { list -> list.map(::decryptEntity) }

    override fun observeRecord(id: Long): Flow<HealthRecord?> =
        dao.observeById(id).map { it?.let(::decryptEntity) }

    override fun observeRecordsByType(type: RecordType): Flow<List<HealthRecord>> =
        dao.observeByType(type.name).map { list -> list.map(::decryptEntity) }

    override fun searchByNote(query: String): Flow<List<HealthRecord>> =
        // Нотатки зашифровані з випадковим IV (AES-GCM), тому SQL LIKE не спрацює — фільтруємо після розшифрування
        dao.observeAll().map { list ->
            list.map(::decryptEntity).filter { it.note.contains(query, ignoreCase = true) }
        }

    override suspend fun addRecord(record: HealthRecord): Long =
        dao.insert(record.copy(id = 0, note = encryptNote(record.note)).toEntity())

    override suspend fun updateRecord(record: HealthRecord) =
        dao.update(record.copy(note = encryptNote(record.note)).toEntity())

    override suspend fun deleteRecord(id: Long) =
        dao.deleteById(id)
}

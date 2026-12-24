package ua.edu.mobile.smartlife.ui.records

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ua.edu.mobile.smartlife.data.model.HealthRecord
import ua.edu.mobile.smartlife.data.model.RecordType
import ua.edu.mobile.smartlife.data.repository.RecordRepository
import ua.edu.mobile.smartlife.location.LocationSource
import ua.edu.mobile.smartlife.notifications.HealthAlerts
import ua.edu.mobile.smartlife.notifications.NotificationHelper

/** ViewModel екрана «Журнал»: отримує дані з репозиторію, а не зберігає їх сама. */
class RecordsViewModel(
    private val recordRepository: RecordRepository,
    private val locationSource: LocationSource,
    private val healthAlerts: HealthAlerts
) : ViewModel() {

    // Обраний фільтр: null означає «усі типи»
    private val _selectedType = MutableStateFlow<RecordType?>(null)
    val selectedType: StateFlow<RecordType?> = _selectedType.asStateFlow()

    // Текст пошуку за нотаткою
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    // Коли змінюється фільтр або пошук, підписуємося на інший потік записів
    @OptIn(ExperimentalCoroutinesApi::class)
    val records: StateFlow<List<HealthRecord>> =
        combine(_selectedType, _query) { type, text -> type to text }
            .flatMapLatest { (type, text) ->
                when {
                    text.isNotBlank() -> recordRepository.searchByNote(text.trim())
                        .map { list -> list.filter { type == null || it.type == type } }
                    type != null -> recordRepository.observeRecordsByType(type)
                    else -> recordRepository.observeRecords()
                }
            }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun selectType(type: RecordType?) {
        _selectedType.value = type
    }

    fun search(text: String) {
        _query.value = text
    }

    fun addRecord(type: RecordType, value: Double, note: String) {
        viewModelScope.launch {
            // Прив'язуємо запис до місця (якщо користувач дозволив геолокацію)
            val location = runCatching { locationSource.getLastLocation() }.getOrNull()
            recordRepository.addRecord(
                HealthRecord(
                    type = type,
                    value = value,
                    note = note,
                    latitude = location?.latitude,
                    longitude = location?.longitude
                )
            )
            // Високий пульс — показуємо попередження
            if (type == RecordType.PULSE && value >= NotificationHelper.HIGH_PULSE_THRESHOLD) {
                healthAlerts.showHighPulseAlert(value.toInt())
            }
        }
    }
}

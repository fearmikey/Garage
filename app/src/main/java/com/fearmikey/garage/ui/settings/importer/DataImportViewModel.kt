package com.fearmikey.garage.ui.settings.importer

import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fearmikey.garage.R
import com.fearmikey.garage.data.importer.ColumnMapping
import com.fearmikey.garage.data.importer.CsvReader
import com.fearmikey.garage.data.importer.GenericCsvImporter
import com.fearmikey.garage.data.importer.ImportDistanceUnit
import com.fearmikey.garage.data.importer.ImportField
import com.fearmikey.garage.data.importer.ImportFormatDetector
import com.fearmikey.garage.data.importer.ImportOptions
import com.fearmikey.garage.data.importer.ImportPlan
import com.fearmikey.garage.data.importer.ImportPlanner
import com.fearmikey.garage.data.importer.ImportSource
import com.fearmikey.garage.data.importer.ImportVolumeUnit
import com.fearmikey.garage.data.importer.ParsedImport
import com.fearmikey.garage.data.local.entity.FuelRecord
import com.fearmikey.garage.data.local.entity.MaintenanceRecord
import com.fearmikey.garage.data.local.entity.Vehicle
import com.fearmikey.garage.data.repository.DataImportRepository
import com.fearmikey.garage.data.repository.PreferencesRepository
import com.fearmikey.garage.data.repository.VehicleRepository
import com.fearmikey.garage.ui.util.UnitSystem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class DataImportUiState(
    val vehicles: List<Vehicle> = emptyList(),
    val fileName: String? = null,
    val source: ImportSource? = null,
    /** Header row of a generic CSV, for the column mapping pickers. */
    val headers: List<String> = emptyList(),
    val mapping: ColumnMapping = ColumnMapping(),
    val decimalComma: Boolean = false,
    val parsed: ParsedImport? = null,
    val distanceUnit: ImportDistanceUnit = ImportDistanceUnit.MILES,
    val volumeUnit: ImportVolumeUnit = ImportVolumeUnit.US_GALLONS,
    /** Selected vehicle id, or [NEW_VEHICLE] to create one from [newVehicleName]. */
    val vehicleId: Long? = null,
    val newVehicleName: String = "",
    val includeOtherCosts: Boolean = false,
    val plan: ImportPlan? = null,
    val isBusy: Boolean = false,
    @StringRes val errorRes: Int? = null,
    /** Set after a successful import: counts of added fuel and maintenance records. */
    val importedFuel: Int? = null,
    val importedMaintenance: Int? = null,
    /** The app's display units, for the preview. */
    val unitSystem: UnitSystem = UnitSystem.IMPERIAL,
) {
    val canImport: Boolean
        get() = !isBusy && plan != null && !plan.isEmpty && vehicleId != null &&
            (vehicleId != NEW_VEHICLE || newVehicleName.isNotBlank())

    companion object {
        const val NEW_VEHICLE = -1L
    }
}

@HiltViewModel
class DataImportViewModel @Inject constructor(
    private val repository: DataImportRepository,
    private val vehicleRepository: VehicleRepository,
    private val preferencesRepository: PreferencesRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DataImportUiState())
    val uiState: StateFlow<DataImportUiState> = _uiState.asStateFlow()

    private var rows: List<List<String>> = emptyList()
    private var existingFuel: List<FuelRecord> = emptyList()
    private var existingMaintenance: List<MaintenanceRecord> = emptyList()

    init {
        viewModelScope.launch {
            vehicleRepository.getAllVehicles().collect { vehicles ->
                _uiState.update { state ->
                    val keep = state.vehicleId?.takeIf { id -> id == DataImportUiState.NEW_VEHICLE || vehicles.any { it.id == id } }
                    state.copy(vehicles = vehicles, vehicleId = keep ?: vehicles.firstOrNull()?.id ?: DataImportUiState.NEW_VEHICLE)
                }
                loadExisting()
            }
        }
    }

    fun onFilePicked(uri: Uri, displayName: String?) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorRes = null, importedFuel = null, importedMaintenance = null) }
            try {
                val (parsedRows, delimiter) = withContext(Dispatchers.Default) {
                    val text = CsvReader.decode(repository.readFile(uri))
                    val delimiter = CsvReader.detectDelimiter(text)
                    CsvReader.parse(text, delimiter) to delimiter
                }
                if (parsedRows.size < 2) {
                    _uiState.update { it.copy(isBusy = false, errorRes = R.string.import_error_empty) }
                    return@launch
                }
                rows = parsedRows
                val source = ImportFormatDetector.detect(parsedRows, delimiter)
                val unitSystem = preferencesRepository.unitSystem.first()
                val parsed = if (source == ImportSource.GENERIC_CSV) null else ImportFormatDetector.parse(source, parsedRows)
                val headers = if (source == ImportSource.GENERIC_CSV) parsedRows.first() else emptyList()
                val mapping = if (source == ImportSource.GENERIC_CSV) {
                    GenericCsvImporter.guessMapping(headers, parsedRows.drop(1).take(50))
                } else {
                    ColumnMapping()
                }
                val vehicleName = parsed?.vehicle?.let { v ->
                    listOf(v.year?.toString().orEmpty(), v.make, v.model).filter { it.isNotBlank() }.joinToString(" ").ifBlank { v.name }
                }.orEmpty()
                _uiState.update { state ->
                    state.copy(
                        fileName = displayName ?: uri.lastPathSegment,
                        source = source,
                        headers = headers,
                        mapping = mapping,
                        decimalComma = delimiter == ';',
                        parsed = parsed,
                        unitSystem = unitSystem,
                        distanceUnit = parsed?.distanceUnit ?: unitSystem.defaultDistance(),
                        volumeUnit = parsed?.volumeUnit ?: unitSystem.defaultVolume(),
                        newVehicleName = state.newVehicleName.ifBlank { vehicleName },
                        isBusy = false,
                    )
                }
                if (source == ImportSource.GENERIC_CSV) reparseGeneric() else replan()
            } catch (e: Exception) {
                _uiState.update { it.copy(isBusy = false, errorRes = R.string.import_error_read, parsed = null, plan = null, source = null) }
            }
        }
    }

    fun setMapping(field: ImportField, column: Int?) {
        _uiState.update { it.copy(mapping = it.mapping.with(field, column)) }
        if (field == ImportField.DATE) {
            val pattern = column?.let { c -> com.fearmikey.garage.data.importer.ImportValues.detectDatePattern(rows.drop(1).mapNotNull { it.getOrNull(c) }) }
            _uiState.update { it.copy(mapping = it.mapping.copy(datePattern = pattern)) }
        }
        reparseGeneric()
    }

    fun setDatePattern(pattern: String) {
        _uiState.update { it.copy(mapping = it.mapping.copy(datePattern = pattern)) }
        reparseGeneric()
    }

    fun setDecimalComma(value: Boolean) {
        _uiState.update { it.copy(decimalComma = value) }
        reparseGeneric()
    }

    fun setDistanceUnit(unit: ImportDistanceUnit) {
        _uiState.update { it.copy(distanceUnit = unit) }
        replan()
    }

    fun setVolumeUnit(unit: ImportVolumeUnit) {
        _uiState.update { it.copy(volumeUnit = unit) }
        replan()
    }

    fun setIncludeOtherCosts(value: Boolean) {
        _uiState.update { it.copy(includeOtherCosts = value) }
        replan()
    }

    fun selectVehicle(id: Long) {
        _uiState.update { it.copy(vehicleId = id) }
        viewModelScope.launch { loadExisting() }
    }

    fun setNewVehicleName(name: String) {
        _uiState.update { it.copy(newVehicleName = name) }
    }

    fun runImport() {
        val state = _uiState.value
        val plan = state.plan ?: return
        if (!state.canImport) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            try {
                val newVehicle = if (state.vehicleId == DataImportUiState.NEW_VEHICLE) {
                    val source = state.parsed?.vehicle
                    Vehicle(
                        make = source?.make.orEmpty(),
                        model = if (source?.make.isNullOrBlank()) state.newVehicleName.trim() else source?.model?.ifBlank { state.newVehicleName.trim() }.orEmpty(),
                        year = source?.year,
                        vin = source?.vin.orEmpty(),
                    )
                } else {
                    null
                }
                repository.apply(plan, state.vehicleId ?: return@launch, newVehicle)
                rows = emptyList()
                _uiState.update {
                    DataImportUiState(
                        vehicles = it.vehicles,
                        vehicleId = it.vehicleId,
                        importedFuel = plan.fuelRecords.size,
                        importedMaintenance = plan.maintenanceRecords.size,
                    )
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(isBusy = false, errorRes = R.string.import_error_save) }
            }
        }
    }

    private fun reparseGeneric() {
        val state = _uiState.value
        if (state.source != ImportSource.GENERIC_CSV) return
        val parsed = if (state.mapping.isComplete) GenericCsvImporter.parse(rows, state.mapping, state.decimalComma) else null
        _uiState.update { it.copy(parsed = parsed) }
        replan()
    }

    private suspend fun loadExisting() {
        val id = _uiState.value.vehicleId
        if (id == null || id == DataImportUiState.NEW_VEHICLE) {
            existingFuel = emptyList()
            existingMaintenance = emptyList()
        } else {
            existingFuel = repository.existingFuel(id)
            existingMaintenance = repository.existingMaintenance(id)
        }
        replan()
    }

    private fun replan() {
        val state = _uiState.value
        val parsed = state.parsed
        val plan = if (parsed == null) null else ImportPlanner.plan(
            parsed = parsed,
            vehicleId = state.vehicleId?.takeIf { it > 0 } ?: 0L,
            options = ImportOptions(state.distanceUnit, state.volumeUnit, state.includeOtherCosts),
            existingFuel = existingFuel,
            existingMaintenance = existingMaintenance,
        )
        _uiState.update { it.copy(plan = plan) }
    }

    private fun UnitSystem.defaultDistance() = when (this) {
        UnitSystem.METRIC -> ImportDistanceUnit.KILOMETERS
        else -> ImportDistanceUnit.MILES
    }

    private fun UnitSystem.defaultVolume() = when (this) {
        UnitSystem.IMPERIAL -> ImportVolumeUnit.US_GALLONS
        else -> ImportVolumeUnit.LITERS
    }
}

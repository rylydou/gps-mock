package dev.ryly.gpsmock

import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.ryly.gpsmock.data.LatLng
import dev.ryly.gpsmock.data.Place
import dev.ryly.gpsmock.data.PlacesRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Where the selected pin came from. */
enum class PinKind { Dropped, Real, Mocked, Place }

class MainViewModel(private val app: Application) : AndroidViewModel(app) {
    private val repo = PlacesRepository(app)
    private val locationManager = app.getSystemService(LocationManager::class.java)

    val places: StateFlow<List<Place>> =
        repo.places.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Location being mocked right now (owned by the service). */
    val mocked: StateFlow<LatLng?> = MockLocationService.mocked
    val error: StateFlow<String?> = MockLocationService.error

    /** Pin the user dropped on the map; not mocked until they press start. */
    private val _pin = MutableStateFlow(mocked.value)
    val pin: StateFlow<LatLng?> = _pin.asStateFlow()

    /** Last real (non-mock) fix. Frozen while mocking since the device then only reports mocks. */
    private val _real = MutableStateFlow<LatLng?>(null)
    val real: StateFlow<LatLng?> = _real.asStateFlow()

    private val _hasPermission = MutableStateFlow(false)
    val hasPermission: StateFlow<Boolean> = _hasPermission.asStateFlow()

    private val _mockAppSelected = MutableStateFlow(true)
    val mockAppSelected: StateFlow<Boolean> = _mockAppSelected.asStateFlow()

    private val listener = LocationListener { onLocation(it) }
    private var listening = false

    init {
        MockLocationService.clearStaleProviders(app)
        refreshStatus()
    }

    /** Called on resume: the user may have granted permission or changed developer options. */
    fun refreshStatus() {
        _hasPermission.value =
            app.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                app.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        _mockAppSelected.value = MockLocationService.isMockAppSelected(app)
        if (_hasPermission.value) startListening()
    }

    @SuppressLint("MissingPermission")
    private fun startListening() {
        if (listening) return
        listening = true
        for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.FUSED_PROVIDER)) {
            runCatching { locationManager.getLastKnownLocation(provider) }.getOrNull()?.let { onLocation(it) }
        }
        val request = LocationRequest.Builder(2000).setQuality(LocationRequest.QUALITY_HIGH_ACCURACY).build()
        runCatching {
            locationManager.requestLocationUpdates(LocationManager.FUSED_PROVIDER, request, app.mainExecutor, listener)
        }
    }

    private fun onLocation(location: Location) {
        if (location.isMock || mocked.value != null) return
        _real.value = LatLng(location.latitude, location.longitude)
    }

    private val _pinKind = MutableStateFlow(PinKind.Dropped)
    /** Which marker the pin was taken from, for labelling it. */
    val pinKind: StateFlow<PinKind> = _pinKind.asStateFlow()

    /** Selects a tapped marker, or clears the pin when the selected one is tapped again. */
    fun select(location: LatLng, kind: PinKind) {
        if (_pin.value?.sameAs(location) == true) setPin(null) else setPin(location, kind)
    }

    fun setPin(location: LatLng?, kind: PinKind = PinKind.Dropped) {
        _pin.value = location
        _pinKind.value = kind
    }

    fun startMocking(target: LatLng) {
        _pin.value = target
        MockLocationService.start(app, target)
    }

    fun stopMocking() = MockLocationService.stop(app)

    fun saveFavorite(id: Long?, location: LatLng, label: String) =
        viewModelScope.launch { repo.saveFavorite(id, location, label) }
    fun unfavorite(id: Long) = viewModelScope.launch { repo.unfavorite(id) }
    fun delete(id: Long) = viewModelScope.launch { repo.delete(id) }
    fun clearError() = MockLocationService.clearError()

    override fun onCleared() {
        locationManager.removeUpdates(listener)
    }
}

package dev.ryly.gpsmock

import android.Manifest
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import dev.ryly.gpsmock.data.Place
import dev.ryly.gpsmock.data.PlacesRepository
import dev.ryly.gpsmock.data.formatShort
import dev.ryly.gpsmock.data.lastMocked
import dev.ryly.gpsmock.data.nameAt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Quick Settings tile that toggles mocking at the most recently mocked location. Long-pressing it
 * (or tapping the label, where the system supports it) opens [PlacePickerActivity].
 */
class MockTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var listening: Job? = null
    private var places = emptyList<Place>()

    override fun onStartListening() {
        listening?.cancel()
        listening = scope.launch {
            combine(MockLocationService.mocked, PlacesRepository(this@MockTileService).places) { mocked, places ->
                this@MockTileService.places = places
                mocked
            }.collect { updateTile() }
        }
    }

    override fun onStopListening() {
        listening?.cancel()
        listening = null
    }

    override fun onClick() {
        Log.d(TAG, "onClick")
        if (MockLocationService.mocked.value != null) {
            MockLocationService.stop(this)
            return
        }
        scope.launch {
            val last = PlacesRepository(this@MockTileService).places.first().lastMocked()
            when {
                // Missing setup or nothing mocked yet: the app (or the menu) explains what to do.
                !canMock() -> openActivity(Intent(this@MockTileService, MainActivity::class.java))
                last == null -> openActivity(Intent(this@MockTileService, PlacePickerActivity::class.java))
                else -> MockLocationService.start(this@MockTileService, last.location)
            }
        }
    }

    private fun canMock(): Boolean =
        checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED &&
            MockLocationService.isMockAppSelected(this)

    private fun updateTile() {
        val tile = qsTile ?: return
        val mocked = MockLocationService.mocked.value
        val shown = mocked ?: places.lastMocked()?.location
        tile.state = if (mocked != null) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.app_name)
        tile.subtitle = when {
            shown != null -> places.nameAt(shown) ?: shown.formatShort()
            else -> "No recent location"
        }
        tile.stateDescription = if (mocked != null) "On" else "Off"
        tile.updateTile()
    }

    private fun openActivity(intent: Intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val TAG = "MockTileService"
    }
}

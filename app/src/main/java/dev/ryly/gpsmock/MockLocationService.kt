package dev.ryly.gpsmock

import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationManager
import android.location.provider.ProviderProperties
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Process
import android.os.SystemClock
import android.util.Log
import dev.ryly.gpsmock.data.LatLng
import dev.ryly.gpsmock.data.Place
import dev.ryly.gpsmock.data.PlacesRepository
import dev.ryly.gpsmock.data.nameAt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground service that registers test providers and pushes the chosen location to them once a
 * second, so apps keep seeing it while this app is in the background.
 */
class MockLocationService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var pushJob: Job? = null
    private var notificationJob: Job? = null
    /** What the notification shows; updated when the target or its saved name changes. */
    private val target = MutableStateFlow<LatLng?>(null)
    private lateinit var locationManager: LocationManager
    private val providers = mutableListOf<String>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        locationManager = getSystemService(LocationManager::class.java)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopMocking()
            return START_NOT_STICKY
        }
        val target = intent?.let { LatLng(it.getDoubleExtra(EXTRA_LAT, 0.0), it.getDoubleExtra(EXTRA_LNG, 0.0)) }
            ?: _mocked.value
            ?: run { stopSelf(); return START_NOT_STICKY }

        startForeground(NOTIFICATION_ID, buildNotification(target, nameOf(target)), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)

        if (providers.isEmpty() && !addProviders()) {
            _error.value = "Select Mock GPS as the mock location app in Developer options"
            stopMocking()
            return START_NOT_STICKY
        }

        _mocked.value = target
        this.target.value = target
        // Recorded here so starts from the app, the Quick Settings tile and its menu all count.
        scope.launch { PlacesRepository(this@MockLocationService).recordUse(target) }
        if (notificationJob == null) notificationJob = scope.launch { keepNotificationUpdated() }
        pushJob?.cancel()
        pushJob = scope.launch {
            while (isActive) {
                push(target)
                delay(1000)
            }
        }
        return START_STICKY
    }

    /** Places cached from the repository, so the first notification can already show a name. */
    private var places = emptyList<Place>()

    private fun nameOf(target: LatLng): String? = places.nameAt(target)

    /** Re-posts the notification when the target changes or its place is (re)named while mocking. */
    private suspend fun keepNotificationUpdated() {
        val nm = getSystemService(NotificationManager::class.java)
        combine(target.filterNotNull(), PlacesRepository(this).places) { target, places ->
            this.places = places
            target to nameOf(target)
        }.distinctUntilChanged().collect { (target, name) ->
            if (providers.isNotEmpty()) nm.notify(NOTIFICATION_ID, buildNotification(target, name))
        }
    }

    private fun addProviders(): Boolean {
        val props = ProviderProperties.Builder()
            .setHasAltitudeSupport(true)
            .setHasSpeedSupport(true)
            .setHasBearingSupport(true)
            .setPowerUsage(ProviderProperties.POWER_USAGE_LOW)
            .setAccuracy(ProviderProperties.ACCURACY_FINE)
            .build()
        for (name in MOCK_PROVIDERS) {
            try {
                runCatching { locationManager.removeTestProvider(name) }
                locationManager.addTestProvider(name, props, emptySet())
                locationManager.setTestProviderEnabled(name, true)
                providers += name
            } catch (e: SecurityException) {
                Log.w(TAG, "Not the selected mock location app", e)
                return false
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "Could not add test provider $name", e)
            }
        }
        return providers.isNotEmpty()
    }

    private fun push(target: LatLng) {
        for (name in providers) {
            val location = Location(name).apply {
                latitude = target.lat
                longitude = target.lng
                altitude = 0.0
                accuracy = 3f
                verticalAccuracyMeters = 3f
                speed = 0f
                bearing = 0f
                time = System.currentTimeMillis()
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            }
            try {
                locationManager.setTestProviderLocation(name, location)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to push to $name", e)
            }
        }
    }

    private fun stopMocking() {
        pushJob?.cancel()
        notificationJob?.cancel()
        notificationJob = null
        for (name in providers) runCatching { locationManager.removeTestProvider(name) }
        providers.clear()
        _mocked.value = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (providers.isNotEmpty()) stopMocking()
        scope.cancel()
        super.onDestroy()
    }

    /**
     * Requests a Live Update (Android 16+): pinned at the top of the shade, on the lock screen, and
     * as a chip in the status bar. If the user has turned Live Updates off for this app, or the
     * device doesn't support them, the same notification shows as a regular ongoing one.
     */
    private fun buildNotification(target: LatLng, name: String?): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Mock location", NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, MockLocationService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_pin)
            .setContentTitle("Mocking location")
            .setContentText(name ?: target.format())
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_LOCATION_SHARING)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA && nm.canPostPromotedNotifications()) {
            // Notification.EXTRA_REQUEST_PROMOTED_ONGOING; its builder setter only exists from 36.1.
            builder.addExtras(Bundle().apply { putBoolean("android.requestPromotedOngoing", true) })
            // Status bar chip text; long names would be cut off, so fall back to a short label.
            builder.setShortCriticalText(name?.takeIf { it.length <= 10 } ?: "Mocking")
        }
        return builder.build()
    }

    companion object {
        private const val TAG = "MockLocationService"
        private const val CHANNEL_ID = "mock"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_STOP = "dev.ryly.gpsmock.STOP"
        private const val EXTRA_LAT = "lat"
        private const val EXTRA_LNG = "lng"
        private val MOCK_PROVIDERS = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.FUSED_PROVIDER,
        )

        private val _mocked = MutableStateFlow<LatLng?>(null)
        /** The location currently being mocked, or null when not mocking. */
        val mocked: StateFlow<LatLng?> = _mocked.asStateFlow()

        private val _error = MutableStateFlow<String?>(null)
        val error: StateFlow<String?> = _error.asStateFlow()
        fun clearError() { _error.value = null }

        fun start(context: Context, target: LatLng) {
            context.startForegroundService(
                Intent(context, MockLocationService::class.java)
                    .putExtra(EXTRA_LAT, target.lat)
                    .putExtra(EXTRA_LNG, target.lng)
            )
        }

        fun stop(context: Context) {
            context.startService(Intent(context, MockLocationService::class.java).setAction(ACTION_STOP))
        }

        /**
         * Test providers outlive this app's process if it is killed while mocking, leaving the
         * device stuck on the last mocked fix. Remove any leftovers when nothing is being mocked.
         */
        fun clearStaleProviders(context: Context) {
            if (_mocked.value != null) return
            val lm = context.getSystemService(LocationManager::class.java)
            for (name in MOCK_PROVIDERS) runCatching { lm.removeTestProvider(name) }
        }

        /** True when this app is selected under Developer options → Select mock location app. */
        fun isMockAppSelected(context: Context): Boolean {
            val ops = context.getSystemService(AppOpsManager::class.java)
            return ops.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_MOCK_LOCATION, Process.myUid(), context.packageName,
            ) == AppOpsManager.MODE_ALLOWED
        }
    }
}

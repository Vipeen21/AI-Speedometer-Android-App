package com.example

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.max

enum class SpeedAlert {
    GREEN,   // Up to 60 mph
    YELLOW,  // Up to 80 mph
    RED      // Greater than 80 mph
}

class SpeedometerViewModel(application: Application) : AndroidViewModel(application) {

    private val context = application.applicationContext
    private val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    // --- State Definitions ---
    private val _currentSpeedRawMs = MutableStateFlow(0f) // raw speed in m/s
    val currentSpeedRawMs: StateFlow<Float> = _currentSpeedRawMs.asStateFlow()

    private val _isMphUnit = MutableStateFlow(true) // true for MPH, false for KM/H
    val isMphUnit: StateFlow<Boolean> = _isMphUnit.asStateFlow()

    private val _isSimulating = MutableStateFlow(true) // Start in simulation by default for easy previewing
    val isSimulating: StateFlow<Boolean> = _isSimulating.asStateFlow()

    private val _simulatedSpeedMph = MutableStateFlow(0f)
    val simulatedSpeedMph: StateFlow<Float> = _simulatedSpeedMph.asStateFlow()

    private val _latitude = MutableStateFlow(0.0)
    val latitude: StateFlow<Double> = _latitude.asStateFlow()

    private val _longitude = MutableStateFlow(0.0)
    val longitude: StateFlow<Double> = _longitude.asStateFlow()

    private val _altitude = MutableStateFlow(0.0) // in meters
    val altitude: StateFlow<Double> = _altitude.asStateFlow()

    private val _gpsAccuracy = MutableStateFlow(0f) // in meters
    val gpsAccuracy: StateFlow<Float> = _gpsAccuracy.asStateFlow()

    private val _isGpsConnected = MutableStateFlow(false)
    val isGpsConnected: StateFlow<Boolean> = _isGpsConnected.asStateFlow()

    private val _isGpsHardwareEnabled = MutableStateFlow(true)
    val isGpsHardwareEnabled: StateFlow<Boolean> = _isGpsHardwareEnabled.asStateFlow()

    private val _maxSpeedMph = MutableStateFlow(0f)
    val maxSpeedMph: StateFlow<Float> = _maxSpeedMph.asStateFlow()

    private val _tripDistanceMiles = MutableStateFlow(0.0)
    val tripDistanceMiles: StateFlow<Double> = _tripDistanceMiles.asStateFlow()

    private val _alertSoundEnabled = MutableStateFlow(true)
    val alertSoundEnabled: StateFlow<Boolean> = _alertSoundEnabled.asStateFlow()

    private val _alertVibrateEnabled = MutableStateFlow(true)
    val alertVibrateEnabled: StateFlow<Boolean> = _alertVibrateEnabled.asStateFlow()

    private val _permissionGranted = MutableStateFlow(false)
    val permissionGranted: StateFlow<Boolean> = _permissionGranted.asStateFlow()

    // Keep track of last location for distance computation
    private var lastLocation: Location? = null

    // Beep buzzer generator
    private var toneGenerator: ToneGenerator? = null
    private var alertJob: Job? = null

    // GPS Location listener
    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            if (_isSimulating.value) return // Ignore GPS if simulating

            _isGpsConnected.value = true
            _latitude.value = location.latitude
            _longitude.value = location.longitude
            _altitude.value = location.altitude
            _gpsAccuracy.value = location.accuracy

            // Standard Android location speed is in m/s
            var speedMs = 0f
            if (location.hasSpeed()) {
                speedMs = location.speed
            } else if (lastLocation != null) {
                // Fallback computation: dt and dx
                val dt = (location.time - lastLocation!!.time) / 1000f
                if (dt > 0.1f) {
                    speedMs = lastLocation!!.distanceTo(location) / dt
                    // Filter unrealistic speeds
                    if (speedMs > 100f) speedMs = 0f
                }
            }

            _currentSpeedRawMs.value = speedMs

            // Safe update for distance
            if (lastLocation != null && location.accuracy < 30f && speedMs > 0.5f) {
                val distanceChangeMeters = lastLocation!!.distanceTo(location)
                val distanceChangeMiles = distanceChangeMeters / 1609.34
                _tripDistanceMiles.value += distanceChangeMiles
            }

            val speedMph = speedMs * 2.23694f
            _maxSpeedMph.value = max(_maxSpeedMph.value, speedMph)

            lastLocation = location
        }

        override fun onProviderEnabled(provider: String) {
            checkGpsHardwareEnabled()
        }

        override fun onProviderDisabled(provider: String) {
            checkGpsHardwareEnabled()
            if (provider == LocationManager.GPS_PROVIDER) {
                _isGpsConnected.value = false
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String, status: Int, extras: Bundle?) {
            // Deprecated but included for older API support
        }
    }

    init {
        // Start continuous checking of hardware GPS state and alarm tick loops
        checkGpsHardwareEnabled()
        startAlertLoop()
    }

    // --- Computed Values ---
    val currentSpeedMph: Float
        get() {
            return if (_isSimulating.value) {
                _simulatedSpeedMph.value
            } else {
                _currentSpeedRawMs.value * 2.23694f
            }
        }

    val currentSpeedKmh: Float
        get() {
            return if (_isSimulating.value) {
                _simulatedSpeedMph.value * 1.60934f
            } else {
                _currentSpeedRawMs.value * 3.6f
            }
        }

    val currentSpeedDisplay: Float
        get() = if (_isMphUnit.value) currentSpeedMph else currentSpeedKmh

    val maxSpeedDisplay: Float
        get() = if (_isMphUnit.value) _maxSpeedMph.value else _maxSpeedMph.value * 1.60934f

    val tripDistanceDisplay: Double
        get() = if (_isMphUnit.value) _tripDistanceMiles.value else _tripDistanceMiles.value * 1.60934

    val alertStatus: SpeedAlert
        get() {
            val speedMphVal = currentSpeedMph
            return when {
                speedMphVal <= 60.0f -> SpeedAlert.GREEN
                speedMphVal <= 80.0f -> SpeedAlert.YELLOW
                else -> SpeedAlert.RED
            }
        }

    // --- Action Methods ---

    fun setSimulationMode(simulate: Boolean) {
        _isSimulating.value = simulate
        if (simulate) {
            _isGpsConnected.value = false
            lastLocation = null
        } else {
            // Reset to 0 when moving to real GPS to prevent jumping values
            _currentSpeedRawMs.value = 0f
            lastLocation = null
            tryStartGpsTracking()
        }
    }

    fun setSimulatedSpeedMph(speed: Float) {
        if (_isSimulating.value) {
            _simulatedSpeedMph.value = speed
            _maxSpeedMph.value = max(_maxSpeedMph.value, speed)
        }
    }

    fun toggleSpeedUnit() {
        _isMphUnit.value = !_isMphUnit.value
    }

    fun toggleAlertSound() {
        _alertSoundEnabled.value = !_alertSoundEnabled.value
    }

    fun toggleAlertVibrate() {
        _alertVibrateEnabled.value = !_alertVibrateEnabled.value
    }

    fun resetTripStats() {
        _maxSpeedMph.value = if (_isSimulating.value) _simulatedSpeedMph.value else 0f
        _tripDistanceMiles.value = 0.0
        lastLocation = null
    }

    fun setPermissionGranted(granted: Boolean) {
        _permissionGranted.value = granted
        if (granted) {
            tryStartGpsTracking()
        } else {
            stopGpsTracking()
        }
    }

    fun checkGpsHardwareEnabled() {
        locationManager?.let {
            _isGpsHardwareEnabled.value = it.isProviderEnabled(LocationManager.GPS_PROVIDER)
        }
    }

    fun openLocationSettings() {
        try {
            val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    @SuppressLint("MissingPermission")
    private fun tryStartGpsTracking() {
        if (!_permissionGranted.value || locationManager == null) return

        checkGpsHardwareEnabled()

        try {
            // Request minTime: 500ms, minDistance: 0.5 meters for smooth real-time speeds
            locationManager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                500L,
                0.5f,
                locationListener
            )

            // Try network fallback update for instant responsiveness indoors
            if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                locationManager.requestLocationUpdates(
                    LocationManager.NETWORK_PROVIDER,
                    1000L,
                    1.0f,
                    locationListener
                )
            }

            // Fetch last known location for starter state
            val lastKnownGps = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            val lastKnownNetwork = locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            val starterLocation = lastKnownGps ?: lastKnownNetwork
            if (starterLocation != null && _currentSpeedRawMs.value == 0f) {
                locationListener.onLocationChanged(starterLocation)
            }
        } catch (e: SecurityException) {
            e.printStackTrace()
            _permissionGranted.value = false
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun stopGpsTracking() {
        try {
            locationManager?.removeUpdates(locationListener)
        } catch (e: Exception) {
            e.printStackTrace()
        }
        _isGpsConnected.value = false
    }

    // --- Alarm Loop & Generators ---

    private fun startAlertLoop() {
        alertJob?.cancel()
        alertJob = viewModelScope.launch {
            try {
                toneGenerator = ToneGenerator(AudioManager.STREAM_ALARM, 100)
            } catch (e: Exception) {
                e.printStackTrace()
            }

            while (true) {
                // If in RED warning category (speed > 80 mph)
                if (alertStatus == SpeedAlert.RED) {
                    if (_alertSoundEnabled.value) {
                        playAlarmTone()
                    }
                    if (_alertVibrateEnabled.value) {
                        vibrateDevice()
                    }
                    // Speed alert buzzer interval (faster alerts if speeding heavily!)
                    val interval = if (currentSpeedMph > 100f) 800L else 1500L
                    delay(interval)
                } else {
                    delay(1000L) // Normal idle check frequency
                }
            }
        }
    }

    private fun playAlarmTone() {
        try {
            toneGenerator?.startTone(ToneGenerator.TONE_CDMA_PIP, 200) // sharp warning PIP
        } catch (e: Exception) {
            // Reconnect tone generator if lost
            try {
                toneGenerator = ToneGenerator(AudioManager.STREAM_ALARM, 100)
                toneGenerator?.startTone(ToneGenerator.TONE_CDMA_PIP, 200)
            } catch (ex: Exception) {
                ex.printStackTrace()
            }
        }
    }

    private fun vibrateDevice() {
        try {
            val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            if (vibrator != null && vibrator.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    // Alert pattern: Vibrate-150ms, Sleep-100ms, Vibrate-150ms
                    vibrator.vibrate(
                        VibrationEffect.createWaveform(
                            longArrayOf(0, 150, 100, 150),
                            -1 // -1 means no repeat
                        )
                    )
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(300L)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopGpsTracking()
        alertJob?.cancel()
        try {
            toneGenerator?.release()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}

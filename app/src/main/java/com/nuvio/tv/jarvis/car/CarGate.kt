package com.nuvio.tv.jarvis.car

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.util.Log
import androidx.car.app.connection.CarConnection
import androidx.lifecycle.Observer
import com.opentune.playback.CarConnectionSignal
import com.opentune.playback.CarGateLogic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Phone-side video gate while a car is connected.
 *
 * Signals, strongest first:
 *  - [CarConnection] (androidx.car.app): Android Auto projection or a
 *    native car connection, reported by the car host itself;
 *  - UiModeManager car mode (car dock / Android Automotive);
 *  - the Android Auto host holding our media session (core signal).
 *
 * Honest limit: no public API tells the phone the car is parked or moving,
 * and the Android Auto host enforces driving restrictions on the car
 * display itself. So while any signal says "car", phone video (film,
 * series, YouTube) is audio-only with a Slovak explanation; fullscreen
 * video is allowed again once the car disconnects. No override.
 */
object CarGate {
    private const val TAG = "CarGate"

    private val _audioOnly = MutableStateFlow(false)
    /** True while phone video must be audio-only. */
    val audioOnly: StateFlow<Boolean> = _audioOnly.asStateFlow()

    @Volatile private var projection = false
    @Volatile private var nativeCar = false
    @Volatile private var uiModeCar = false
    @Volatile private var gearhead = false
    @Volatile private var started = false

    fun start(context: Context) {
        if (started) return
        started = true
        val app = context.applicationContext
        runCatching {
            val connection = CarConnection(app)
            // observeForever: app-lifetime singleton, main thread (onCreate).
            connection.type.observeForever(Observer { type ->
                projection = type == CarConnection.CONNECTION_TYPE_PROJECTION
                nativeCar = type == CarConnection.CONNECTION_TYPE_NATIVE
                publish()
            })
        }.onFailure { Log.w(TAG, "CarConnection unavailable", it) }

        runCatching {
            val uiMode = app.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
            uiModeCar = uiMode?.currentModeType == Configuration.UI_MODE_TYPE_CAR
        }
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
            CarConnectionSignal.gearheadConnected.collect { connected ->
                gearhead = connected
                publish()
            }
        }
        publish()
    }

    /** Re-read the UiMode signal (mode can change without a restart). */
    fun refreshUiMode(context: Context) {
        runCatching {
            val uiMode = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
            uiModeCar = uiMode?.currentModeType == Configuration.UI_MODE_TYPE_CAR
            publish()
        }
    }

    private fun publish() {
        val value = CarGateLogic.audioOnly(projection, nativeCar, uiModeCar, gearhead)
        if (_audioOnly.value != value) {
            Log.i(
                TAG,
                "Car gate audioOnly=$value (projection=$projection native=$nativeCar " +
                    "uiModeCar=$uiModeCar gearhead=$gearhead)",
            )
            _audioOnly.value = value
        }
    }

    const val MESSAGE_SK =
        "Auto je pripojené (Android Auto), preto ide len zvuk. " +
            "Video na celú obrazovku pôjde po odpojení auta."
}

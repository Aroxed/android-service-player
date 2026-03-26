package com.example.fgsdemo

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.example.fgsdemo.databinding.ActivityMainBinding

/**
 * Який сервіс використовує цей екран — змініть **лише** [activePlayerBackend] нижче.
 *
 * - [PlayerBackend.STARTED_ONLY] — [AudioForegroundService]: лише `Intent` (start/stop), без bind.
 * - [PlayerBackend.BOUND_WITH_API] — [BoundAudioForegroundService]: `bindService` + Binder API
 *   (грати / стоп / рандомна позиція).
 */
private enum class PlayerBackend {
    STARTED_ONLY,
    BOUND_WITH_API,
}

// region Перемикання демо — змінюйте тут
/** Поточний режим: який сервіс «працює» у застосунку. */
private val activePlayerBackend: PlayerBackend = PlayerBackend.STARTED_ONLY
// endregion

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    private var boundPlayer: BoundAudioForegroundService? = null
    private var serviceBound = false

    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as BoundAudioForegroundService.LocalBinder
            boundPlayer = binder.getService()
            setBoundPlaybackButtonsReady(true)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            boundPlayer = null
            setBoundPlaybackButtonsReady(false)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        when (activePlayerBackend) {
            PlayerBackend.STARTED_ONLY -> {
                // Простий сервіс: bind не потрібен — кнопки «Грати / Стоп» доступні одразу.
                binding.randomSeekButton.visibility = View.GONE
                // randomSeek недоступний: у AudioForegroundService немає Binder API.
                binding.playButton.isEnabled = true
                binding.stopButton.isEnabled = true
            }
            PlayerBackend.BOUND_WITH_API -> {
                binding.randomSeekButton.visibility = View.VISIBLE
                setBoundPlaybackButtonsReady(false)
            }
        }

        binding.playButton.setOnClickListener { onPlayClicked() }
        binding.stopButton.setOnClickListener { onStopClicked() }
        binding.randomSeekButton.setOnClickListener { onRandomSeekClicked() }
    }

    override fun onStart() {
        super.onStart()
        // bind лише для bound-сервісу; інакше зайвий зв’язок не створюємо.
        if (activePlayerBackend == PlayerBackend.BOUND_WITH_API) {
            serviceBound = bindService(
                Intent(this, BoundAudioForegroundService::class.java),
                connection,
                Context.BIND_AUTO_CREATE
            )
        }
    }

    override fun onStop() {
        if (activePlayerBackend == PlayerBackend.BOUND_WITH_API && serviceBound) {
            unbindService(connection)
            serviceBound = false
        }
        boundPlayer = null
        if (activePlayerBackend == PlayerBackend.BOUND_WITH_API) {
            setBoundPlaybackButtonsReady(false)
        }
        super.onStop()
    }

    private fun onPlayClicked() {
        val raw = binding.urlInput.text?.toString().orEmpty().trim()
        if (!isValidStreamUrl(raw)) {
            Toast.makeText(this, R.string.error_invalid_url, Toast.LENGTH_SHORT).show()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        when (activePlayerBackend) {
            PlayerBackend.STARTED_ONLY -> {
                // Шлях 1: лише started FGS — один Intent з URL.
                AudioForegroundService.start(this, raw)
            }
            PlayerBackend.BOUND_WITH_API -> {
                // Шлях 2: виклик методу на сервісі після bind.
                val svc = boundPlayer
                if (svc == null) {
                    Toast.makeText(this, R.string.wait_for_bind, Toast.LENGTH_SHORT).show()
                    return
                }
                svc.playStream(raw)
            }
        }
    }

    private fun onStopClicked() {
        when (activePlayerBackend) {
            PlayerBackend.STARTED_ONLY -> {
                AudioForegroundService.stop(this)
            }
            PlayerBackend.BOUND_WITH_API -> {
                boundPlayer?.stopPlaybackFromClient()
                    ?: BoundAudioForegroundService.requestStop(this)
            }
        }
    }

    private fun onRandomSeekClicked() {
        // Кнопка прихована в STARTED_ONLY; цей шлях лише для BOUND_WITH_API.
        val svc = boundPlayer
        if (svc == null) {
            Toast.makeText(this, R.string.wait_for_bind, Toast.LENGTH_SHORT).show()
            return
        }
        svc.seekRandom()
    }

    /** Увімкнення кнопок після `onServiceConnected` (тільки bound-режим). */
    private fun setBoundPlaybackButtonsReady(ready: Boolean) {
        if (activePlayerBackend != PlayerBackend.BOUND_WITH_API) return
        binding.playButton.isEnabled = ready
        binding.stopButton.isEnabled = ready
        binding.randomSeekButton.isEnabled = ready
    }

    private fun isValidStreamUrl(raw: String): Boolean {
        val uri = raw.toUri()
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return false
        return !uri.host.isNullOrBlank()
    }
}

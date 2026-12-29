package com.borba.gravador

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.media.AudioManager
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import android.util.Log
import android.view.accessibility.AccessibilityEvent

class CallAccessibilityService : AccessibilityService() {

    private var phoneListener: PhoneStateListener? = null

    @Volatile
    private var rodando = false

    @Volatile
    private var whatsNaFrente = false

    @Volatile
    private var ultimoEventoWhats = 0L

    private var whatsGravando = false
    private var semAudioDesde = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.i("GravadorBorba", "Acessibilidade conectada")
        registrarTelefone()
        iniciarMonitorWhats()
    }

    private fun registrarTelefone() {
        val tm = getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        val listener = object : PhoneStateListener() {
            @Deprecated("Deprecated in Java")
            override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                tratarLigacaoNormal(state)
            }
        }
        phoneListener = listener
        @Suppress("DEPRECATION")
        tm.listen(listener, PhoneStateListener.LISTEN_CALL_STATE)
    }

    private fun tratarLigacaoNormal(state: Int) {
        when (state) {
            TelephonyManager.CALL_STATE_OFFHOOK -> {
                if (Prefs.bool(this, "gravar_normal", true)) {
                    iniciarGravacao("Ligacao")
                }
            }
            TelephonyManager.CALL_STATE_IDLE -> {
                if (RecorderEngine.tipoAtual == "Ligacao") {
                    pararGravacao()
                }
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pacote = event?.packageName?.toString() ?: return
        if (pacote == "com.whatsapp" || pacote == "com.whatsapp.w4b") {
            whatsNaFrente = true
            ultimoEventoWhats = System.currentTimeMillis()
        } else if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            whatsNaFrente = false
        }
    }

    private fun iniciarMonitorWhats() {
        if (rodando) return
        rodando = true
        Thread {
            while (rodando) {
                try {
                    verificarWhats()
                    Thread.sleep(700)
                } catch (_: InterruptedException) {
                    break
                } catch (e: Exception) {
                    Log.w("GravadorBorba", "Monitor WhatsApp", e)
                }
            }
        }.apply {
            name = "monitor-whatsapp"
            isDaemon = true
            start()
        }
    }

    private fun verificarWhats() {
        if (!Prefs.bool(this, "gravar_whats", true)) return
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val emComunicacao = am.mode == AudioManager.MODE_IN_COMMUNICATION
        val whatsRecente = whatsNaFrente ||
            (System.currentTimeMillis() - ultimoEventoWhats < 15000)

        if (emComunicacao && whatsRecente && !RecorderEngine.gravando) {
            whatsGravando = true
            semAudioDesde = 0L
            iniciarGravacao("WhatsApp")
        } else if (whatsGravando) {
            if (emComunicacao) {
                semAudioDesde = 0L
            } else if (semAudioDesde == 0L) {
                semAudioDesde = System.currentTimeMillis()
            } else if (System.currentTimeMillis() - semAudioDesde > 2000) {
                whatsGravando = false
                semAudioDesde = 0L
                if (RecorderEngine.tipoAtual == "WhatsApp") {
                    pararGravacao()
                }
            }
        }
    }

    private fun iniciarGravacao(tipo: String) {
        if (RecorderEngine.iniciar(this, tipo)) {
            RecordingService.iniciar(this, tipo)
        }
    }

    private fun pararGravacao() {
        RecorderEngine.parar(this)
        RecordingService.parar(this)
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        rodando = false
        try {
            val tm = getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
            phoneListener?.let {
                @Suppress("DEPRECATION")
                tm.listen(it, PhoneStateListener.LISTEN_NONE)
            }
        } catch (_: Exception) {
        }
        super.onDestroy()
    }
}

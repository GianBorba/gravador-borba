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
    private var ligacaoIdleDesde = 0L
    private var ultimaTentativaInicio = 0L
    private var ultimoTipoTentativa = ""

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.i("GravadorBorba", "Acessibilidade conectada")
        registrarTelefone()
        iniciarMonitor()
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
                ligacaoIdleDesde = 0L
                RecorderEngine.limparParadaManual("Ligacao")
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

    private fun iniciarMonitor() {
        if (rodando) return
        rodando = true
        Thread {
            while (rodando) {
                try {
                    verificarLigacaoNormal()
                    verificarWhats()
                    Thread.sleep(700)
                } catch (_: InterruptedException) {
                    break
                } catch (e: Exception) {
                    Log.w("GravadorBorba", "Monitor de ligacoes", e)
                }
            }
        }.apply {
            name = "monitor-ligacoes"
            isDaemon = true
            start()
        }
    }

    // Plano B: confere o estado da ligacao na marra a cada 700ms.
    // Na v1 a parada dependia so do aviso IDLE do PhoneStateListener
    // e em alguns aparelhos ele nao chega, ai gravava o ambiente
    // por minutos depois de desligar.
    private fun verificarLigacaoNormal() {
        val tm = getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        @Suppress("DEPRECATION")
        val estado = tm.callState
        val agora = System.currentTimeMillis()

        if (estado == TelephonyManager.CALL_STATE_IDLE) {
            RecorderEngine.limparParadaManual("Ligacao")
            if (RecorderEngine.gravando && RecorderEngine.tipoAtual == "Ligacao") {
                if (ligacaoIdleDesde == 0L) {
                    ligacaoIdleDesde = agora
                } else if (agora - ligacaoIdleDesde > 1500) {
                    ligacaoIdleDesde = 0L
                    Log.i("GravadorBorba", "Parando Ligacao pelo monitor (IDLE)")
                    pararGravacao()
                }
            } else {
                ligacaoIdleDesde = 0L
            }
            return
        }

        ligacaoIdleDesde = 0L
        if (estado == TelephonyManager.CALL_STATE_OFFHOOK &&
            Prefs.bool(this, "gravar_normal", true) &&
            !RecorderEngine.gravando &&
            !whatsGravando &&
            !RecorderEngine.paradaManualNesta("Ligacao")
        ) {
            iniciarGravacao("Ligacao")
        }
    }

    private fun verificarWhats() {
        if (!Prefs.bool(this, "gravar_whats", true)) return
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val emComunicacao = am.mode == AudioManager.MODE_IN_COMMUNICATION
        val whatsRecente = whatsNaFrente ||
            (System.currentTimeMillis() - ultimoEventoWhats < 15000)

        if (!emComunicacao && !whatsGravando) {
            RecorderEngine.limparParadaManual("WhatsApp")
        }

        if (emComunicacao && whatsRecente && !RecorderEngine.gravando &&
            !RecorderEngine.paradaManualNesta("WhatsApp")
        ) {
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
                RecorderEngine.limparParadaManual("WhatsApp")
                if (RecorderEngine.tipoAtual == "WhatsApp") {
                    pararGravacao()
                }
            }
        }
    }

    private fun iniciarGravacao(tipo: String) {
        // NAO comeca a gravar aqui. Quem grava e o RecordingService,
        // depois de subir como servico em primeiro plano. Na v1 a
        // gravacao comecava aqui, antes do servico, e o Android
        // entregava silencio durante a chamada.
        val agora = System.currentTimeMillis()
        if (tipo == ultimoTipoTentativa && agora - ultimaTentativaInicio < 3000) return
        ultimoTipoTentativa = tipo
        ultimaTentativaInicio = agora
        Log.i("GravadorBorba", "Pedindo gravacao de " + tipo + " ao servico")
        RecordingService.iniciar(this, tipo)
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

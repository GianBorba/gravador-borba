package com.borba.gravador

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.text.Normalizer
import java.util.Locale

class CallAccessibilityService : AccessibilityService() {

    private var phoneListener: PhoneStateListener? = null
    private val handlerPrincipal = Handler(Looper.getMainLooper())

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

    // Controle do clique no botao de viva-voz (v1.2)
    @Volatile
    private var tentativasClique = 0

    @Volatile
    private var clicouVivaVoz = false

    @Volatile
    private var ultimoCliqueMs = 0L

    @Volatile
    private var gravacaoCliqueId = ""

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
                    agendarCliqueVivaVoz()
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

    // ---- v1.2: clicar no botao de viva-voz na tela da ligacao ----
    // Pedir o alto-falante pelo AudioManager nao funcionou na ligacao
    // normal: o Android da prioridade pra quem controla a chamada
    // (o app de telefone) e ignora o nosso pedido. Entao a
    // acessibilidade procura o botao na tela e clica nele, igual
    // ao dedo do usuario.
    private fun agendarCliqueVivaVoz() {
        if (!RecorderEngine.gravando || RecorderEngine.tipoAtual == "Manual") {
            tentativasClique = 0
            clicouVivaVoz = false
            gravacaoCliqueId = ""
            return
        }
        if (!Prefs.bool(this, "viva_voz", true)) return
        val id = RecorderEngine.arquivoAtualNome
        if (id != gravacaoCliqueId) {
            gravacaoCliqueId = id
            tentativasClique = 0
            clicouVivaVoz = false
            ultimoCliqueMs = 0L
        }
        if (clicouVivaVoz || tentativasClique >= 15) return
        val agora = System.currentTimeMillis()
        if (agora - ultimoCliqueMs < 1200) return
        ultimoCliqueMs = agora
        handlerPrincipal.post { tentarClicarVivaVoz() }
    }

    private fun tentarClicarVivaVoz() {
        try {
            if (!RecorderEngine.gravando || RecorderEngine.tipoAtual == "Manual") return
            if (RecorderEngine.vivaVozLigado(this)) {
                clicouVivaVoz = true
                RecorderEngine.definirVivaVozStatus("Viva-voz: ligado")
                return
            }
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val emChamada = if (RecorderEngine.tipoAtual == "WhatsApp") {
                am.mode == AudioManager.MODE_IN_COMMUNICATION
            } else {
                val tm = getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
                @Suppress("DEPRECATION")
                tm.callState == TelephonyManager.CALL_STATE_OFFHOOK
            }
            if (!emChamada) return

            val raiz = rootInActiveWindow
            if (raiz == null) {
                RecorderEngine.definirVivaVozStatus(
                    "Viva-voz: nao consegui ler a tela da ligacao " +
                        "(se continuar assim, desliga e liga a acessibilidade)"
                )
                return
            }
            val pacote = raiz.packageName?.toString() ?: ""
            if (pacote == packageName) return

            tentativasClique++
            val achado = procurarBotaoVivaVoz(raiz, 0, intArrayOf(0))
            if (achado == null) {
                RecorderEngine.definirVivaVozStatus(
                    "Viva-voz: botao nao encontrado na tela (" + pacote +
                        "), tentativa " + tentativasClique
                )
                Log.i("GravadorBorba", "Botao viva-voz nao achado em " + pacote)
                return
            }
            val node = achado.first
            val descricao = achado.second.take(60)
            if (node.isSelected || node.isChecked) {
                clicouVivaVoz = true
                RecorderEngine.definirVivaVozStatus("Viva-voz: ja estava ligado (" + descricao + ")")
                return
            }
            val clicavel = ancestralClicavel(node) ?: node
            val ok = clicavel.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            Log.i(
                "GravadorBorba",
                "Clique viva-voz em " + pacote + " [" + descricao + "] ok=" + ok
            )
            if (ok) {
                clicouVivaVoz = true
                RecorderEngine.definirVivaVozStatus("Viva-voz: cliquei no botao (" + descricao + ")")
                handlerPrincipal.postDelayed({
                    if (RecorderEngine.gravando) {
                        if (RecorderEngine.vivaVozLigado(this)) {
                            RecorderEngine.definirVivaVozStatus("Viva-voz: ligado")
                        } else {
                            clicouVivaVoz = false
                            RecorderEngine.definirVivaVozStatus(
                                "Viva-voz: cliquei mas ainda nao ligou, tentando de novo"
                            )
                        }
                    }
                }, 1500)
            } else {
                RecorderEngine.definirVivaVozStatus(
                    "Viva-voz: achei o botao mas o clique falhou (" + descricao + ")"
                )
            }
        } catch (e: Exception) {
            Log.w("GravadorBorba", "Tentativa de clicar no viva-voz", e)
        }
    }

    private fun procurarBotaoVivaVoz(
        node: AccessibilityNodeInfo,
        profundidade: Int,
        contador: IntArray
    ): Pair<AccessibilityNodeInfo, String>? {
        if (profundidade > 14) return null
        contador[0]++
        if (contador[0] > 500) return null
        val texto = normalizar(
            listOfNotNull(
                node.text?.toString(),
                node.contentDescription?.toString(),
                node.viewIdResourceName
            ).joinToString(" ")
        )
        if (ehBotaoVivaVoz(texto)) return Pair(node, texto)
        for (i in 0 until node.childCount) {
            val filho = node.getChild(i) ?: continue
            val achado = procurarBotaoVivaVoz(filho, profundidade + 1, contador)
            if (achado != null) return achado
        }
        return null
    }

    private fun ehBotaoVivaVoz(texto: String): Boolean {
        val positivos = listOf(
            "viva-voz", "viva voz", "alto-falante", "alto falante",
            "speaker", "loudspeaker", "altavoz", "haut-parleur"
        )
        if (positivos.none { texto.contains(it) }) return false
        // Nao clica se o rotulo diz que ja esta ligado / e pra desligar.
        // " desativado" nao cai no " ativado" por causa do espaco.
        val negativos = listOf(
            "desativar", "desligar", "turn off", "disable", "desactivar",
            " ativado", " ligado", " enabled", " is on"
        )
        if (negativos.any { texto.contains(it) }) return false
        return true
    }

    private fun ancestralClicavel(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var atual: AccessibilityNodeInfo? = node
        repeat(5) {
            val a = atual ?: return null
            if (a.isClickable && a.isEnabled) return a
            atual = a.parent
        }
        return null
    }

    private fun normalizar(s: String): String {
        val semAcento = Normalizer.normalize(s, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
        return semAcento.lowercase(Locale.ROOT)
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

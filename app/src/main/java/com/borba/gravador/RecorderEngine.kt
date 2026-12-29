package com.borba.gravador

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Build
import android.os.Environment
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object RecorderEngine {
    private const val TAG = "GravadorBorba"
    private var recorder: MediaRecorder? = null
    private var arquivoAtual: File? = null
    private var speakerAnterior: Boolean? = null

    @Volatile
    var gravando: Boolean = false
        private set

    @Volatile
    var tipoAtual: String = ""
        private set

    @Synchronized
    fun iniciar(context: Context, tipo: String): Boolean {
        if (gravando) return false
        val ctx = context.applicationContext
        return try {
            if (tipo != "Manual" && Prefs.bool(ctx, "viva_voz", true)) {
                ligarVivaVoz(ctx)
            }
            val dir = File(
                ctx.getExternalFilesDir(Environment.DIRECTORY_MUSIC),
                "Gravacoes"
            ).apply { mkdirs() }
            val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
            val arquivo = File(dir, tipo + "_" + stamp + ".m4a")

            val fonteNome = Prefs.texto(ctx, "fonte_audio", "VOICE_RECOGNITION")
            val fonte = when (fonteNome) {
                "MIC" -> MediaRecorder.AudioSource.MIC
                "VOICE_COMMUNICATION" -> MediaRecorder.AudioSource.VOICE_COMMUNICATION
                else -> MediaRecorder.AudioSource.VOICE_RECOGNITION
            }

            val rec = if (Build.VERSION.SDK_INT >= 31) {
                MediaRecorder(ctx)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            rec.setAudioSource(fonte)
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            rec.setAudioEncodingBitRate(128000)
            rec.setAudioSamplingRate(44100)
            rec.setOutputFile(arquivo.absolutePath)
            rec.prepare()
            rec.start()

            recorder = rec
            arquivoAtual = arquivo
            tipoAtual = tipo
            gravando = true
            Log.i(TAG, "Gravando " + tipo + " em " + arquivo.name + " fonte=" + fonteNome)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Falha ao iniciar gravacao", e)
            try { recorder?.release() } catch (_: Exception) {}
            recorder = null
            arquivoAtual = null
            tipoAtual = ""
            gravando = false
            restaurarAudio(ctx)
            false
        }
    }

    @Synchronized
    fun parar(context: Context): File? {
        if (!gravando) return null
        val arquivo = arquivoAtual
        try {
            recorder?.stop()
        } catch (e: Exception) {
            Log.w(TAG, "stop() falhou (gravacao muito curta?)", e)
        }
        try { recorder?.release() } catch (_: Exception) {}
        recorder = null
        arquivoAtual = null
        tipoAtual = ""
        gravando = false
        restaurarAudio(context.applicationContext)
        Log.i(TAG, "Gravacao parada: " + arquivo?.name)
        return arquivo
    }

    @Suppress("DEPRECATION")
    private fun ligarVivaVoz(ctx: Context) {
        try {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            speakerAnterior = am.isSpeakerphoneOn
            if (Build.VERSION.SDK_INT >= 31) {
                val altoFalante = am.availableCommunicationDevices
                    .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                if (altoFalante != null) {
                    am.setCommunicationDevice(altoFalante)
                } else {
                    am.isSpeakerphoneOn = true
                }
            } else {
                am.isSpeakerphoneOn = true
            }
        } catch (e: Exception) {
            Log.w(TAG, "Nao conseguiu ligar viva-voz", e)
        }
    }

    @Suppress("DEPRECATION")
    private fun restaurarAudio(ctx: Context) {
        try {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (Build.VERSION.SDK_INT >= 31) {
                am.clearCommunicationDevice()
            } else {
                am.isSpeakerphoneOn = speakerAnterior ?: false
            }
        } catch (_: Exception) {
        }
        speakerAnterior = null
    }
}

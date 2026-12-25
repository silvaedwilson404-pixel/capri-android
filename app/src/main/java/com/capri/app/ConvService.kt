 package com.capri.app

 import android.Manifest
 import android.app.Notification
 import android.app.NotificationChannel
 import android.app.NotificationManager
 import android.app.PendingIntent
 import android.app.Service
 import android.content.Context
 import android.content.Intent
 import android.content.pm.PackageManager
 import android.content.pm.ServiceInfo
 import android.os.Build
 import android.os.Bundle
 import android.os.Handler
 import android.os.IBinder
 import android.os.Looper
 import android.os.PowerManager
 import android.speech.RecognitionListener
 import android.speech.RecognizerIntent
 import android.speech.SpeechRecognizer
 import android.widget.Toast
 import java.io.File
 import java.util.concurrent.CountDownLatch
 import java.util.concurrent.TimeUnit

 class ConvService : Service() {
     private val main = Handler(Looper.getMainLooper())
     private var rec: SpeechRecognizer? = null
     private var silent = 0
     private var errors = 0
     private var active = false
     private var wl: PowerManager.WakeLock? = null
     private val maxRun = Runnable { finish("Encerrei a conversa depois de 30 minutos.") }

     @Volatile
     private var endAfter = false

     private val faces = listOf("calm", "laugh", "smug", "aside", "look", "many", "wide")
     private val byes = listOf(
         "tchau", "encerrar conversa", "encerra a conversa", "fim da conversa",
         "chega de conversar", "para de conversar", "parar conversa"
     )
     private val mStops = listOf(
         "para", "parar", "pare", "para a música", "para a musica",
         "parar a música", "parar a musica", "desliga a música", "desliga a musica"
     )
     private val mPauses = listOf("pausa", "pausar", "pausa a música", "pausa a musica")
     private val mResumes = listOf(
         "continua", "continuar", "continua a música", "continua a musica", "retoma"
     )
     private val mPlays = listOf(
         "toca ", "tocar ", "toque ", "põe ", "poe ", "coloca ", "colocar ", "reproduz "
     )
     private val photoOnly = listOf(
         "tira uma foto", "tirar uma foto", "olha essa foto", "olha a foto", "olha esta foto",
         "lê essa foto", "le essa foto", "lê o texto", "le o texto",
         "analisa a foto", "analisa essa foto"
     )

     companion object {
         @Volatile
         var running = false

         fun start(ctx: Context) {
             val i = Intent(ctx, ConvService::class.java)
             if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
         }
     }

     override fun onBind(intent: Intent?): IBinder? = null

     private fun note(text: String) {
         try {
             File(filesDir, "crash.txt").writeText(java.util.Date().toString() + "\nConv: " + text)
         } catch (e: Exception) {
         }
     }

     private fun lock() {
         try {
             val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
             val l = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "capri:conversa")
             l.acquire(31 * 60 * 1000L)
             wl = l
         } catch (e: Exception) {
         }
     }

     private fun unlock() {
         try {
             if (wl?.isHeld == true) wl?.release()
         } catch (e: Exception) {
         }
         wl = null
     }

     private fun buildNotification(info: String = "Fale normalmente. Diga tchau para encerrar."): Notification {
         val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
         nm.createNotificationChannel(
             NotificationChannel("capri_conv", "Capri conversando", NotificationManager.IMPORTANCE_LOW)
         )
         val stop = PendingIntent.getService(
             this, 5,
             Intent(this, ConvService::class.java).setAction("STOP_CONV"),
             PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
         )
         return Notification.Builder(this, "capri_conv")
             .setContentTitle("Capri conversando")
             .setContentText(info)
             .setSmallIcon(android.R.drawable.ic_btn_speak_now)
             .addAction(Notification.Action.Builder(0, "Encerrar", stop).build())
             .build()
     }

     private fun status(text: String, color: String, notif: Boolean = true) {
         try {
             if (Speaker.capriOn(this)) {
                 startService(
                     Intent(this, OverlayService::class.java)
                         .setAction("STATUS")
                         .putExtra("text", text)
                         .putExtra("color", color)
                 )
             }
         } catch (e: Exception) {
         }
         if (notif) {
             try {
                 val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
                 val info = if (text.isEmpty()) "Fale normalmente. Diga tchau para encerrar." else text
                 nm.notify(3, buildNotification(info))
             } catch (e: Exception) {
             }
         }
     }

     override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
         if (intent?.action == "STOP_CONV") {
             finish("Conversa encerrada.")
             return START_NOT_STICKY
         }
         val n = buildNotification()
         try {
             if (Build.VERSION.SDK_INT >= 29) {
                 startForeground(3, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
             } else {
                 startForeground(3, n)
             }
         } catch (e: Exception) {
             note("startForeground: " + e.message)
             stopSelf()
             return START_NOT_STICKY
         }
         if (active) return START_NOT_STICKY
         if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
             finish("Sem permissão de microfone.")
             return START_NOT_STICKY
         }
         if (!SpeechRecognizer.isRecognitionAvailable(this)) {
             finish("Este celular não tem reconhecimento de voz disponível.")
             return START_NOT_STICKY
         }
         active = true
         running = true
         silent = 0
         errors = 0
         endAfter = false
         lock()
         main.postDelayed(maxRun, 30 * 60 * 1000L)
         WakeService.pause()
         Speaker.say(this, "Pode falar.") { main.post { listen() } }
         return START_NOT_STICKY
     }

     private fun listen() {
         if (!active) return
         status("OUVINDO", "#ff2d6f")
         try {
             rec?.destroy()
         } catch (e: Exception) {
         }
         val r = SpeechRecognizer.createSpeechRecognizer(this)
         rec = r
         r.setRecognitionListener(object : RecognitionListener {
             override fun onReadyForSpeech(params: Bundle?) {}

             override fun onBeginningOfSpeech() {}

             override fun onRmsChanged(rmsdB: Float) {}

             override fun onBufferReceived(buffer: ByteArray?) {}

             override fun onEndOfSpeech() {}

             override fun onPartialResults(partialResults: Bundle?) {}

             override fun onEvent(eventType: Int, params: Bundle?) {}

             override fun onError(error: Int) {
                 recError(error)
             }

             override fun onResults(results: Bundle?) {
                 val said = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                 if (said.isNullOrBlank()) recError(SpeechRecognizer.ERROR_NO_MATCH) else heard(said)
             }
         })
         val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
         i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
         i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
         i.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
         i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
         i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
         try {
             r.startListening(i)
         } catch (e: Exception) {
             note("startListening: " + e.message)
             finish("Não consegui ouvir: " + e.message)
         }
     }

     private fun recError(code: Int) {
         if (!active) return
         if (code == SpeechRecognizer.ERROR_NO_MATCH || code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
             silent++
             if (silent >= 3) {
                 finish("Encerrei a conversa por silêncio.")
                 return
             }
             main.postDelayed({ listen() }, 400)

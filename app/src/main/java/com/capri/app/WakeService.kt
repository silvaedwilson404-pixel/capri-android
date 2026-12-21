 package com.capri.app

 import android.app.AlarmManager
 import android.app.Notification
 import android.app.NotificationChannel
 import android.app.NotificationManager
 import android.app.PendingIntent
 import android.app.Service
 import android.content.BroadcastReceiver
 import android.content.Context
 import android.content.Intent
 import android.content.pm.ServiceInfo
 import android.os.Build
 import android.os.Handler
 import android.os.IBinder
 import android.os.Looper
 import android.widget.Toast
 import org.json.JSONObject
 import org.vosk.Model
 import org.vosk.Recognizer
 import org.vosk.android.RecognitionListener
 import org.vosk.android.SpeechService
 import java.io.File
 import java.net.HttpURLConnection
 import java.net.URL
 import java.text.SimpleDateFormat
 import java.util.Calendar
 import java.util.Date
 import java.util.Locale
 import java.util.zip.ZipInputStream

 class WakeWindowReceiver : BroadcastReceiver() {
     override fun onReceive(context: Context, intent: Intent) {
         WakeService.windowCheck()
     }
 }

 class WakeService : Service() {
     private var model: Model? = null
     private var speech: SpeechService? = null
     private var recognizer: Recognizer? = null
     private var listening = false
     private var started = false
     private var muted = false
     private var outside = false
     private var muteUntil = 0L
     private var lastWake = 0L
     private var failMsg = ""
     private var lastCode = 0
     private var lastLogged = ""
     private val main = Handler(Looper.getMainLooper())
     private val resumeRun = Runnable { resumeNow() }
     private val unmuteRun = Runnable { unmute() }
     private val trigHigh = Regex("\\b(capri|cape|capre|cabri)\\b")
     private val trigNormal = Regex("\\bcapri\\b")
     private val urls = listOf(
         "https://alphacephei.com/vosk/models/vosk-model-small-pt-0.3.zip",
         "https://huggingface.co/rhasspy/vosk-models/resolve/main/pt/vosk-model-small-pt-0.3.zip"
     )

     private val listener = object : RecognitionListener {
         override fun onPartialResult(hypothesis: String?) {
             heard(hypothesis, false)
         }

         override fun onResult(hypothesis: String?) {
             heard(hypothesis, true)
         }

         override fun onFinalResult(hypothesis: String?) {}

         override fun onError(exception: Exception?) {
             say("Erro na escuta: " + exception?.message)
         }

         override fun onTimeout() {}
     }

     companion object {
         private var instance: WakeService? = null

         fun resume() {
             val s = instance ?: return
             s.main.post { s.resumeNow() }
         }

         fun pause() {
             val s = instance ?: return
             s.main.post {
                 s.main.removeCallbacks(s.resumeRun)
                 s.pauseNow()
             }
         }

         fun windowCheck() {
             val s = instance ?: return
             s.main.post { s.applyWindow() }
         }

         fun reload() {
             val s = instance ?: return
             s.main.post { s.reloadNow() }
         }
     }

     override fun onBind(intent: Intent?): IBinder? = null

     override fun onCreate() {
         super.onCreate()
         instance = this
     }

     override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
         val action = intent?.action
         if (action == "STOP_WAKE") {
             getSharedPreferences("capri", Context.MODE_PRIVATE)
                 .edit().putBoolean("wake_on", false).apply()
             cancelWindow()
             stopSelf()
             return START_NOT_STICKY
         }
         if (action == "MUTE" || action == "UNMUTE") {
             if (!started) {
                 stopSelf()
                 return START_NOT_STICKY
             }
             if (action == "MUTE") {
                 mute(intent?.getIntExtra("min", 60) ?: 60)
             } else {
                 unmute()
             }
             return START_NOT_STICKY
         }
         val n = buildNotification()
         if (Build.VERSION.SDK_INT >= 29) {
             startForeground(2, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
         } else {
             startForeground(2, n)
         }
         if (!started) {
             started = true
             loadModel()
         } else {
             applyWindow()
             resumeNow()
         }
         return START_NOT_STICKY
     }

     private fun say(text: String) {
         main.post {
             Toast.makeText(applicationContext, text, Toast.LENGTH_LONG).show()
         }
     }

     private fun note(text: String) {
         try {
             File(filesDir, "crash.txt").writeText(java.util.Date().toString() + "\nWake: " + text)
         } catch (e: Exception) {
         }
     }

     private fun two(x: Int): String = String.format("%02d", x)

     private fun pending(code: Int, action: String, min: Int): PendingIntent {
         return PendingIntent.getService(
             this, code,
             Intent(this, WakeService::class.java).setAction(action).putExtra("min", min),
             PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
         )
     }

     private fun windowPending(): PendingIntent {
         return PendingIntent.getBroadcast(
             this, 7,
             Intent(this, WakeWindowReceiver::class.java).setAction("com.capri.app.WAKE_WINDOW"),
             PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
         )
     }

     private fun buildNotification(): Notification {
         val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
         nm.createNotificationChannel(
             NotificationChannel("capri_wake", "Capri ouvindo", NotificationManager.IMPORTANCE_LOW)
         )
         val p = getSharedPreferences("capri", Context.MODE_PRIVATE)
         val b = Notification.Builder(this, "capri_wake")
             .setSmallIcon(android.R.drawable.ic_btn_speak_now)
         if (muted) {
             val hm = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(muteUntil))
             b.setContentTitle("Capri silenciada")
             b.setContentText("Volto a ouvir às " + hm)
             b.addAction(Notification.Action.Builder(0, "Voltar a ouvir", pending(4, "UNMUTE", 0)).build())
         } else if (outside) {
             b.setContentTitle("Capri fora do horário")
             b.setContentText("Volto a ouvir às " + p.getInt("win_from", 8) + "h")
         } else {
             b.setContentTitle("Capri está ouvindo")
             b.setContentText("Diga Capri para me chamar")
             b.addAction(Notification.Action.Builder(0, "Silenciar 1h", pending(3, "MUTE", 60)).build())
         }
         b.addAction(Notification.Action.Builder(0, "Parar", pending(2, "STOP_WAKE", 0)).build())
         return b.build()
     }

     private fun refreshNotification() {
         try {
             val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
             nm.notify(2, buildNotification())
         } catch (e: Exception) {
         }
     }

     private fun mute(min: Int) {
         val m = Math.max(1, Math.min(min, 720))
         muted = true
         muteUntil = System.currentTimeMillis() + m * 60000L
         main.removeCallbacks(resumeRun)
         main.removeCallbacks(unmuteRun)
         pauseNow()
         main.postDelayed(unmuteRun, m * 60000L)
         refreshNotification()
     }

     private fun unmute() {
         muted = false
         main.removeCallbacks(unmuteRun)
         refreshNotification()
         resumeNow()
     }

     private fun inWindow(): Boolean {
         val p = getSharedPreferences("capri", Context.MODE_PRIVATE)
         if (!p.getBoolean("win_on", false)) return true
         val h1 = p.getInt("win_from", 8)
         val h2 = p.getInt("win_to", 23)
         if (h1 == h2) return true
         val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
         return if (h1 < h2) (h >= h1 && h < h2) else (h >= h1 || h < h2)
     }

     private fun atHour(h: Int, now: Long): Long {
         val x = Calendar.getInstance()
         x.set(Calendar.HOUR_OF_DAY, h)
         x.set(Calendar.MINUTE, 0)
         x.set(Calendar.SECOND, 0)
         x.set(Calendar.MILLISECOND, 0)
         if (x.timeInMillis <= now) x.add(Calendar.DAY_OF_MONTH, 1)
         return x.timeInMillis
     }

     private fun cancelWindow() {
         try {
             val am = getSystemService(ALARM_SERVICE) as AlarmManager
             am.cancel(windowPending())
         } catch (e: Exception) {
         }
     }

     private fun scheduleWindow() {
         cancelWindow()
         val p = getSharedPreferences("capri", Context.MODE_PRIVATE)
         if (!p.getBoolean("win_on", false)) return
         val now = System.currentTimeMillis()
         val t = Math.min(
             atHour(p.getInt("win_from", 8), now),
             atHour(p.getInt("win_to", 23), now)
         ) + 5000L
         try {
             val am = getSystemService(ALARM_SERVICE) as AlarmManager
             am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, windowPending())
         } catch (e: Exception) {
         }
     }

     private fun applyWindow() {
         scheduleWindow()
         val ok = inWindow()
         if (ok == !outside) return
         outside = !ok
         if (outside) {
             main.removeCallbacks(resumeRun)
             pauseNow()
         }
         refreshNotification()
         if (!outside) resumeNow()
     }

     private fun reloadNow() {
         if (listening) {
             pauseNow()
             resumeNow()
         }
     }

     private fun sens(): Int {
         return getSharedPreferences("capri", Context.MODE_PRIVATE).getInt("wake_sens", 1)
     }

     private fun grammar(): String {
         return when (sens()) {
             2 -> "[\"capri\", \"cape\", \"capre\", \"cabri\", \"[unk]\"]"
             0 -> "[\"capri\", \"capim\", \"capela\", \"café\", \"cabra\", \"cabo\", \"[unk]\"]"
             else -> "[\"capri\", \"[unk]\"]"
         }
     }

     private fun open(url: String): HttpURLConnection? {
         var u = url
         for (i in 0 until 6) {
             val c = URL(u).openConnection() as HttpURLConnection
             c.connectTimeout = 20000
             c.readTimeout = 60000
             c.instanceFollowRedirects = false
             c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) CapriApp/1.3")
             val code = c.responseCode
             if (code in 300..399) {
                 val loc = c.getHeaderField("Location")
                 c.disconnect()
                 if (loc == null) return null
                 u = URL(URL(u), loc).toString()
                 continue
             }
             lastCode = code
             return if (code in 200..299) c else null
         }
         return null
     }

     private fun unzip(c: HttpURLConnection, root: File) {
         val rootPath = root.canonicalPath
         ZipInputStream(c.inputStream.buffered()).use { zin ->
             var entry = zin.nextEntry
             while (entry != null) {
                 val dest = File(root, entry.name)
                 if (!dest.canonicalPath.startsWith(rootPath)) {
                     throw SecurityException("arquivo inválido no zip")
                 }
                 if (entry.isDirectory) {
                     dest.mkdirs()
                 } else {
                     dest.parentFile?.mkdirs()
                     dest.outputStream().use { zin.copyTo(it) }
                 }
                 zin.closeEntry()
                 entry = zin.nextEntry
             }
         }
     }

     private fun isModel(d: File): Boolean {
         return d.isDirectory && (File(d, "am").isDirectory || File(d, "conf").isDirectory || File(d, "final.mdl").exists())
     }

     private fun findModel(dir: File, depth: Int = 0): File? {
         if (isModel(dir)) return dir
         if (depth >= 3) return null
         val kids = dir.listFiles() ?: return null
         for (k in kids) {
             if (k.isDirectory) {
                 val f = findModel(k, depth + 1)
                 if (f != null) return f
             }
         }
         return null
     }

     private fun describe(root: File): String {
         val sb = StringBuilder()
         root.listFiles()?.take(8)?.forEach { f ->
             sb.append(f.name)
             if (f.isDirectory) {
                 sb.append("/[")
                 sb.append(f.list()?.take(8)?.joinToString(",") ?: "")
                 sb.append("]")
             }
             sb.append("; ")
         }
         return sb.toString()
     }

     private fun ensureModel(): File? {
         val root = File(filesDir, "vosk")
         val ok = File(root, "model.ok")
         if (ok.exists()) {
             val found = findModel(root)
             if (found != null) return found
         }
         say("Baixando o modelo de voz (uns 31 MB)...")
         for (url in urls) {
             try {
                 root.deleteRecursively()
                 root.mkdirs()
                 val c = open(url)
                 if (c == null) {
                     failMsg = "HTTP " + lastCode + " em " + url
                     continue
                 }
                 unzip(c, root)
                 val found = findModel(root)
                 if (found != null) {
                     ok.writeText("ok")
                     return found
                 }
                 failMsg = "zip sem modelo. Conteúdo: " + describe(root)
             } catch (e: Exception) {
                 failMsg = e.javaClass.simpleName + " " + e.message + " em " + url
             }
         }
         return null
     }

     private fun loadModel() {
         Thread {
             try {
                 val dir = ensureModel()
                 if (dir == null) {
                     note(failMsg)
                     say("Não consegui preparar o modelo de voz. Abra o app Capri pelo ícone e veja o texto amarelo.")
                     main.post { stopSelf() }
                     return@Thread
                 }
                 model = Model(dir.absolutePath)
                 say("Modelo pronto. Pode dizer Capri.")
                 main.post {
                     applyWindow()
                     resumeNow()
                 }
             } catch (e: Throwable) {
                 note("Erro ao carregar o modelo: " + e.javaClass.simpleName + " " + e.message)
                 say("Erro ao carregar o modelo. Abra o app Capri pelo ícone e veja o texto amarelo.")
                 main.post { stopSelf() }
             }
         }.start()
     }

     private fun resumeNow() {
         val m = model
         if (muted || listening || m == null || ConvService.running) return
         if (!inWindow()) {
             if (!outside) applyWindow()
             return
         }
         try {
             val r = Recognizer(m, 16000.0f, grammar())
             val s = SpeechService(r, 16000.0f)
             s.startListening(listener)
             recognizer = r
             speech = s
             listening = true
         } catch (e: Throwable) {
             say("Não consegui ouvir: " + e.message)
         }
     }

     private fun pauseNow() {
         try {
             speech?.stop()
         } catch (e: Throwable) {
         }
         try {
             speech?.shutdown()
         } catch (e: Throwable) {
         }
         speech = null
         try {
             recognizer?.close()
         } catch (e: Throwable) {
         }
         recognizer = null
         listening = false
     }

     private fun heard(h: String?, isFinal: Boolean) {
         if (h == null || muted || outside) return
         val level = sens()
         if (!isFinal && level == 0) return
         val text = try {
             val o = JSONObject(h)
             o.optString("partial", o.optString("text", ""))
         } catch (e: Exception) {
             ""
         }
         val low = text.lowercase().trim()
         if (low.isNotEmpty() && low != lastLogged) {
             lastLogged = low
             try {
                 val f = File(filesDir, "heard.txt")
                 val old = if (f.exists()) f.readLines() else emptyList()
                 f.writeText((old + low).takeLast(25).joinToString("\n"))
             } catch (e: Exception) {
             }
         }
         val re = if (level == 2) trigHigh else trigNormal
         if (re.containsMatchIn(low)) onWake()
     }

     private fun onWake() {
         main.post {
             if (!listening || muted) return@post
             val now = System.currentTimeMillis()
             if (now - lastWake < 4000) return@post
             lastWake = now
             pauseNow()
             try {
                 startActivity(
                     Intent(this, ChatActivity::class.java)
                         .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                 )
             } catch (e: Exception) {
             }
             main.removeCallbacks(resumeRun)
             main.postDelayed(resumeRun, 90000)
         }
     }

     override fun onDestroy() {
         main.removeCallbacks(resumeRun)
         main.removeCallbacks(unmuteRun)
         cancelWindow()
         pauseNow()
         try {
             model?.close()
         } catch (e: Throwable) {
         }
         model = null
         instance = null
         super.onDestroy()
     }
 }

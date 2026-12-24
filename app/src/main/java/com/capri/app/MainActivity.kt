 package com.capri.app

 import android.Manifest
 import android.app.Activity
 import android.app.AlertDialog
 import android.content.ActivityNotFoundException
 import android.content.ClipData
 import android.content.ClipboardManager
 import android.content.ContentValues
 import android.content.Context
 import android.content.Intent
 import android.content.pm.PackageManager
 import android.graphics.BitmapFactory
 import android.graphics.Color
 import android.graphics.Typeface
 import android.graphics.drawable.GradientDrawable
 import android.net.Uri
 import android.os.Build
 import android.os.Bundle
 import android.provider.MediaStore
 import android.provider.Settings
 import android.speech.RecognizerIntent
 import android.text.InputType
 import android.view.Gravity
 import android.view.View
 import android.view.WindowManager
 import android.view.inputmethod.EditorInfo
 import android.widget.Button
 import android.widget.EditText
 import android.widget.ImageView
 import android.widget.LinearLayout
 import android.widget.ScrollView
 import android.widget.TextView
 import android.widget.Toast
 import org.json.JSONArray
 import java.io.File

 class MainActivity : Activity() {
     private val MATCH = LinearLayout.LayoutParams.MATCH_PARENT
     private val WRAP = LinearLayout.LayoutParams.WRAP_CONTENT
     private val faces = listOf("calm", "laugh", "smug", "aside", "look", "many", "wide")
     private val photoWords = listOf(
         "olha essa foto", "olha a foto", "olha esta foto", "olha essa imagem",
         "tira uma foto", "tirar uma foto", "lê essa foto", "le essa foto",
         "lê o texto da foto", "lê o texto dessa foto", "le o texto dessa foto",
         "analisa a foto", "analisa essa foto"
     )
     private lateinit var list: LinearLayout
     private lateinit var scroll: ScrollView
     private lateinit var input: EditText
     private lateinit var faceView: ImageView
     private var camUri: Uri? = null
     private var pendingQ = ""

     private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

     private fun style(b: Button) {
         b.setTextColor(Color.WHITE)
         b.typeface = Typeface.MONOSPACE
         b.isAllCaps = true
         b.textSize = 12f
         val g = GradientDrawable()
         g.setColor(Color.parseColor("#1a1428"))
         g.setStroke(dp(2), Color.parseColor("#7b3ff2"))
         g.cornerRadius = dp(12).toFloat()
         b.background = g
         b.stateListAnimator = null
     }

     private fun cell(): LinearLayout.LayoutParams {
         val lp = LinearLayout.LayoutParams(0, dp(44), 1f)
         lp.setMargins(dp(2), dp(4), dp(2), dp(4))
         return lp
     }

     override fun onCreate(savedInstanceState: Bundle?) {
         super.onCreate(savedInstanceState)
         window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
         if (Build.VERSION.SDK_INT >= 33 &&
             checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED
         ) {
             requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
         }

         val root = LinearLayout(this)
         root.orientation = LinearLayout.VERTICAL
         root.setBackgroundColor(Color.parseColor("#1a1625"))
         root.setPadding(dp(12), dp(8), dp(12), dp(8))

         val head = LinearLayout(this)
         head.orientation = LinearLayout.HORIZONTAL
         head.gravity = Gravity.CENTER_VERTICAL
         faceView = ImageView(this)
         faceView.scaleType = ImageView.ScaleType.CENTER_CROP
         head.addView(faceView, LinearLayout.LayoutParams(dp(48), dp(48)))
         val title = TextView(this)
         title.text = "CAPRI"
         title.setTextColor(Color.WHITE)
         title.setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
         title.textSize = 18f
         title.setPadding(dp(12), 0, 0, 0)
         head.addView(title, LinearLayout.LayoutParams(0, WRAP, 1f))
         val menu = Button(this)
         menu.text = "⋯"
         menu.setOnClickListener { showMenu() }
         style(menu)
         head.addView(menu, LinearLayout.LayoutParams(dp(56), dp(44)))
         root.addView(head)

         scroll = ScrollView(this)
         list = LinearLayout(this)
         list.orientation = LinearLayout.VERTICAL
         scroll.addView(list)
         root.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))

         val actions = LinearLayout(this)
         actions.orientation = LinearLayout.HORIZONTAL
         val mic = Button(this)
         mic.text = "Falar"
         mic.setOnClickListener { listenOnce() }
         style(mic)
         actions.addView(mic, cell())
         val photo = Button(this)
         photo.text = "Foto"
         photo.setOnClickListener {
             val q = input.text.toString().trim()
             input.setText("")
             pickPhoto(q)
         }
         style(photo)
         actions.addView(photo, cell())
         val conv = Button(this)
         conv.text = "Conversar"
         conv.setOnClickListener { toggleConversation() }
         style(conv)
         actions.addView(conv, cell())
         root.addView(actions)

         val row = LinearLayout(this)
         row.orientation = LinearLayout.HORIZONTAL
         row.gravity = Gravity.CENTER_VERTICAL
         input = EditText(this)
         input.hint = "Escreva para a Capri"
         input.setTextColor(Color.WHITE)
         input.setHintTextColor(Color.parseColor("#8a7fa8"))
         input.typeface = Typeface.MONOSPACE
         input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
         input.imeOptions = EditorInfo.IME_ACTION_SEND
         input.setOnEditorActionListener { _, id, _ ->
             if (id == EditorInfo.IME_ACTION_SEND) {
                 send()
                 true
             } else {
                 false
             }
         }
         row.addView(input, LinearLayout.LayoutParams(0, WRAP, 1f))
         val sendBtn = Button(this)
         sendBtn.text = "Enviar"
         sendBtn.setOnClickListener { send() }
         style(sendBtn)
         row.addView(sendBtn, LinearLayout.LayoutParams(dp(92), dp(44)))
         root.addView(row)

         setContentView(root)

         setFace("calm")
         restore()
         if (list.childCount == 0) welcome()
         showCrash()
     }

     private fun addBubble(text: String, mine: Boolean): TextView {
         val t = TextView(this)
         t.text = text
         t.setTextColor(Color.WHITE)
         t.textSize = 15f
         if (!mine) t.typeface = Typeface.MONOSPACE
         t.setPadding(dp(12), dp(8), dp(12), dp(8))
         t.maxWidth = (resources.displayMetrics.widthPixels * 0.82f).toInt()
         val g = GradientDrawable()
         g.cornerRadius = dp(14).toFloat()
         if (mine) {
             g.setColor(Color.parseColor("#4a2fa0"))
         } else {
             g.setColor(Color.parseColor("#0f0b1a"))
             g.setStroke(dp(2), Color.parseColor("#7b3ff2"))
         }
         t.background = g
         t.setOnLongClickListener {
             copyText(t.text.toString())
             true
         }
         val lp = LinearLayout.LayoutParams(WRAP, WRAP)
         lp.gravity = if (mine) Gravity.END else Gravity.START
         lp.setMargins(dp(4), dp(4), dp(4), dp(4))
         list.addView(t, lp)
         down()
         return t
     }

     private fun copyText(text: String) {
         try {
             val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
             cm.setPrimaryClip(ClipData.newPlainText("Capri", text))
             Toast.makeText(this, "Copiado!", Toast.LENGTH_SHORT).show()
         } catch (e: Exception) {
         }
     }

     private fun shareText(text: String) {
         try {
             val i = Intent(Intent.ACTION_SEND)
             i.type = "text/plain"
             i.putExtra(Intent.EXTRA_TEXT, text)
             startActivity(Intent.createChooser(i, "Enviar para"))
         } catch (e: Exception) {
         }
     }

     private fun addActions(text: String) {
         val row = LinearLayout(this)
         row.orientation = LinearLayout.HORIZONTAL
         val c = Button(this)
         c.text = "Copiar"
         c.setOnClickListener { copyText(text) }
         style(c)
         row.addView(c, LinearLayout.LayoutParams(dp(110), dp(40)))
         val s = Button(this)
         s.text = "Compartilhar"
         s.setOnClickListener { shareText(text) }
         style(s)
         val slp = LinearLayout.LayoutParams(dp(150), dp(40))
         slp.leftMargin = dp(8)
         row.addView(s, slp)
         val rlp = LinearLayout.LayoutParams(WRAP, WRAP)
         rlp.gravity = Gravity.START
         rlp.setMargins(dp(4), 0, dp(4), dp(6))
         list.addView(row, rlp)
         down()
     }

     private fun cleanList(t: String): String {
         return t.replace("**", "").replace(Regex("(?m)^\\s*[-*•]\\s+"), "• ")
     }

     private fun down() {
         scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
     }

     private fun restore() {
         try {
             val arr = JSONArray(
                 getSharedPreferences("capri", Context.MODE_PRIVATE).getString("hist", "[]")
             )
             for (i in 0 until arr.length()) {
                 val o = arr.getJSONObject(i)
                 val c = o.getString("content").replace(Regex("^\\[\\w+\\]\\s*"), "")
                 addBubble(c, o.getString("role") == "user")
             }
         } catch (e: Exception) {
         }
     }

     private fun welcome() {
         addBubble(
             "Oi! Eu sou a Capri. Aqui dentro eu faço tudo que sei: alarmes, abrir apps, " +
                 "fotos, músicas, lembretes, listas, caderno e conversa. Escreva, ou toque em Falar. " +
                 "Para eu flutuar sobre os outros apps, use o menu ⋯.",
             false
         )
         if (!Settings.canDrawOverlays(this)) {
             addBubble("Para eu flutuar, toque em ⋯ e depois em Permitir sobre outros apps.", false)
         }
     }

     private fun showCrash() {
         val crash = File(filesDir, "crash.txt")
         if (crash.exists()) {
             val t = TextView(this)
             t.text = crash.readText().take(1200)
             t.setTextColor(Color.YELLOW)
             t.textSize = 9f
             list.addView(t)
         }
     }

     private fun setFace(name: String) {
         Thread {
             try {
                 val bmp = assets.open("capri/face-" + name + ".png").use {
                     BitmapFactory.decodeStream(it)
                 }
                 runOnUiThread { faceView.setImageBitmap(bmp) }
             } catch (e: Exception) {
             }
         }.start()
     }

     private fun speak(text: String) {
         val on = getSharedPreferences("capri", Context.MODE_PRIVATE).getBoolean("main_speak", true)
         if (on) Speaker.say(applicationContext, text)
     }

     private fun reply(text: String) {
         addBubble(text, false)
         speak(text)
     }

     private fun animateCapri(face: String, text: String) {
         try {
             if (Speaker.capriOn(this)) {
                 startService(
                     Intent(this, OverlayService::class.java)
                         .setAction("FACE")
                         .putExtra("face", face)
                         .putExtra("talk", Math.min(12000, 800 + text.length * 70))
                 )
             }
         } catch (e: Exception) {
         }
     }

     private fun showAnswer(holder: TextView?, answer: String, isList: Boolean = false) {
         val failed = answer.startsWith("[wide] Erro") || answer.startsWith("[wide] Deu erro")
         val m = Regex("^\\[(\\w+)\\]\\s*").find(answer)
         val tag = m?.groupValues?.get(1) ?: "calm"
         val face = if (tag in faces) tag else "calm"
         var text = answer.replace(Regex("^\\[\\w+\\]\\s*"), "").trim()
         if (isList && !failed) text = cleanList(text)      
         if (isList && !failed) Lists.setLast(this, text)
         if (holder != null) {
             holder.text = text
         } else {
             addBubble(text, false)
         }
         if (!failed && (isList || text.length > 120 || text.contains("\n"))) addActions(text)
         down()
         setFace(face)
         val spoken = if (isList && !failed) "Pronto, fiz a lista. Toque em copiar para usar." else text
         speak(spoken)
         animateCapri(face, spoken)
     }

     private fun send() {
         val q = input.text.toString().trim()
         if (q.isEmpty()) return
         input.setText("")
         process(q)
     }

     private fun process(q: String) {
         addBubble(q, true)
         val low = q.lowercase().trim().trimEnd('.', '!', '?')
         if (photoWords.any { low.startsWith(it) }) {
             pickPhoto(q)
             addBubble("Escolha a foto, ou tire uma agora.", false)
             return
         }
         if (low == "conversar" || low.startsWith("vamos conversar")) {
             toggleConversation()
             return
         }
         if (music(low)) return
         val extra = Extras.handle(this, q)
         if (extra != null) {
             reply(extra)
             if (extra.contains("\n")) addActions(extra)
             return
         }
         val wantsList = low.startsWith("lista") || low.contains("uma lista") ||
             low.contains("lista de") || low.contains("checklist") || low.contains("passo a passo")
         val holder = addBubble("...", false)
         Thread {
             val answer = try {
                 Brain.ask(applicationContext, q, wantsList)
             } catch (e: Throwable) {
                 "[wide] Deu erro: " + e.message
             }
             runOnUiThread { showAnswer(holder, answer, wantsList) }
         }.start()
     }

     private fun needAudio(): Boolean {
         val p = if (Build.VERSION.SDK_INT >= 33) {
             "android.permission.READ_MEDIA_AUDIO"
         } else {
             "android.permission.READ_EXTERNAL_STORAGE"
         }
         if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) {
             requestPermissions(arrayOf(p), 9)
             reply("Permita o acesso aos áudios e peça de novo.")
             return true
         }
         return false
     }

     private fun music(low: String): Boolean {
         if (low.contains("alarme") || low.contains("timer") ||
             low.contains("temporizador") || low.contains("despertador")
         ) {
             return false
         }
         if (MusicPlayer.isListCommand(low)) {
             if (needAudio()) return true
             val h = addBubble("Procurando...", false)
             MusicPlayer.command(applicationContext, low) { msg ->
                 runOnUiThread {
                     h.text = msg
                     down()
                 }
             }
             return true
         }
         val stops = listOf(
             "para", "parar", "pare", "para a música", "para a musica",
             "parar a música", "parar a musica", "desliga a música", "desliga a musica"
         )
         val pauses = listOf("pausa", "pausar", "pausa a música", "pausa a musica")
         val resumes = listOf(
             "continua", "continuar", "continua a música", "continua a musica", "retoma"
         )
         if (low in stops) {
             MusicPlayer.stop()
             reply("Música parada.")
             return true
         }
         if (low in pauses) {
             MusicPlayer.pause()
             reply("Música pausada.")
             return true
         }
         if (low in resumes) {
             MusicPlayer.resume()
             reply("Continuando a música.")
             return true
         }
         val starts = listOf(
             "toca ", "tocar ", "toque ", "põe ", "poe ", "coloca ", "colocar ", "reproduz "
         )
         val s = starts.firstOrNull { low.startsWith(it) } ?: return false
         if (needAudio()) return true
         val wanted = low.removePrefix(s).trim()
         val h = addBubble("Procurando...", false)
         MusicPlayer.play(applicationContext, wanted) { msg ->
             runOnUiThread {
                 h.text = msg
                 down()
             }
         }
         return true
     }

     private fun listenOnce() {
         try {
             startActivityForResult(
                 Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                     .putExtra(
                         RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                         RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                     )
                     .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR"),
                 7
             )
         } catch (e: ActivityNotFoundException) {
             reply("Seu celular não tem reconhecimento de voz.")
         }
     }

     private fun pickPhoto(question: String) {
         pendingQ = question
         val gallery = Intent(Intent.ACTION_GET_CONTENT)
         gallery.type = "image/*"
         val chooser = Intent.createChooser(gallery, "Escolha a foto ou tire uma")
         camUri = null
         try {
             val v = ContentValues()
             v.put(MediaStore.Images.Media.DISPLAY_NAME, "capri_" + System.currentTimeMillis() + ".jpg")
             v.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
             val u = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)
             if (u != null) {
                 camUri = u
                 val cam = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
                 cam.putExtra(MediaStore.EXTRA_OUTPUT, u)
                 cam.addFlags(
                     Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION
                 )
                 chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(cam))
             }
         } catch (e: Exception) {
             camUri = null
         }
         try {
             startActivityForResult(chooser, 21)
         } catch (e: Exception) {
             reply("Não consegui abrir a galeria.")
         }
     }

     private fun onPhoto(resultCode: Int, data: Intent?) {
         val cam = camUri
         camUri = null
         val picked: Uri? = if (resultCode == RESULT_OK) (data?.data ?: cam) else null
         if (cam != null && picked != cam) {
             try {
                 contentResolver.delete(cam, null, null)
             } catch (e: Exception) {
             }
         }
         if (picked == null) return
         val prefs = getSharedPreferences("capri", Context.MODE_PRIVATE)
         val key = prefs.getString("key", "") ?: ""
         if (key.isEmpty()) {
             reply("Falta colar a chave do Groq. Abra a janelinha pelo menu ⋯ e cole lá.")
             return
         }
         var q = pendingQ
         pendingQ = ""
         if (q.isEmpty()) q = "Descreva esta imagem de forma curta e comente."
         val holder = addBubble("Olhando a foto...", false)
         Vision.ask(
             applicationContext, picked, key,
             Brain.personaDesc(applicationContext),
             prefs.getString("facts", "") ?: "", q
         ) { answer ->
             runOnUiThread { showAnswer(holder, answer) }
         }
     }

     override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
         super.onActivityResult(requestCode, resultCode, data)
         if (requestCode == 21) {
             onPhoto(resultCode, data)
             return
         }
         if (requestCode == 7 && resultCode == RESULT_OK) {
             val said = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
             if (said != null) process(said)
         }
     }

     private fun toggleConversation() {
         if (ConvService.running) {
             startService(Intent(this, ConvService::class.java).setAction("STOP_CONV"))
             addBubble("Conversa encerrada.", false)
             return
         }
         if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
             requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 31)
             addBubble("Permita o microfone e toque em Conversar de novo.", false)
             return
         }
         ConvService.start(applicationContext)
         addBubble("Conversando em segundo plano. Diga tchau para encerrar.", false)
     }

     private fun showMenu() {
         val sp = getSharedPreferences("capri", Context.MODE_PRIVATE)
         val speakOn = sp.getBoolean("main_speak", true)
         val items = arrayOf(
             "Permitir sobre outros apps",
             "Ligar a Capri flutuante",
             "Desligar a Capri flutuante",
             if (speakOn) "Voz das respostas: ligada (tocar para desligar)"
             else "Voz das respostas: desligada (tocar para ligar)",
             "Abrir a janelinha (personalidades, voz, fatos)",         
             "Limpar a tela",
             "Limpar o texto amarelo de erro",
             "Sobre a Capri (versão)"
         )
         AlertDialog.Builder(this)
             .setItems(items) { _, which ->
                 when (which) {
                     0 -> startActivity(
                         Intent(
                             Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                             Uri.parse("package:" + packageName)
                         )
                     )
                     1 -> {
                         if (Settings.canDrawOverlays(this)) {
                             val i = Intent(this, OverlayService::class.java)
                             if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i)
                             addBubble("Capri flutuante ligada.", false)
                         } else {
                             addBubble("Primeiro permita sobre outros apps, no menu.", false)
                         }
                     }
                     2 -> {
                         stopService(Intent(this, OverlayService::class.java))
                         addBubble("Capri flutuante desligada.", false)
                     }
                     3 -> {
                         sp.edit().putBoolean("main_speak", !speakOn).apply()
                         addBubble(
                             if (speakOn) "Não vou mais falar as respostas aqui." else "Vou falar as respostas.",
                             false
                         )
                     }
                     4 -> startActivity(Intent(this, ChatActivity::class.java))
                                          5 -> list.removeAllViews()
                     6 -> {
                         File(filesDir, "crash.txt").delete()
                         addBubble("Texto de erro apagado. Ele some quando você reabrir o app.", false)
                     }
                     7 -> {
                         val v = try {
                             packageManager.getPackageInfo(packageName, 0).versionName
                         } catch (e: Exception) {
                             "?"
                         }
                         addBubble("Capri, versão " + v + ". Projeto de fã, sem fins lucrativos.", false)
                     }
                 }
             }
             .show()
     }
 }

 package com.capri.app

 import android.Manifest
 import android.app.Activity
 import android.content.Context
 import android.content.Intent
 import android.content.pm.PackageManager
 import android.os.Build
 import android.provider.Settings

 object Extras {
     private fun listenerOn(act: Activity): Boolean {
         val s = Settings.Secure.getString(act.contentResolver, "enabled_notification_listeners")
             ?: return false
         return s.contains(act.packageName)
     }

     private fun wake(act: Activity, low: String): String? {
         if (!low.contains("palavra de ativa")) return null
         val prefs = act.getSharedPreferences("capri", Context.MODE_PRIVATE)
         val off = listOf("desliga", "desativa", "para ", "pare ", "cancela")
         if (off.any { low.startsWith(it) }) {
             prefs.edit().putBoolean("wake_on", false).apply()
             act.startService(Intent(act, WakeService::class.java).setAction("STOP_WAKE"))
             return "Palavra de ativação desligada."
         }
         if (act.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
             act.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 11)
             return "Permita o microfone e peça de novo."
         }
         prefs.edit().putBoolean("wake_on", true).apply()
         val i = Intent(act, WakeService::class.java)
         if (Build.VERSION.SDK_INT >= 26) act.startForegroundService(i) else act.startService(i)
         return "Ligada. Na primeira vez ela baixa o modelo de voz, com internet. Depois é só dizer Capri."
     }

     fun handle(act: Activity, q: String): String? {
         val low = q.lowercase().trim().trimEnd('.', '!', '?')
         val w = wake(act, low)         
      if (low.contains("o que você ouviu") || low.contains("o que voce ouviu")) {
             val f = java.io.File(act.filesDir, "heard.txt")
             return if (f.exists()) "Ouvi por último:\n" + f.readText().takeLast(600) else "Ainda não ouvi nada."
         }
         if (w != null) return w
                  val tpWords = listOf("teleporta", "teleporte", "some daí", "some dai", "vai pra outro lugar")
         if (tpWords.any { low.startsWith(it) }) {
             act.startService(Intent(act, OverlayService::class.java).setAction("TELEPORT"))
             return "Zzzt!"
         }
              val convWords = listOf(
             "conversar", "vamos conversar", "modo conversa", "quero conversar", "conversa por voz"
         )
         if (act is ChatActivity && convWords.any { low == it || low.startsWith(it + " ") }) {
             act.startConversation()
             return "Conversa ligada."
         }
      val rem = Reminders.handle(act, low)  
      val ls = Lists.handle(act, low)
         if (ls != null) return ls      
      val nl = java.text.Normalizer.normalize(low, java.text.Normalizer.Form.NFD)
             .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
         val wp = act.getSharedPreferences("capri", Context.MODE_PRIVATE)
         val winSet = Regex(
             "^(?:escuta|escutar|ouve|ouvir|horario de escuta|horario da escuta)\\s+(?:so\\s+)?(?:das?|de)\\s+(\\d{1,2})\\s*(?:h|horas?)?\\s+(?:as|ate as|ate|a)\\s+(\\d{1,2})"
         ).find(nl)
         if (winSet != null) {
             val a = winSet.groupValues[1].toInt()
             var b = winSet.groupValues[2].toInt()
             if (b == 24) b = 0
             if (a > 23 || b > 23) return "Use horas de 0 a 23. Por exemplo: escuta das 8 às 23."
             if (a == b) return "Os dois horários são iguais. Para escutar o dia todo, fale: escuta o dia todo."
             wp.edit().putBoolean("win_on", true).putInt("win_from", a).putInt("win_to", b).apply()
             WakeService.windowCheck()
             return "Combinado. Só escuto das " + a + "h às " + b + "h. Fora disso o microfone fica desligado."
         }
         val allDay = (nl.startsWith("escuta") || nl.startsWith("escutar") || nl.startsWith("ouve") || nl.startsWith("ouvir")) &&
             (nl.contains("dia todo") || nl.contains("dia inteiro") || nl.contains("24 horas"))
         if (allDay || nl.startsWith("desliga o horario") || nl.startsWith("tira o horario")) {
             wp.edit().putBoolean("win_on", false).apply()
             WakeService.windowCheck()
             return "Certo, escuto o dia todo."
         }
         if (nl == "horario de escuta" || nl == "qual o horario de escuta") {
             return if (wp.getBoolean("win_on", false)) {
                 "Escuto das " + wp.getInt("win_from", 8) + "h às " + wp.getInt("win_to", 23) + "h."
             } else {
                 "Escuto o dia todo."
             }
         }
         if (nl.startsWith("sensibilidade")) {
             val lv = if (nl.contains("alta")) 2 else if (nl.contains("media")) 1 else if (nl.contains("baixa")) 0 else -1
             val names = listOf("baixa", "média", "alta")
             if (lv < 0) return "A sensibilidade está " + names[wp.getInt("wake_sens", 1)] + ". Para mudar, fale: sensibilidade alta, média ou baixa."
             wp.edit().putInt("wake_sens", lv).apply()
             WakeService.reload()
             return "Sensibilidade " + names[lv] + "."
         }       
      val helpWords = listOf(
             "ajuda", "me ajuda", "comandos", "o que você sabe fazer",
             "o que voce sabe fazer", "o que você faz", "o que voce faz"
         )
         if (low in helpWords) {
             return listOf(
                 "Eu sei fazer:",
                 "• Conversar: escreva ou diga qualquer coisa.",
                 "• Lembretes: me lembra daqui a 10 minutos de beber água.",
                 "• Alarme e timer: alarme às 7 e meia / timer de 10 minutos.",
                 "• Abrir apps: abre a calculadora.",
                 "• Música: toca [nome] / toca aleatório / pausa / próxima.",
                 "• Listas: faz uma lista de compras para um churrasco.",
                 "• Fotos: olha essa foto / lê o texto dessa foto.",
                 "• Caderno: aprende que [algo] / o que você sabe sobre [algo].",
                 "• Notificações: lê as notificações / para de ler.",
                 "• Bom dia: bom dia automático às 7:30.",
                 "• Efeitos: teleporta / lança um raio para cima.",
                 "• Palavra de ativação: liga a palavra de ativação."
             ).joinToString("\n")
         }       
      val kb = Notes.handle(act, q, low)
         if (kb != null) return kb       
      val openStarts = listOf("abre ", "abrir ", "abra ", "inicia ", "iniciar ")       
      val clk = ClockCmd.handle(act, low)
         if (clk != null) return clk
         val opened = openStarts.firstOrNull { low.startsWith(it) }
         if (opened != null) return Apps.open(act, low.removePrefix(opened))      
      val beamWords = listOf(
             "raio", "dispara um raio", "atira um raio", "solta um raio", "manda um raio", "aponta"
         )
          if (beamWords.any { low.startsWith(it) } || (low.contains("raio") && listOf("lan", "dispar", "atir", "solt", "mand", "dá ", "da ", "apont").any { low.contains(it) })) {
             act.startService(
                 Intent(act, OverlayService::class.java).setAction("BEAM").putExtra("where", low)
             )
             return "Pow!"
         }      
      val photoWords = listOf(
             "olha essa foto", "olha a foto", "olha esta foto", "olha essa imagem",
             "tira uma foto", "tirar uma foto", "lê essa foto", "le essa foto",
             "lê o texto da foto", "lê o texto dessa foto", "le o texto dessa foto",
             "analisa a foto", "analisa essa foto"
         )
         if (act is ChatActivity && photoWords.any { low.startsWith(it) }) {
             act.pickPhoto()
             return "Escolha a foto, ou tire uma agora."
         }
         if (rem != null) return rem
         val gm = GoodMorning.handle(act, low)
         if (gm != null) return gm
         if (!low.contains("notifica")) return null
         val prefs = act.getSharedPreferences("capri", Context.MODE_PRIVATE)
         val off = listOf(
             "para ", "pare ", "parar ", "desliga", "desativa", "chega de",
             "não leia", "nao leia", "silencia"
         )
         if (off.any { low.startsWith(it) }) {
             prefs.edit().putBoolean("notif_read", false).apply()
             return "Pronto, parei de ler as notificações."
         }
         val on = listOf("lê ", "le ", "ler ", "leia ", "liga", "ativa", "começa a ler", "comece a ler")
         if (on.any { low.startsWith(it) }) {
             prefs.edit().putBoolean("notif_read", true).apply()
             if (!listenerOn(act)) {
                 try {
                     act.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                 } catch (e: Exception) {
                 }
                 return "Ative a Capri em Acesso às notificações e peça de novo."
             }
             return "Certo, vou ler as notificações que chegarem."
         }
         return null
     }
 }

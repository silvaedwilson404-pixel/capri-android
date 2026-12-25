 package com.capri.app

 import android.content.Context
 import android.content.Intent
 import android.os.PowerManager
 import android.provider.Settings
 import java.io.File
 import java.text.Normalizer

 object Cmds {
     private fun listenerOn(ctx: Context): Boolean {
         val s = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners")
             ?: return false
         return s.contains(ctx.packageName)
     }

     private fun screenOn(ctx: Context): Boolean {
         return try {
             (ctx.getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive
         } catch (e: Exception) {
             true
         }
     }

     fun handle(ctx: Context, q: String): String? {
         val low = q.lowercase().trim().trimEnd('.', '!', '?')
         val nl = Normalizer.normalize(low, Normalizer.Form.NFD)
             .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
         val sp = ctx.getSharedPreferences("capri", Context.MODE_PRIVATE)

         if (low.contains("o que você ouviu") || low.contains("o que voce ouviu")) {
             val f = File(ctx.filesDir, "heard.txt")
             return if (f.exists()) "Ouvi por último:\n" + f.readText().takeLast(600) else "Ainda não ouvi nada."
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
                 "• Listas: faz uma lista de compras / salva essa lista como compras.",
                 "• Fotos: olha essa foto / lê o texto dessa foto.",
                 "• Caderno: aprende que [algo] / o que você sabe sobre [algo].",
                 "• Notificações: lê as notificações / para de ler.",
                 "• Bom dia: bom dia automático às 7:30.",
                 "• Escuta: escuta das 8 às 23 / sensibilidade alta, média ou baixa.",
                 "• Efeitos: teleporta / lança um raio para cima.",
                 "• Palavra de ativação: liga a palavra de ativação."
             ).joinToString("\n")
         }

         val backWords = listOf(
             "volta a ouvir", "pode ouvir", "volta a escutar",
             "tira o silêncio", "tira o silencio", "sai do silêncio", "sai do silencio"
         )
         if (backWords.any { low.contains(it) }) {
             if (!sp.getBoolean("wake_on", false)) return "A palavra de ativação está desligada."
             ctx.startService(Intent(ctx, WakeService::class.java).setAction("UNMUTE"))
             return "Voltei a ouvir."
         }
         val quietStarts = listOf(
             "silêncio", "silencio", "fica quieta", "fica em silêncio", "fica em silencio",
             "modo silêncio", "modo silencio", "silenciar", "silencia "
         )
         if (quietStarts.any { low.startsWith(it) } && !low.contains("notifica")) {
             if (!sp.getBoolean("wake_on", false)) return "A palavra de ativação está desligada."
             var min = 30
             if (low.contains("meia hora")) {
                 min = 30
             } else if (low.contains("uma hora")) {
                 min = 60
             } else {
                 val mm = Regex("(\\d+)\\s*(minutos?|min|horas?|h)\\b").find(low)
                 if (mm != null) {
                     val n = mm.groupValues[1].toIntOrNull() ?: 30
                     min = if (mm.groupValues[2].startsWith("h")) n * 60 else n
                 }
             }
             min = Math.max(1, Math.min(min, 720))
             ctx.startService(
                 Intent(ctx, WakeService::class.java).setAction("MUTE").putExtra("min", min)
             )
             return "Silenciada por " + min + " minutos. Para voltar, fale: volta a ouvir."
         }

         val winSet = Regex(
             "^(?:escuta|escutar|ouve|ouvir|horario de escuta|horario da escuta)\\s+(?:so\\s+)?(?:das?|de)\\s+(\\d{1,2})\\s*(?:h|horas?)?\\s+(?:as|ate as|ate|a)\\s+(\\d{1,2})"
         ).find(nl)
         if (winSet != null) {
             val a = winSet.groupValues[1].toInt()
             var b = winSet.groupValues[2].toInt()
             if (b == 24) b = 0
             if (a > 23 || b > 23) return "Use horas de 0 a 23. Por exemplo: escuta das 8 às 23."
             if (a == b) return "Os dois horários são iguais. Para escutar o dia todo, fale: escuta o dia todo."
             sp.edit().putBoolean("win_on", true).putInt("win_from", a).putInt("win_to", b).apply()
             WakeService.windowCheck()
             return "Combinado. Só escuto das " + a + "h às " + b + "h. Fora disso o microfone fica desligado."
         }
         val allDay = (nl.startsWith("escuta") || nl.startsWith("escutar") || nl.startsWith("ouve") || nl.startsWith("ouvir")) &&
             (nl.contains("dia todo") || nl.contains("dia inteiro") || nl.contains("24 horas"))
         if (allDay || nl.startsWith("desliga o horario") || nl.startsWith("tira o horario")) {
             sp.edit().putBoolean("win_on", false).apply()
             WakeService.windowCheck()
             return "Certo, escuto o dia todo."
         }
         if (nl == "horario de escuta" || nl == "qual o horario de escuta") {
             return if (sp.getBoolean("win_on", false)) {
                 "Escuto das " + sp.getInt("win_from", 8) + "h às " + sp.getInt("win_to", 23) + "h."
             } else {
                 "Escuto o dia todo."
             }
         }
         if (nl.startsWith("sensibilidade")) {
             val lv = if (nl.contains("alta")) 2 else if (nl.contains("media")) 1 else if (nl.contains("baixa")) 0 else -1
             val lvNames = listOf("baixa", "média", "alta")
             if (lv < 0) {
                 return "A sensibilidade está " + lvNames[sp.getInt("wake_sens", 1)] +
                     ". Para mudar, fale: sensibilidade alta, média ou baixa."
             }
             sp.edit().putInt("wake_sens", lv).apply()
             WakeService.reload()
             return "Sensibilidade " + lvNames[lv] + "."
         }

         val kb = Notes.handle(ctx, q, low)
         if (kb != null) return kb
         val ls = Lists.handle(ctx, low)
         if (ls != null) return ls
         val rem = Reminders.handle(ctx, low)
         if (rem != null) return rem
         val gm = GoodMorning.handle(ctx, low)
         if (gm != null) return gm

         if (low.startsWith("teleporta") || low.startsWith("teleporte") ||
             low.startsWith("some daí") || low.startsWith("some dai")
         ) {
             if (!Speaker.capriOn(ctx)) return "A Capri flutuante está desligada."
             ctx.startService(Intent(ctx, OverlayService::class.java).setAction("TELEPORT"))
             return "Zzzt!"
         }
         val beamVerbs = listOf("lan", "dispar", "atir", "solt", "mand", "apont")
         if (low.startsWith("raio") || low.startsWith("aponta") ||
             (low.contains("raio") && beamVerbs.any { low.startsWith(it) })
         ) {
             if (!Speaker.capriOn(ctx)) return "A Capri flutuante está desligada."
             ctx.startService(
                 Intent(ctx, OverlayService::class.java).setAction("BEAM").putExtra("where", low)
             )
             return "Pow!"
         }

         val clk = ClockCmd.handle(ctx, low)
         if (clk != null) return clk

         val openStarts = listOf("abre ", "abrir ", "abra ", "inicia ", "iniciar ")
         val opened = openStarts.firstOrNull { low.startsWith(it) }
         if (opened != null) {
             if (!screenOn(ctx)) return "A tela está desligada. Ligue a tela e peça de novo."
             return Apps.open(ctx, low.removePrefix(opened))
         }

         if (low.contains("notifica")) {
             val off = listOf(
                 "para ", "pare ", "parar ", "desliga", "desativa", "chega de",
                 "não leia", "nao leia", "silencia"
             )
             if (off.any { low.startsWith(it) }) {
                 sp.edit().putBoolean("notif_read", false).apply()
                 return "Pronto, parei de ler as notificações."
             }
             val on = listOf("lê ", "le ", "ler ", "leia ", "liga", "ativa", "começa a ler", "comece a ler")
             if (on.any { low.startsWith(it) }) {
                 sp.edit().putBoolean("notif_read", true).apply()
                 if (!listenerOn(ctx)) {
                     try {
                         ctx.startActivity(
                             Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                 .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                         )
                     } catch (e: Exception) {
                     }
                     return "Ative a Capri em Acesso às notificações e peça de novo."
                 }
                 return "Certo, vou ler as notificações que chegarem."
             }
         }
         return null
     }
 }

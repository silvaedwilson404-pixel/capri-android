 package com.capri.app

 import android.content.Context
 import org.json.JSONArray
 import org.json.JSONObject
 import java.text.Normalizer

 object Lists {
     private const val FILE = "capri_lists"
     private val skip = setOf(
         "de", "da", "do", "das", "dos", "a", "o", "as", "os", "lista", "listas", "minha", "meu"
     )
     private val reAll = Regex(
         "^(?:minhas listas|quais listas|quais sao minhas listas|mostra minhas listas|" +
             "mostra as listas|ver minhas listas|ver as listas|listas salvas)$"
     )
     private val reSave = Regex(
         "^(?:salva|salvar|guarda|guardar|grava|gravar)\\s+(?:essa\\s+|esta\\s+|a\\s+|aquela\\s+)?" +
             "lista\\s+(?:como\\s+|com o nome\\s+|com nome\\s+)(.+)$"
     )
     private val reShow = Regex(
         "^(?:mostra|mostrar|me mostra|me mostre|ver|exibe|exibir)\\s+(?:a\\s+|minha\\s+)?" +
             "lista\\s+(?:de\\s+|do\\s+|da\\s+)?(.+)$"
     )
     private val reDel = Regex(
         "^(?:apaga|apagar|deleta|deletar|exclui|excluir|remove|remover)\\s+(?:a\\s+|minha\\s+)?" +
             "lista\\s+(?:de\\s+|do\\s+|da\\s+)?(.+)$"
     )
     private val reAdd = Regex(
         "^(?:adiciona|adicionar|acrescenta|acrescentar|inclui|incluir)\\s+(.+?)\\s+" +
             "(?:na|a|em|para a|pra|para)\\s+(?:minha\\s+)?lista\\s+(?:de\\s+|do\\s+|da\\s+)?(.+)$"
     )
     private val reTake = Regex(
         "^(?:tira|tirar|retira|retirar|risca|riscar|remove|remover)\\s+(.+?)\\s+" +
             "(?:da|de|na)\\s+(?:minha\\s+)?lista\\s+(?:de\\s+|do\\s+|da\\s+)?(.+)$"
     )

     private fun strip(s: String): String {
         return Normalizer.normalize(s, Normalizer.Form.NFD)
             .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
     }

     private fun key(name: String): String {
         return strip(name.lowercase()).replace(Regex("[^a-z0-9 ]"), " ")
             .split(" ").filter { it.isNotEmpty() && it !in skip }.joinToString(" ")
     }

     private fun prefs(ctx: Context) = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

     private fun load(ctx: Context): JSONArray {
         return try {
             JSONArray(prefs(ctx).getString("data", "[]"))
         } catch (e: Exception) {
             JSONArray()
         }
     }

     private fun save(ctx: Context, arr: JSONArray) {
         prefs(ctx).edit().putString("data", arr.toString()).apply()
     }

     fun setLast(ctx: Context, text: String) {
         prefs(ctx).edit().putString("last", text).apply()
     }

     private fun find(arr: JSONArray, name: String, exact: Boolean): Int {
         val k = key(name)
         if (k.isEmpty()) return -1
         for (i in 0 until arr.length()) {
             if (key(arr.getJSONObject(i).getString("n")) == k) return i
         }
         if (exact) return -1
         for (i in 0 until arr.length()) {
             val o = key(arr.getJSONObject(i).getString("n"))
             if (o.isNotEmpty() && (o.contains(k) || k.contains(o))) return i
         }
         return -1
     }

     private fun put(arr: JSONArray, name: String, text: String): JSONArray {
         val i = find(arr, name, true)
         val out = JSONArray()
         var done = false
         for (j in 0 until arr.length()) {
             if (j == i) {
                 val old = arr.getJSONObject(j).getString("n")
                 out.put(JSONObject().put("n", old).put("t", text))
                 done = true
             } else {
                 out.put(arr.get(j))
             }
         }
         if (!done) out.put(JSONObject().put("n", name).put("t", text))
         return out
     }

     private fun names(arr: JSONArray): String {
         if (arr.length() == 0) return "Você ainda não salvou nenhuma lista."
         val list = ArrayList<String>()
         for (i in 0 until arr.length()) list.add(arr.getJSONObject(i).getString("n"))
         return "Suas listas: " + list.joinToString(", ") + "."
     }

     fun handle(ctx: Context, low: String): String? {
         val s = strip(low).trim()
         val keep = low.length == s.length
         fun pick(m: MatchResult, i: Int): String {
             val g = m.groups[i] ?: return ""
             val raw = if (keep) low.substring(g.range.first, g.range.last + 1) else g.value
             return raw.trim().trimEnd('.', '!', ',')
         }

         if (reAll.matches(s)) return names(load(ctx))

         val sv = reSave.find(s)
         if (sv != null) {
             val name = pick(sv, 1)
             val last = prefs(ctx).getString("last", "") ?: ""
             if (name.isEmpty()) return "Com que nome? Fale: salva essa lista como compras."
             if (last.isEmpty()) {
                 return "Ainda não fiz nenhuma lista para salvar. Peça: faz uma lista de compras para um churrasco."
             }
             save(ctx, put(load(ctx), name, last))
             return "Lista salva como \"" + name + "\". Para ver: mostra a lista " + name + "."
         }

         val tk = reTake.find(s)
         if (tk != null) {
             val item = tk.groupValues[1].trim().lowercase()
             val name = pick(tk, 2)
             val arr = load(ctx)
             val i = find(arr, name, true)
             if (i < 0) return "Não achei a lista " + name + ". " + names(arr)
             val old = arr.getJSONObject(i).getString("t").split("\n")
             val keepLines = old.filter { !strip(it.lowercase()).contains(item) }
             if (keepLines.size == old.size) return "Não achei \"" + item + "\" na lista " + name + "."
             save(ctx, put(arr, name, keepLines.joinToString("\n")))
             return "Tirei \"" + item + "\" da lista " + name + "."
         }

         val dl = reDel.find(s)
         if (dl != null) {
             val name = pick(dl, 1)
             val arr = load(ctx)
             val i = find(arr, name, true)
             if (i < 0) return "Não achei a lista " + name + ". " + names(arr)
             val out = JSONArray()
             for (j in 0 until arr.length()) if (j != i) out.put(arr.get(j))
             save(ctx, out)
             return "Apaguei a lista " + name + "."
         }

         val ad = reAdd.find(s)
         if (ad != null) {
             val item = pick(ad, 1)
             val name = pick(ad, 2)
             if (item.isEmpty() || name.isEmpty()) return null
             val arr = load(ctx)
             val i = find(arr, name, true)
             val text = if (i < 0) {
                 "• " + item
             } else {
                 arr.getJSONObject(i).getString("t") + "\n• " + item
             }
             save(ctx, put(arr, name, text))
             return if (i < 0) {
                 "Criei a lista \"" + name + "\" com: " + item + "."
             } else {
                 "Adicionei \"" + item + "\" na lista " + name + "."
             }
         }

         val sh = reShow.find(s)
         if (sh != null) {
             val name = pick(sh, 1)
             val arr = load(ctx)
             val i = find(arr, name, false)
             if (i < 0) return "Não achei a lista " + name + ". " + names(arr)
             val o = arr.getJSONObject(i)
             return "Lista " + o.getString("n") + ":\n" + o.getString("t")
         }
         return null
     }
 }

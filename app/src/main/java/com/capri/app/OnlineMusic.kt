 package com.capri.app

 import android.app.SearchManager
 import android.content.Context
 import android.content.Intent
 import android.media.AudioManager
 import android.net.ConnectivityManager
 import android.net.NetworkCapabilities
 import android.net.Uri
 import android.provider.MediaStore
 import android.view.KeyEvent

 object OnlineMusic {
     var app: Context? = null

     private const val SPOTIFY = "com.spotify.music"
     private const val YTMUSIC = "com.google.android.apps.youtube.music"
     private const val YOUTUBE = "com.google.android.youtube"

     private val suffixes = listOf(
         " no spotify" to SPOTIFY,
         " no youtube music" to YTMUSIC,
         " no you tube music" to YTMUSIC,
         " no youtube" to YOUTUBE,
         " no you tube" to YOUTUBE
     )

     private fun label(pkg: String): String {
         return when (pkg) {
             SPOTIFY -> "Spotify"
             YTMUSIC -> "YouTube Music"
             else -> "YouTube"
         }
     }

     private fun online(ctx: Context): Boolean {
         return try {
             val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
             val net = cm.activeNetwork ?: return false
             val caps = cm.getNetworkCapabilities(net) ?: return false
             caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                 caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
         } catch (e: Exception) {
             true
         }
     }

     private fun searchIntent(pkg: String, q: String): Intent {
         val enc = Uri.encode(q)
         val uri = when (pkg) {
             SPOTIFY -> "spotify:search:" + enc
             YTMUSIC -> "https://music.youtube.com/search?q=" + enc
             else -> "https://www.youtube.com/results?search_query=" + enc
         }
         val i = Intent(Intent.ACTION_VIEW, Uri.parse(uri))
         i.setPackage(pkg)
         i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
         return i
     }

     fun play(ctx: Context, wanted: String): String {
         var q = wanted.trim()
         var forced: String? = null
         val low = q.lowercase()
         for (s in suffixes) {
             if (low.endsWith(s.first)) {
                 forced = s.second
                 q = q.dropLast(s.first.length).trim()
                 break
             }
         }
         if (q.isEmpty()) return "Qual música você quer?"
         if (!online(ctx)) {
             return "Não achei \"" + q + "\" nos seus áudios, e estou sem internet."
         }
         val pm = ctx.packageManager
         val order = if (forced != null) listOf(forced) else listOf(SPOTIFY, YTMUSIC, YOUTUBE)
         val pkg = order.firstOrNull { pm.getLaunchIntentForPackage(it) != null }
             ?: return "Não achei \"" + q + "\" nos seus áudios e não encontrei Spotify nem YouTube instalados."

         try {
             val i = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
             i.setPackage(pkg)
             i.putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
             i.putExtra(SearchManager.QUERY, q)
             i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
             ctx.startActivity(i)
             return "Pedi \"" + q + "\" ao " + label(pkg) + "."
         } catch (e: Exception) {
         }
         try {
             ctx.startActivity(searchIntent(pkg, q))
             return "Abri a busca de \"" + q + "\" no " + label(pkg) + ". Toque na música para tocar."
         } catch (e: Exception) {
         }
         return "Não consegui abrir o " + label(pkg) + "."
     }

     fun key(code: Int) {
         val c = app ?: return
         try {
             val am = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager
             am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
             am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
         } catch (e: Exception) {
         }
     }
 }

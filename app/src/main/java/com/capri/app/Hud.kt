 package com.capri.app

 import android.app.Notification
 import android.app.NotificationChannel
 import android.app.NotificationManager
 import android.app.PendingIntent
 import android.content.Context
 import android.content.Intent

 fun ConvService.status(text: String, color: String, notif: Boolean = true) {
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
             val info = if (text.isEmpty()) "Fale normalmente. Diga tchau para encerrar." else text
             val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
             nm.createNotificationChannel(
                 NotificationChannel("capri_conv", "Capri conversando", NotificationManager.IMPORTANCE_LOW)
             )
             val stop = PendingIntent.getService(
                 this, 5,
                 Intent(this, ConvService::class.java).setAction("STOP_CONV"),
                 PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
             )
             val n = Notification.Builder(this, "capri_conv")
                 .setContentTitle("Capri conversando")
                 .setContentText(info)
                 .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                 .addAction(Notification.Action.Builder(0, "Encerrar", stop).build())
                 .build()
             nm.notify(3, n)
         } catch (e: Exception) {
         }
     }
 }

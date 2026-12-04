package com.frezzamusic.app.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.frezzamusic.app.MainActivity
import com.frezzamusic.app.links.SharedContent
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

internal object FrezzaNotifications {
    const val CHANNEL = "frezzamusic_news"
    private const val TOPIC = "frezzamusic"
    const val CONTENT_URL = "content_url"

    fun register(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL, "Novidades do FREZZAMUSIC", NotificationManager.IMPORTANCE_DEFAULT)
        )
        if (FirebaseApp.getApps(context).any { it.name == FirebaseApp.DEFAULT_APP_NAME }) {
            FirebaseMessaging.getInstance().subscribeToTopic(TOPIC)
        }
    }

    fun contentUri(intent: Intent?): Uri? {
        val url = intent?.getStringExtra(CONTENT_URL) ?: return null
        return if (SharedContent.parseUrl(url) == null) null else Uri.parse(url)
    }
}

class FrezzaNotificationService : FirebaseMessagingService() {
    override fun onMessageReceived(message: RemoteMessage) {
        val title = message.notification?.title ?: return
        val body = message.notification?.body.orEmpty()
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val id = message.messageId?.hashCode() ?: System.nanoTime().toInt()
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(FrezzaNotifications.CONTENT_URL, message.data[FrezzaNotifications.CONTENT_URL])
        val launch = PendingIntent.getActivity(this, id, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(this, FrezzaNotifications.CHANNEL)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title).setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(launch).setAutoCancel(true).build()
        getSystemService(NotificationManager::class.java)?.notify(id, notification)
    }
}

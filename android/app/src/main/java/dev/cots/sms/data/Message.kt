package dev.cots.sms.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "messages",
    indices = [
        Index(value = ["hash"], unique = true),
        Index("ts"),
        Index("pkg"),
        Index("groupKey")
    ]
)
data class Message(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val source: String,
    val pkg: String,
    val sender: String,
    val body: String,
    val ts: Long,
    val groupKey: String,
    val hash: String,
    val isRead: Boolean = false,
    val pinned: Boolean = false
)

object Labels {
    fun of(pkg: String): String = when (pkg) {
        "sms" -> "SMS"
        "com.whatsapp" -> "WhatsApp"
        "com.whatsapp.w4b" -> "WhatsApp Biz"
        "org.telegram.messenger" -> "Telegram"
        "org.telegram.plus" -> "Telegram+"
        "com.facebook.orca" -> "Messenger"
        "com.instagram.android" -> "Instagram"
        "com.google.android.apps.messaging" -> "Messages"
        "com.viber.voip" -> "Viber"
        "com.discord" -> "Discord"
        "com.snapchat.android" -> "Snapchat"
        "com.twitter.android" -> "X"
        "com.linkedin.android" -> "LinkedIn"
        else -> pkg.substringAfterLast('.')
    }
}

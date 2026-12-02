package dev.cots.sms.data

object Labels {
    fun of(pkg: String): String = when (pkg) {
        "sms" -> "SMS"
        "com.whatsapp" -> "WhatsApp"
        "com.whatsapp.w4b" -> "WhatsApp Biz"
        "org.telegram.messenger" -> "Telegram"
        "com.facebook.orca" -> "Messenger"
        "com.instagram.android" -> "Instagram"
        "com.google.android.apps.messaging" -> "Messages"
        "com.discord" -> "Discord"
        "com.viber.voip" -> "Viber"
        "com.snapchat.android" -> "Snapchat"
        else -> pkg.substringAfterLast('.')
    }
}

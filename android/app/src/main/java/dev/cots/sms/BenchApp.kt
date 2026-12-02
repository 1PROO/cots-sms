package dev.cots.sms

import android.app.Application
import dev.cots.sms.net.Remote

class BenchApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Remote.init(this)
    }
}

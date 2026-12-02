package dev.cots.sms

import android.app.Application
import dev.cots.sms.data.BenchDb
import dev.cots.sms.data.Settings

class BenchApp : Application() {
    val db: BenchDb by lazy { BenchDb.get(this) }
    val settings: Settings by lazy { Settings(this) }
}

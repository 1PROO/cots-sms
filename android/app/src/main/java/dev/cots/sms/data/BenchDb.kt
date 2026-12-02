package dev.cots.sms.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [Message::class], version = 1, exportSchema = false)
abstract class BenchDb : RoomDatabase() {

    abstract fun messages(): MessageDao

    companion object {
        @Volatile
        private var inst: BenchDb? = null

        fun get(ctx: Context): BenchDb = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(
                ctx.applicationContext,
                BenchDb::class.java,
                "bench.db"
            ).fallbackToDestructiveMigration().build().also { inst = it }
        }
    }
}

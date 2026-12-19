package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [TaskEntity::class],
    version = 1,
    exportSchema = false
)
abstract class KaryaDatabase : RoomDatabase() {
    abstract fun taskDao(): TaskDao

    companion object {
        private const val DATABASE_NAME = "karya_local_tasks.db"

        @Volatile
        private var instance: KaryaDatabase? = null

        fun getInstance(context: Context): KaryaDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    KaryaDatabase::class.java,
                    DATABASE_NAME
                ).build().also { instance = it }
            }
    }
}

package com.vibecodear.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import javax.inject.Singleton

/**
 * Single local database for all modules, so later phases (requirements, tasks, audit…)
 * can reference projects with real foreign keys. Schemas are exported to /schemas;
 * every version bump needs an explicit Migration — destructive fallback is never enabled.
 */
@Database(entities = [ProjectEntity::class], version = 1, exportSchema = true)
@TypeConverters(Converters::class)
abstract class VibecodearDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao

    companion object {
        const val NAME = "vibecodear.db"

        fun build(context: Context, name: String = NAME): VibecodearDatabase =
            Room.databaseBuilder(context, VibecodearDatabase::class.java, name).build()
    }
}

internal class Converters {
    @TypeConverter
    fun fromList(value: List<String>): String = Json.encodeToString(value)

    @TypeConverter
    fun toList(value: String): List<String> = Json.decodeFromString(value)
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): VibecodearDatabase = VibecodearDatabase.build(context)

    @Provides
    fun projectDao(db: VibecodearDatabase): ProjectDao = db.projectDao()
}

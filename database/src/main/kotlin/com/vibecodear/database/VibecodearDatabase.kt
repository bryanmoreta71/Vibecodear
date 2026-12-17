package com.vibecodear.database

import android.content.Context
import androidx.room.AutoMigration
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
 * Single local database for all modules, so every table references projects with real foreign keys
 * (deleting a project cascades to its blueprint, history, reports and credentials). Schemas are exported to /schemas;
 * every version bump needs an explicit Migration — destructive fallback is never enabled.
 */
@Database(
    entities = [
        ProjectEntity::class, BlueprintEntity::class, BlueprintVersionEntity::class,
        AuditEventEntity::class, AgentReportEntity::class, CredentialEntity::class,
    ],
    version = 2,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2)], // v2 only adds tables
)
@TypeConverters(Converters::class)
abstract class VibecodearDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao
    abstract fun blueprintDao(): BlueprintDao
    abstract fun auditDao(): AuditDao
    abstract fun agentReportDao(): AgentReportDao
    abstract fun credentialDao(): CredentialDao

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

    @Provides
    fun blueprintDao(db: VibecodearDatabase): BlueprintDao = db.blueprintDao()

    @Provides
    fun auditDao(db: VibecodearDatabase): AuditDao = db.auditDao()

    @Provides
    fun agentReportDao(db: VibecodearDatabase): AgentReportDao = db.agentReportDao()

    @Provides
    fun credentialDao(db: VibecodearDatabase): CredentialDao = db.credentialDao()
}

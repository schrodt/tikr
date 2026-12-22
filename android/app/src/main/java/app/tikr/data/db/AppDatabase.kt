package app.tikr.data.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        ClientEntity::class,
        DayOffEntity::class,
        ProjectEntity::class,
        TagEntity::class,
        TimeEntryEntity::class,
        EntryTagCrossRef::class,
        ConnectorEntity::class,
        OutboxEventEntity::class,
        DeliveryEntity::class,
        TombstoneEntity::class,
        RemoteLinkEntity::class,
        CalendarSuggestionEntity::class,
        AssignmentRuleEntity::class,
    ],
    version = 10,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5), AutoMigration(from = 5, to = 6), AutoMigration(from = 6, to = 7), AutoMigration(from = 7, to = 8), AutoMigration(from = 8, to = 9), AutoMigration(from = 9, to = 10)],
)
@TypeConverters(BreakConverters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun catalogDao(): CatalogDao
    abstract fun entryDao(): EntryDao
    abstract fun integrationDao(): IntegrationDao
    abstract fun syncDao(): SyncDao
    abstract fun importDao(): ImportDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "tikr.db").build()
    }
}

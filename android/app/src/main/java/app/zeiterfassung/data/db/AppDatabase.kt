package app.zeiterfassung.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ClientEntity::class,
        ProjectEntity::class,
        TagEntity::class,
        TimeEntryEntity::class,
        EntryTagCrossRef::class,
        ConnectorEntity::class,
        OutboxEventEntity::class,
        DeliveryEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun catalogDao(): CatalogDao
    abstract fun entryDao(): EntryDao
    abstract fun integrationDao(): IntegrationDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "zeiterfassung.db").build()
    }
}

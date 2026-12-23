// core-storage/src/main/kotlin/com/vaultboard/corestorage/SecureDatabase.kt

package com.vaultboard.corestorage

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.vaultboard.corestorage.dao.AppSettingsDao
import com.vaultboard.corestorage.dao.ContactDao
import com.vaultboard.corestorage.dao.IdentityDao
import com.vaultboard.corestorage.dao.RatchetStateDao
import com.vaultboard.corestorage.dao.VaultItemDao
import com.vaultboard.corestorage.entities.AppSettingsEntity
import com.vaultboard.corestorage.entities.ContactEntity
import com.vaultboard.corestorage.entities.IdentityEntity
import com.vaultboard.corestorage.entities.RatchetStateEntity
import com.vaultboard.corestorage.entities.SkippedKeyEntity
import com.vaultboard.corestorage.entities.VaultItemEntity
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
        entities =
                [
                        ContactEntity::class,
                        RatchetStateEntity::class,
                        SkippedKeyEntity::class,
                        IdentityEntity::class,
                        AppSettingsEntity::class,
                        VaultItemEntity::class],
        version = SecureDatabase.VERSION,
        exportSchema = true
)
internal abstract class SecureDatabase : RoomDatabase() {

    abstract fun contactDao(): ContactDao
    abstract fun ratchetStateDao(): RatchetStateDao
    abstract fun identityDao(): IdentityDao
    abstract fun appSettingsDao(): AppSettingsDao
    abstract fun vaultItemDao(): VaultItemDao

    companion object {
        const val VERSION = 6
        const val DB_NAME = "vaultboard.db"

        /** [rawKey] viene de [SqlCipherRawKey]; debe seguir intacta hasta cerrar la DB. */
        fun open(context: Context, rawKey: ByteArray): SecureDatabase {
            System.loadLibrary("sqlcipher")
            val factory = SupportOpenHelperFactory(rawKey)

            return Room.databaseBuilder(context, SecureDatabase::class.java, DB_NAME)
                    .openHelperFactory(factory)
                    .addMigrations(*ALL_MIGRATIONS)
                    .build()
        }
    }
}

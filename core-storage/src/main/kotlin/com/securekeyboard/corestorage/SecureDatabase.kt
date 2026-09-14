// core-storage/src/main/kotlin/com/securekeyboard/corestorage/SecureDatabase.kt

package com.securekeyboard.corestorage

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.securekeyboard.corestorage.dao.AppSettingsDao
import com.securekeyboard.corestorage.dao.ContactDao
import com.securekeyboard.corestorage.dao.IdentityDao
import com.securekeyboard.corestorage.dao.PendingHandshakeDao
import com.securekeyboard.corestorage.dao.RatchetStateDao
import com.securekeyboard.corestorage.entities.AppSettingsEntity
import com.securekeyboard.corestorage.entities.ContactEntity
import com.securekeyboard.corestorage.entities.IdentityEntity
import com.securekeyboard.corestorage.entities.PendingHandshakeEntity
import com.securekeyboard.corestorage.entities.RatchetStateEntity
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
        entities = [ContactEntity::class, RatchetStateEntity::class, IdentityEntity::class, AppSettingsEntity::class, PendingHandshakeEntity::class],
        version = 1,
        exportSchema = false
)
abstract class SecureDatabase : RoomDatabase() {

    abstract fun contactDao(): ContactDao
    abstract fun ratchetStateDao(): RatchetStateDao
    abstract fun identityDao(): IdentityDao
    abstract fun appSettingsDao(): AppSettingsDao
    abstract fun pendingHandshakeDao(): PendingHandshakeDao

    companion object {
        private const val DB_NAME = "secure_keyboard.db"

        fun open(context: Context, dbKey: ByteArray): SecureDatabase {
            System.loadLibrary("sqlcipher")
            val factory = SupportOpenHelperFactory(dbKey)

            return Room.databaseBuilder(context, SecureDatabase::class.java, DB_NAME)
                    .openHelperFactory(factory)
                    .build()
        }
    }
}

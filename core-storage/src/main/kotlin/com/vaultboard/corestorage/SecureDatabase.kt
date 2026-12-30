// core-storage/src/main/kotlin/com/vaultboard/corestorage/SecureDatabase.kt

package com.vaultboard.corestorage

import android.content.Context
import android.database.SQLException
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.vaultboard.corestorage.dao.AppSettingsDao
import com.vaultboard.corestorage.dao.ContactDao
import com.vaultboard.corestorage.dao.IdentityDao
import com.vaultboard.corestorage.dao.InvitationDao
import com.vaultboard.corestorage.dao.RatchetStateDao
import com.vaultboard.corestorage.dao.VaultItemDao
import com.vaultboard.corestorage.entities.AppSettingsEntity
import com.vaultboard.corestorage.entities.ContactEntity
import com.vaultboard.corestorage.entities.IdentityEntity
import com.vaultboard.corestorage.entities.InvitationEntity
import com.vaultboard.corestorage.entities.RatchetStateEntity
import com.vaultboard.corestorage.entities.SkippedKeyEntity
import com.vaultboard.corestorage.entities.VaultItemEntity
import net.zetetic.database.sqlcipher.SQLiteConnection
import net.zetetic.database.sqlcipher.SQLiteDatabaseHook
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
        entities =
                [
                        ContactEntity::class,
                        RatchetStateEntity::class,
                        SkippedKeyEntity::class,
                        IdentityEntity::class,
                        InvitationEntity::class,
                        AppSettingsEntity::class,
                        VaultItemEntity::class],
        version = SecureDatabase.VERSION,
        exportSchema = true
)
internal abstract class SecureDatabase : RoomDatabase() {

    abstract fun contactDao(): ContactDao
    abstract fun ratchetStateDao(): RatchetStateDao
    abstract fun identityDao(): IdentityDao
    abstract fun invitationDao(): InvitationDao
    abstract fun appSettingsDao(): AppSettingsDao
    abstract fun vaultItemDao(): VaultItemDao

    companion object {
        const val VERSION = 10
        const val DB_NAME = "vaultboard.db"

        /** [rawKey] viene de [SqlCipherRawKey]; debe seguir intacta hasta cerrar la DB. */
        fun open(context: Context, rawKey: ByteArray): SecureDatabase {
            System.loadLibrary("sqlcipher")
            val factory = SupportOpenHelperFactory(rawKey, OverwriteOnDelete, false)

            return Room.databaseBuilder(context, SecureDatabase::class.java, DB_NAME)
                    .openHelperFactory(factory)
                    .addMigrations(*ALL_MIGRATIONS)
                    .addCallback(CleanFreeSpaceOnce)
                    .build()
        }
    }
}

/** Al borrar, SQLite sobrescribe los datos en vez de dejarlos en el espacio libre. Es de cada conexión. */
private object OverwriteOnDelete : SQLiteDatabaseHook {
    override fun preKey(connection: SQLiteConnection) = Unit
    override fun postKey(connection: SQLiteConnection) {
        connection.executeForLong("PRAGMA secure_delete = ON", null, null)
    }
}

/** application_id de una DB cuyo espacio libre ya se limpió. */
internal const val CLEANED_ID = 0x5642_0001

/**
 * Elimina, una sola vez, lo que dejaron los borrados anteriores a [OverwriteOnDelete]. Si falla (p. ej.
 * sin espacio), la DB queda igual y se reintenta al volver a abrirla.
 */
private object CleanFreeSpaceOnce : RoomDatabase.Callback() {
    override fun onOpen(db: SupportSQLiteDatabase) {
        try {
            val id = db.query("PRAGMA application_id").use { it.moveToFirst(); it.getInt(0) }
            if (id == CLEANED_ID) return
            db.execSQL("VACUUM")
            db.execSQL("PRAGMA application_id = $CLEANED_ID")
        } catch (e: SQLException) {
            // Se reintenta en la próxima apertura.
        }
    }
}

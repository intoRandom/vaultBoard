// core-storage/src/main/kotlin/com/vaultboard/corestorage/Migrations.kt

package com.vaultboard.corestorage

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Sesiones con tagKey y claves saltadas (definitions.md §4.1). Las sesiones anteriores no pueden
 * obtener una tagKey sin repetir el intercambio de QR, así que los contactos se eliminan. La
 * identidad y los ajustes se conservan.
 */
internal val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("DROP TABLE `ratchet_states`")
        db.execSQL("DELETE FROM `contacts`")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `ratchet_states` (`contactId` INTEGER NOT NULL, " +
                "`chainKeySend` BLOB NOT NULL, `chainKeyReceive` BLOB NOT NULL, " +
                "`tagKeySend` BLOB NOT NULL, `tagKeyReceive` BLOB NOT NULL, " +
                "`counterSend` INTEGER NOT NULL, `counterReceive` INTEGER NOT NULL, " +
                "PRIMARY KEY(`contactId`), FOREIGN KEY(`contactId`) REFERENCES `contacts`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE CASCADE )"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `skipped_keys` (`contactId` INTEGER NOT NULL, " +
                "`position` INTEGER NOT NULL, `messageKey` BLOB NOT NULL, " +
                "PRIMARY KEY(`contactId`, `position`), FOREIGN KEY(`contactId`) REFERENCES `contacts`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE CASCADE )"
        )
    }
}

/** Datos para repetir la última respuesta de QR (definitions.md §8). Conserva todo. */
internal val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `ratchet_states` ADD COLUMN `answeredInitNonce` BLOB")
        db.execSQL("ALTER TABLE `ratchet_states` ADD COLUMN `answeredResponseNonce` BLOB")
    }
}

/** Contactos verificados (definitions.md §4). Los existentes quedan sin verificar. */
internal val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `contacts` ADD COLUMN `verified` INTEGER NOT NULL DEFAULT 0")
    }
}

/** Contactos post-cuánticos (definitions.md §9). Conserva todo; los existentes siguen como Standard. */
internal val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `contacts` ADD COLUMN `kemKeyHash` BLOB")
        db.execSQL("ALTER TABLE `ratchet_states` ADD COLUMN `answeredKemCiphertext` BLOB")
    }
}

/**
 * Todas, en orden. Al cambiar una tabla: subir [SecureDatabase.VERSION], agregar aquí la migración y
 * registrar el esquema nuevo en SchemaFreezeTest. Nunca borrar datos del usuario para simplificarla.
 */
internal val ALL_MIGRATIONS = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)

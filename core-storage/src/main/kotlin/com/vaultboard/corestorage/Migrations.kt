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

/** Vault (definitions.md §15). Solo agrega su tabla. */
internal val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `vault_items` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`type` INTEGER NOT NULL, `contactId` INTEGER, `contactName` TEXT NOT NULL, " +
                "`savedAt` INTEGER NOT NULL, `text` TEXT, `fileName` TEXT, `mimeType` TEXT, `size` INTEGER, " +
                "`storedName` TEXT, `fileKey` BLOB, `sourceTag` BLOB, " +
                "FOREIGN KEY(`contactId`) REFERENCES `contacts`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL )"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_vault_items_contactId` ON `vault_items` (`contactId`)")
    }
}

/**
 * Quita la copia de las claves privadas propias que se abría sin la passphrase (definitions.md §5.1).
 * Siguen en su sobre. Pide además limpiar otra vez el espacio libre, para que no quede rastro de ella.
 */
internal val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `identity` DROP COLUMN `innerCiphertext`")
        db.execSQL("ALTER TABLE `identity` DROP COLUMN `innerIv`")
        db.execSQL("PRAGMA application_id = 0")
    }
}

/**
 * QR v4 (definitions.md §8): invitaciones de un solo uso y su duración. La clave ML-KEM propia pasa a ser
 * temporal, así que se borra la fija y se limpia el espacio libre. Contactos, sesiones y marcas de
 * verificado se conservan; solo deja de poder repetirse una respuesta en el formato anterior.
 */
internal val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `invitations` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`code` BLOB NOT NULL, `ratchetMode` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, " +
                "`expiresAt` INTEGER NOT NULL, `payload` BLOB NOT NULL, `ephemeralPrivateKey` BLOB NOT NULL, " +
                "`kemPrivateKey` BLOB)"
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_invitations_code` ON `invitations` (`code`)")
        db.execSQL("ALTER TABLE `app_settings` ADD COLUMN `invitationValidity` INTEGER NOT NULL DEFAULT 86400000")
        for (column in listOf("answeredInitNonce", "answeredResponseNonce", "answeredKemCiphertext")) {
            db.execSQL("ALTER TABLE `ratchet_states` DROP COLUMN `$column`")
        }
        db.execSQL("ALTER TABLE `ratchet_states` ADD COLUMN `answeredCode` BLOB")
        db.execSQL("ALTER TABLE `ratchet_states` ADD COLUMN `answeredResponse` BLOB")
        db.execSQL("ALTER TABLE `contacts` DROP COLUMN `kemKeyHash`")
        db.execSQL("DELETE FROM `identity` WHERE `id` <> 0")
        db.execSQL("PRAGMA application_id = 0")
    }
}

/** La duración se elige al crear cada invitación (definitions.md §8): deja de ser un ajuste. */
internal val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `app_settings` DROP COLUMN `invitationValidity`")
    }
}

/**
 * Hasta dos sesiones por contacto, para conservar la anterior al renovar (definitions.md §4.1). Cada una pasa a
 * tener su propio id, y las claves saltadas dependen de ella. Pide limpiar el espacio libre: las tablas antiguas
 * tenían claves.
 */
internal val MIGRATION_9_10 = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val columns = "`contactId`, `chainKeySend`, `chainKeyReceive`, `tagKeySend`, `tagKeyReceive`, " +
            "`counterSend`, `counterReceive`, `answeredCode`, `answeredResponse`"
        db.execSQL("ALTER TABLE `skipped_keys` RENAME TO `old_skipped_keys`")
        db.execSQL("ALTER TABLE `ratchet_states` RENAME TO `old_ratchet_states`")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `ratchet_states` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`contactId` INTEGER NOT NULL, `chainKeySend` BLOB NOT NULL, `chainKeyReceive` BLOB NOT NULL, " +
                "`tagKeySend` BLOB NOT NULL, `tagKeyReceive` BLOB NOT NULL, `counterSend` INTEGER NOT NULL, " +
                "`counterReceive` INTEGER NOT NULL, `answeredCode` BLOB, `answeredResponse` BLOB, " +
                "FOREIGN KEY(`contactId`) REFERENCES `contacts`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_ratchet_states_contactId` ON `ratchet_states` (`contactId`)")
        db.execSQL("INSERT INTO `ratchet_states` ($columns) SELECT $columns FROM `old_ratchet_states`")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `skipped_keys` (`sessionId` INTEGER NOT NULL, `position` INTEGER NOT NULL, " +
                "`messageKey` BLOB NOT NULL, PRIMARY KEY(`sessionId`, `position`), " +
                "FOREIGN KEY(`sessionId`) REFERENCES `ratchet_states`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
        )
        db.execSQL(
            "INSERT INTO `skipped_keys` SELECT s.`id`, k.`position`, k.`messageKey` FROM `old_skipped_keys` k " +
                "JOIN `ratchet_states` s ON s.`contactId` = k.`contactId`"
        )
        db.execSQL("DROP TABLE `old_skipped_keys`")
        db.execSQL("DROP TABLE `old_ratchet_states`")
        db.execSQL("PRAGMA application_id = 0")
    }
}

/**
 * Todas, en orden. Al cambiar una tabla: subir [SecureDatabase.VERSION], agregar aquí la migración y
 * registrar el esquema nuevo en SchemaFreezeTest. Nunca borrar datos del usuario para simplificarla.
 */
internal val ALL_MIGRATIONS = arrayOf(
    MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
    MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10
)

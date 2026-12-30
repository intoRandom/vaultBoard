// core-storage/src/main/kotlin/com/vaultboard/corestorage/Migrations.kt

package com.vaultboard.corestorage

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Sessions with a tagKey and skipped keys (definitions.md §4.1). Earlier sessions cannot obtain a
 * tagKey without repeating the QR exchange, so contacts are deleted. The identity and the settings
 * are kept.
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

/** Data to repeat the last QR response (definitions.md §8). Keeps everything. */
internal val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `ratchet_states` ADD COLUMN `answeredInitNonce` BLOB")
        db.execSQL("ALTER TABLE `ratchet_states` ADD COLUMN `answeredResponseNonce` BLOB")
    }
}

/** Verified contacts (definitions.md §4). Existing ones remain unverified. */
internal val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `contacts` ADD COLUMN `verified` INTEGER NOT NULL DEFAULT 0")
    }
}

/** Post-quantum contacts (definitions.md §9). Keeps everything; existing ones remain Standard. */
internal val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `contacts` ADD COLUMN `kemKeyHash` BLOB")
        db.execSQL("ALTER TABLE `ratchet_states` ADD COLUMN `answeredKemCiphertext` BLOB")
    }
}

/** Vault (definitions.md §15). Only adds its table. */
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
 * Removes the copy of the own private keys that could be opened without the passphrase (definitions.md §5.1).
 * They remain in their envelope. It also asks to clean the free space again, so that no trace of it is left.
 */
internal val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `identity` DROP COLUMN `innerCiphertext`")
        db.execSQL("ALTER TABLE `identity` DROP COLUMN `innerIv`")
        db.execSQL("PRAGMA application_id = 0")
    }
}

/**
 * QR v4 (definitions.md §8): single-use invitations and their duration. The own ML-KEM key becomes
 * ephemeral, so the long-term one is deleted and the free space is cleaned. Contacts, sessions and verified
 * marks are kept; the only loss is that a response in the previous format can no longer be repeated.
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

/** The duration is chosen when creating each invitation (definitions.md §8): it is no longer a setting. */
internal val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `app_settings` DROP COLUMN `invitationValidity`")
    }
}

/**
 * Up to two sessions per contact, to keep the previous one when renewing (definitions.md §4.1). Each one gets
 * its own id, and skipped keys depend on it. It asks to clean the free space: the old tables contained
 * keys.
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
 * All of them, in order. When changing a table: raise [SecureDatabase.VERSION], add the migration here and
 * register the new schema in SchemaFreezeTest. Never delete user data to simplify one.
 */
internal val ALL_MIGRATIONS = arrayOf(
    MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
    MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10
)

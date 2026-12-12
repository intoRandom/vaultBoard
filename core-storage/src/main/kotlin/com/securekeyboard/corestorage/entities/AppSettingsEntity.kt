// core-storage/src/main/kotlin/com/securekeyboard/corestorage/entities/AppSettingsEntity.kt

package com.securekeyboard.corestorage.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Single-row table for app-wide settings stored inside the encrypted DB (doc: level_db is the
 * source of truth, level_app outside the DB is only for pre-unlock UI decisions). Separate table
 * from IdentityEntity since this is expected to grow with unrelated settings over time.
 */
@Entity(tableName = "app_settings")
internal data class AppSettingsEntity(@PrimaryKey val id: Int = SINGLE_ROW_ID, val securityLevel: Int) {
    companion object {
        const val SINGLE_ROW_ID = 0
    }
}

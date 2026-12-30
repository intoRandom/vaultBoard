package com.vaultboard.coresession.auth

import com.vaultboard.corekeystore.DeviceSecret

/** El Keystore real solo existe en un dispositivo. */
internal object FakeDeviceSecret : DeviceSecret {
    override fun bind(key: ByteArray, createIfMissing: Boolean) = ByteArray(key.size) { (key[it] + 1).toByte() }
}

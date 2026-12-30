package com.vaultboard.coresession.auth

import com.vaultboard.corekeystore.DeviceSecret

/** The real Keystore only exists on a device. */
internal object FakeDeviceSecret : DeviceSecret {
    override fun bind(key: ByteArray, createIfMissing: Boolean) = ByteArray(key.size) { (key[it] + 1).toByte() }
}

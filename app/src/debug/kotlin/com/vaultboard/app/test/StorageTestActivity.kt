// app/src/debug/kotlin/com/vaultboard/app/test/StorageTestActivity.kt

package com.vaultboard.app.test

import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.vaultboard.coredomain.model.Contact
import com.vaultboard.corekeystore.WrappedKeyMaterial
import com.vaultboard.corestorage.AuthenticatedStorageAccess
import com.vaultboard.corestorage.DbKeyProvider
import com.vaultboard.corestorage.PassphraseEnvelope
import com.vaultboard.corestorage.PassphraseEnvelopeCipher
import com.vaultboard.corestorage.RoomSecureStoreOpener
import kotlinx.coroutines.launch

private var recoveredDbKey: ByteArray? = null

/**
 * CP7 manual verification screen. Not part of the final UI — same role CryptoTestActivity played
 * for CP2. Validates the two-layer flow (Keystore + passphrase) end-to-end with real biometric
 * prompts, including that a wrong passphrase fails before any second prompt.
 */
class StorageTestActivity : AppCompatActivity() {

    private val dbKeyProvider = DbKeyProvider()
    private val dbEnvelope = PassphraseEnvelopeCipher()
    private val access = AuthenticatedStorageAccess(dbKeyProvider = dbKeyProvider)

    private var originalDbKey: ByteArray? = null
    private var innerWrapped: WrappedKeyMaterial? = null
    private var envelope: PassphraseEnvelope? = null
    private val testPassphrase = "correct horse battery staple"

    private lateinit var statusText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout =
                LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(32, 32, 32, 32)
                }

        statusText = TextView(this).apply { text = "Estado: sin DB_KEY" }

        val generateButton =
                Button(this).apply {
                    text = "1. Generar DB_KEY + wrap Keystore (requiere auth)"
                    setOnClickListener { generateAndWrap() }
                }

        val envelopeButton =
                Button(this).apply {
                    text = "2. Envolver con passphrase correcta"
                    setOnClickListener { wrapWithPassphrase() }
                }

        val unlockCorrectButton =
                Button(this).apply {
                    text = "3. Desbloquear con passphrase correcta (requiere auth de nuevo)"
                    setOnClickListener { lifecycleScope.launch { unlockWithPassphrase(testPassphrase) } }
                }

        val unlockWrongButton =
                Button(this).apply {
                    text = "4. Intentar con passphrase incorrecta (debe fallar SIN pedir auth)"
                    setOnClickListener { lifecycleScope.launch { unlockWithPassphrase("wrong passphrase") } }
                }

        val dbTestButton = 
                Button(this).apply {
                    text = "5. Abrir DB, insertar contacto, cerrar y reabrir (verificar persistencia)"
                    setOnClickListener { testDatabaseRoundTrip() }
                }

        layout.addView(statusText)
        layout.addView(generateButton)
        layout.addView(envelopeButton)
        layout.addView(unlockCorrectButton)
        layout.addView(unlockWrongButton)
        layout.addView(dbTestButton)
        setContentView(layout)

        dbKeyProvider.ensureWrappingKeyExists()
    }

    private fun generateAndWrap() {
        val cipher = dbKeyProvider.createEncryptCipher()
        val promptInfo =
                BiometricPrompt.PromptInfo.Builder()
                        .setTitle("Generar DB_KEY")
                        .setSubtitle("Autenticate para envolver la clave de la DB")
                        .setAllowedAuthenticators(
                                androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG or
                                        androidx.biometric.BiometricManager.Authenticators
                                                .DEVICE_CREDENTIAL
                        )
                        .build()
        
        val prompt =
                BiometricPrompt(
                        this,
                        ContextCompat.getMainExecutor(this),
                        object : BiometricPrompt.AuthenticationCallback() {
                            override fun onAuthenticationSucceeded(
                                    result: BiometricPrompt.AuthenticationResult
                            ) {
                                val authenticatedCipher = result.cryptoObject!!.cipher!!
                                val (rawKey, wrapped) =
                                        dbKeyProvider.generateAndWrap(authenticatedCipher)
                                originalDbKey = rawKey
                                innerWrapped = wrapped
                                statusText.text = "Estado: DB_KEY generada y envuelta (Keystore) OK"
                                toast("Paso 1 OK")
                            }
                        
                            override fun onAuthenticationError(
                                    errorCode: Int,
                                    errString: CharSequence
                            ) {
                                toast("Auth falló: $errString")
                            }

                            override fun onAuthenticationFailed() {
                                toast("Auth no reconocida, reintentá")
                            }
                        }
                )

        prompt.authenticate(promptInfo, BiometricPrompt.CryptoObject(cipher))
    }


    private fun wrapWithPassphrase() {
        val inner = innerWrapped
        if (inner == null) {
            toast("Primero generá la DB_KEY (paso 1)")
            return
        }
        lifecycleScope.launch {
            envelope = dbEnvelope.wrap(inner, testPassphrase)
            statusText.text = "Estado: envuelta con passphrase OK"
            toast("Paso 2 OK")
        }
    }

    private suspend fun unlockWithPassphrase(passphrase: String) {
        val currentEnvelope = envelope
        if (currentEnvelope == null) {
            toast("Primero envolvé con passphrase (paso 2)")
            return
        }

        val passphraseUnwrapped =
                try {
                    dbEnvelope.unwrap(currentEnvelope, passphrase)
                } catch (e: javax.crypto.AEADBadTagException) {
                    statusText.text =
                            "✅ Correcto: passphrase incorrecta falló ANTES del prompt biométrico"
                    toast("✅ Falló como se esperaba, sin gastar auth")
                    return
                }

        val cipher = dbKeyProvider.createDecryptCipher(passphraseUnwrapped.iv)
        val promptInfo =
                BiometricPrompt.PromptInfo.Builder()
                        .setTitle("Desbloquear DB_KEY")
                        .setSubtitle("Autenticate para acceder a la clave de la DB")
                        .setAllowedAuthenticators(
                                androidx.biometric.BiometricManager.Authenticators
                                        .BIOMETRIC_STRONG or
                                        androidx.biometric.BiometricManager.Authenticators
                                                .DEVICE_CREDENTIAL
                        )
                        .build()

        val prompt =
                BiometricPrompt(
                        this,
                        ContextCompat.getMainExecutor(this),
                        object : BiometricPrompt.AuthenticationCallback() {
                            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                                val authenticatedCipher = result.cryptoObject!!.cipher!!
                                val recovered = dbKeyProvider.unwrap(authenticatedCipher, passphraseUnwrapped)
                                recoveredDbKey = recovered
                                val matches = recovered.contentEquals(originalDbKey)
                                statusText.text = "Estado: unlock OK. Coincide con original: $matches"
                                toast(if (matches) "Unlock correcto, coincide" else "ERROR: no coincide")
                            }

                            override fun onAuthenticationError(
                                    errorCode: Int,
                                    errString: CharSequence
                            ) {
                                toast("Auth falló: $errString")
                            }

                            override fun onAuthenticationFailed() {
                                toast("Auth no reconocida, reintentá")
                            }
                        }
                )

        prompt.authenticate(promptInfo, BiometricPrompt.CryptoObject(cipher))
    }

    private fun testDatabaseRoundTrip() {
        val dbKey = recoveredDbKey
        if (dbKey == null) {
            toast("Primero desbloqueá la DB_KEY (paso 3)")
            return
        }
    
        lifecycleScope.launch {
            try {
                // First open: insert a test contact
                val opener = RoomSecureStoreOpener(applicationContext)
                val testContact =
                        Contact(
                                name = "Test Contact",
                                publicKey = ByteArray(32) { it.toByte() },
                                fingerprint = "abc123fingerprint"
                        )
                val insertedId = opener.open(dbKey).use { it.contacts.insert(testContact) }

                // Reopen with the same key and verify the contact persisted
                val retrieved = opener.open(dbKey).use { it.contacts.getById(insertedId) }
            
                val matches = retrieved != null && retrieved.name == "Test Contact"
                statusText.text = "Estado: DB round-trip OK. Contacto persistido: $matches"
                toast(if (matches) "✅ Persistencia OK" else "❌ ERROR: no persistió")
            } catch (e: Exception) {
                statusText.text = "❌ Error DB: ${e.javaClass.simpleName}: ${e.message}"
                toast("Error: ${e.message}")
            }
        }
    }


    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}

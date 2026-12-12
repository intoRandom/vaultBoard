// app/src/debug/kotlin/com/securekeyboard/app/test/CryptoTestActivity.kt
package com.securekeyboard.app.test

import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import com.securekeyboard.corecrypto.IdentityGenerator
import com.securekeyboard.corecrypto.X25519KeyPair
import com.securekeyboard.corekeystore.IdentityKeystoreWrapper
import com.securekeyboard.corekeystore.WrappedKeyMaterial

/**
 * CP2 manual verification screen. Not part of the final keyboard UI —
 * exists only to validate, on a real device, the "happy path" that cannot
 * be automated: successful wrap/unwrap after real biometric/PIN auth, and
 * that repeated operations each require fresh authentication (timeout=0).
 */
class CryptoTestActivity : AppCompatActivity() {

    private val wrapper = IdentityKeystoreWrapper()
    private var currentIdentity: X25519KeyPair? = null
    private var currentWrapped: WrappedKeyMaterial? = null
    private lateinit var statusText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 32)
        }

        statusText = TextView(this).apply { text = "Estado: sin identidad" }

        val generateButton = Button(this).apply {
            text = "1. Generar identidad + wrap (requiere auth)"
            setOnClickListener { generateAndWrap() }
        }

        val unwrapButton = Button(this).apply {
            text = "2. Unwrap (requiere auth de nuevo)"
            setOnClickListener { unwrapAndVerify() }
        }

        val rawUnwrapButton = Button(this).apply {
            text = "3. Intentar unwrap SIN prompt (debe fallar aunque acabes de autenticarte)"
            setOnClickListener { attemptRawUnwrapWithoutPrompt() }
        }
        
        layout.addView(statusText)
        layout.addView(generateButton)
        layout.addView(unwrapButton)
        layout.addView(rawUnwrapButton)
        setContentView(layout)

        wrapper.ensureWrappingKeyExists()
    }

    private fun generateAndWrap() {
        val identity = IdentityGenerator.generateIdentity()
        currentIdentity = identity

        val cipher = wrapper.createEncryptCipher()
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Proteger identidad")
            .setSubtitle("Autenticate para envolver la clave privada")
            .setAllowedAuthenticators(
                androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            .build()

        val prompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    val authenticatedCipher = result.cryptoObject!!.cipher!!
                    val wrapped = wrapper.finishWrap(authenticatedCipher, identity.privateKey)
                    currentWrapped = wrapped
                    statusText.text = "Estado: identidad generada y envuelta OK. " +
                        "Ciphertext: ${wrapped.ciphertext.size} bytes"
                    toast("Wrap exitoso")
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    toast("Auth falló: $errString")
                }

                override fun onAuthenticationFailed() {
                    toast("Auth no reconocida, reintentá")
                }
            }
        )

        prompt.authenticate(promptInfo, BiometricPrompt.CryptoObject(cipher))
    }

    private fun unwrapAndVerify() {
        val wrapped = currentWrapped
        val original = currentIdentity
        if (wrapped == null || original == null) {
            toast("Primero generá y envolvé una identidad (paso 1)")
            return
        }

        val cipher = wrapper.createDecryptCipher(wrapped.iv)
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Acceder a identidad")
            .setSubtitle("Autenticate para desenvolver la clave privada")
            .setAllowedAuthenticators(
                androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            .build()

        val prompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    val authenticatedCipher = result.cryptoObject!!.cipher!!
                    val recovered = wrapper.finishUnwrap(authenticatedCipher, wrapped.ciphertext)
                    val matches = recovered.contentEquals(original.privateKey)
                    statusText.text = "Estado: unwrap OK. Coincide con original: $matches"
                    toast(if (matches) "Unwrap correcto, coincide" else "ERROR: no coincide")
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    toast("Auth falló: $errString")
                }

                override fun onAuthenticationFailed() {
                    toast("Auth no reconocida, reintentá")
                }
            }
        )

        prompt.authenticate(promptInfo, BiometricPrompt.CryptoObject(cipher))
    }

    private fun attemptRawUnwrapWithoutPrompt() {
        val wrapped = currentWrapped
        if (wrapped == null) {
            toast("Primero generá y envolvé una identidad (paso 1)")
            return
        }
        try {
            val cipher = wrapper.createDecryptCipher(wrapped.iv)
            val recovered = cipher.doFinal(wrapped.ciphertext) // sin pasar por BiometricPrompt
            // Si esto tiene éxito, timeout=0 NO está funcionando como se espera.
            statusText.text = "⚠️ ALERTA: unwrap directo tuvo éxito SIN auth explícita. " +
            "timeout=0 no se está respetando. Bytes: ${recovered.size}"
            toast("⚠️ Riesgo de seguridad: no pidió auth")
        } catch (e: Exception) {
            statusText.text = "✅ Correcto: unwrap directo falló sin auth (${e.javaClass.simpleName})"
            toast("✅ Correcto, exige auth siempre")
        }
    }
    
    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}

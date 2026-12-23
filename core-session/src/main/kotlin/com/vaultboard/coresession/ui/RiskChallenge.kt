// core-session/src/main/kotlin/com/vaultboard/coresession/ui/RiskChallenge.kt

package com.vaultboard.coresession.ui

import java.security.SecureRandom
import kotlin.random.Random
import kotlin.random.asKotlinRandom

/** Palabra que hay que buscar en el texto de la alerta: obliga a leerla en vez de aceptarla. */
internal class RiskChallenge(
    private val words: List<String>,
    private val random: Random = SecureRandom().asKotlinRandom()
) {
    var word: String = words.random(random)
        private set

    fun matches(answer: String): Boolean = answer.trim().equals(word, ignoreCase = true)

    /** Tras un fallo la palabra cambia: hay que volver a leer. */
    fun renew() {
        word = words.filter { it != word }.random(random)
    }
}

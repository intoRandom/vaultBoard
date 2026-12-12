// feature-ime/src/main/kotlin/com/vaultboard/feature/ime/input/TextInserter.kt

package com.vaultboard.feature.ime.input

/** Abstracts InputConnection.commitText — keeps the controller testable in JVM. */
interface TextInserter {
    fun commitText(text: String)
}

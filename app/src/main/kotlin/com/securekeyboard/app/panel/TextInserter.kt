// app/src/main/kotlin/com/securekeyboard/app/panel/TextInserter.kt

package com.securekeyboard.app.panel

/** Abstracts InputConnection.commitText — keeps the controller testable in JVM. */
interface TextInserter {
    fun commitText(text: String)
}

package com.spockledorf.wellprovisioned.ui

import androidx.compose.ui.test.junit4.ComposeTestRule

/**
 * Waits for work that finishes off the main thread (Room, DataStore) after a UI action. The
 * condition may block (runBlocking); the main thread runs between checks, which a blocking
 * condition inside waitUntil would not allow.
 */
fun ComposeTestRule.eventually(timeoutMillis: Long = 5_000, condition: () -> Boolean) {
    val deadline = System.currentTimeMillis() + timeoutMillis
    while (true) {
        waitForIdle()
        if (condition()) return
        if (System.currentTimeMillis() > deadline) throw AssertionError("Condition not met within $timeoutMillis ms")
        Thread.sleep(STEP_MILLIS)
    }
}

private const val STEP_MILLIS = 50L

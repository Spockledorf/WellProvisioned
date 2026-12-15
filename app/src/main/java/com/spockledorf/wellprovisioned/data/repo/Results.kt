package com.spockledorf.wellprovisioned.data.repo

import android.database.SQLException

/** Runs a database write, turning constraint and other SQL errors into a failed [Result]. */
internal inline fun <T> catchingSql(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: SQLException) {
        Result.failure(e)
    }

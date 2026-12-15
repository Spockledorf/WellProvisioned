package com.spockledorf.wellprovisioned.domain.model

import java.util.UUID

/** New random id. All ids are String UUIDs so a future sync needs no migration. */
public fun newId(): String = UUID.randomUUID().toString()

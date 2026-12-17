package com.spockledorf.wellprovisioned.domain.model

import com.spockledorf.wellprovisioned.domain.platform.randomUuid

/** New random id. All ids are String UUIDs so a future sync needs no migration. */
public fun newId(): String = randomUuid()

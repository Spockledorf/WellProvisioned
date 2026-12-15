package com.spockledorf.wellprovisioned.data.repo

import com.spockledorf.wellprovisioned.data.db.DatabaseTest
import com.spockledorf.wellprovisioned.data.db.entity.UnitEntity
import com.spockledorf.wellprovisioned.domain.SeedUnits
import java.time.Clock
import java.time.ZoneId
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.runBlocking
import org.junit.Before

/** Repositories over an in-memory database, the seed units, and a clock the test controls. */
abstract class RepositoryTest : DatabaseTest() {
    protected var now: Long = 1_000L

    protected val clock: Clock = object : Clock() {
        override fun getZone() = ZoneOffset.UTC
        override fun withZone(zone: ZoneId?) = this
        override fun instant(): Instant = Instant.ofEpochMilli(now)
    }

    @Before
    fun seedUnits() = runBlocking {
        db.referenceDataDao().insertUnits(
            SeedUnits.catalog.all.map {
                UnitEntity(it.id, it.singular, it.plural, it.abbr, it.dimension, it.toBase, null, it.system, true)
            },
        )
    }
}

package com.spockledorf.wellprovisioned.data.repo

import com.spockledorf.wellprovisioned.data.db.dao.ReferenceDataDao
import com.spockledorf.wellprovisioned.data.repo.Mappers.toDomain
import com.spockledorf.wellprovisioned.domain.model.Aisle
import com.spockledorf.wellprovisioned.domain.model.Category
import com.spockledorf.wellprovisioned.domain.model.UnitDef
import com.spockledorf.wellprovisioned.domain.quantity.UnitCatalog
import com.spockledorf.wellprovisioned.domain.repository.ReferenceDataRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

public class RoomReferenceDataRepository @Inject constructor(
    private val dao: ReferenceDataDao,
) : ReferenceDataRepository {

    override fun observeCategories(): Flow<List<Category>> =
        dao.observeCategories().map { rows -> rows.map { it.toDomain() } }

    override fun observeAisles(): Flow<List<Aisle>> = dao.observeAisles().map { rows -> rows.map { it.toDomain() } }

    override fun observeUnits(): Flow<List<UnitDef>> = dao.observeUnits().map { rows -> rows.map { it.toDomain() } }

    override suspend fun unitCatalog(): UnitCatalog = UnitCatalog(dao.units().map { it.toDomain() })
}

package com.spockledorf.wellprovisioned.data.repo

import androidx.room.withTransaction
import com.spockledorf.wellprovisioned.data.db.WellProvisionedDatabase
import com.spockledorf.wellprovisioned.data.db.entity.ShoppingItemEntity
import com.spockledorf.wellprovisioned.data.db.entity.ShoppingListEntity
import com.spockledorf.wellprovisioned.domain.model.Price
import com.spockledorf.wellprovisioned.domain.model.ShoppingItem
import com.spockledorf.wellprovisioned.domain.model.ShoppingList
import com.spockledorf.wellprovisioned.domain.model.ShoppingStatus
import com.spockledorf.wellprovisioned.domain.model.newId
import com.spockledorf.wellprovisioned.domain.quantity.QuantityLine
import com.spockledorf.wellprovisioned.domain.quantity.UnitCatalog
import com.spockledorf.wellprovisioned.domain.repository.ReferenceDataRepository
import com.spockledorf.wellprovisioned.domain.repository.ShoppingListRepository
import com.spockledorf.wellprovisioned.domain.shopping.IngredientNames
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

public class RoomShoppingListRepository @Inject constructor(
    private val db: WellProvisionedDatabase,
    private val referenceData: ReferenceDataRepository,
    private val clock: Clock,
) : ShoppingListRepository {

    private val dao = db.shoppingDao()
    private val lastPrices = db.lastPriceDao()

    /** One stored quantity line: `{"q":1.5,"unit":"tsp"}`; unit is null for plain counts. */
    @Serializable
    internal data class StoredLine(
        @SerialName("q") val quantity: Double,
        @SerialName("unit") val unitId: String? = null,
    )

    private val lineList = ListSerializer(StoredLine.serializer())

    override fun observeCurrentList(): Flow<ShoppingList?> = dao.observeCurrentList().map { it?.toDomain() }

    override fun observeItems(listId: String): Flow<List<ShoppingItem>> = dao.observeItems(listId).map { rows ->
        val catalog = referenceData.unitCatalog()
        rows.map { it.toDomain(catalog) }
    }

    override suspend fun items(listId: String): List<ShoppingItem> {
        val catalog = referenceData.unitCatalog()
        return dao.items(listId).map { it.toDomain(catalog) }
    }

    override suspend fun replaceList(list: ShoppingList, items: List<ShoppingItem>) {
        val now = clock.millis()
        dao.replaceList(
            ShoppingListEntity(list.id, list.startDate, list.endDate, list.generatedAt),
            items.distinctBy { it.key }.map { it.copy(listId = list.id).toEntity(now) },
        )
    }

    override suspend fun setStatus(itemId: String, status: ShoppingStatus) {
        dao.setStatus(itemId, status, clock.millis())
    }

    override suspend fun addManualItem(listId: String, name: String): Result<ShoppingItem> {
        val displayName = name.trim()
        if (displayName.isEmpty()) return Result.failure(IllegalArgumentException("Item name is blank"))
        val now = clock.millis()
        val item = ShoppingItem(
            id = newId(),
            listId = listId,
            key = ShoppingItem.MANUAL_KEY_PREFIX + newId(),
            displayName = displayName,
            isManual = true,
            createdAt = now,
            updatedAt = now,
        )
        return catchingSql { dao.insertItem(item.toEntity(now)) }.map { item }
    }

    override suspend fun deleteItem(itemId: String) {
        dao.deleteItem(itemId)
    }

    override suspend fun setPrice(itemId: String, price: Price?): Result<Unit> = catchingSql {
        db.withTransaction {
            val row = dao.item(itemId) ?: return@withTransaction
            val now = clock.millis()
            val columns = PriceColumns.of(price)
            dao.setPrice(itemId, columns.priceCents, columns.unitPriceCents, columns.priceAmount, columns.priceUnitId, now)
            if (price != null) lastPrices.upsert(columns.toLastPrice(IngredientNames.normalize(row.displayName), now))
        }
    }

    override suspend fun lastPrice(displayName: String): Price? {
        val row = lastPrices.byKey(IngredientNames.normalize(displayName)) ?: return null
        return PriceColumns(row.priceCents, row.unitPriceCents, row.priceAmount, row.priceUnitId).toPrice(referenceData.unitCatalog())
    }

    override suspend fun addToCart(listId: String, name: String, price: Price?): Result<ShoppingItem> {
        val displayName = name.trim()
        if (displayName.isEmpty()) return Result.failure(IllegalArgumentException("Item name is blank"))
        val now = clock.millis()
        val item = ShoppingItem(
            id = newId(),
            listId = listId,
            key = ShoppingItem.MANUAL_KEY_PREFIX + newId(),
            displayName = displayName,
            status = ShoppingStatus.BOUGHT,
            isManual = true,
            createdAt = now,
            updatedAt = now,
            price = price,
        )
        return catchingSql {
            db.withTransaction {
                dao.insertItem(item.toEntity(now))
                if (price != null) lastPrices.upsert(PriceColumns.of(price).toLastPrice(IngredientNames.normalize(displayName), now))
            }
        }.map { item }
    }

    override suspend fun restoreItems(items: List<ShoppingItem>) {
        if (items.isEmpty()) return
        val now = clock.millis()
        // Skip items whose list is gone or that are already back.
        val listIds = items.map { it.listId }.toSet()
        val present = listIds.flatMap { dao.items(it) }.mapTo(HashSet()) { it.id }
        val listExists = dao.observeCurrentList().first()?.id
        dao.insertItems(items.filter { it.id !in present && it.listId == listExists }.map { it.toEntity(now) })
    }

    override suspend fun clearBought(listId: String): Int = dao.deleteBought(listId)

    private fun ShoppingListEntity.toDomain() = ShoppingList(id, startDate, endDate, generatedAt)

    private fun ShoppingItem.toEntity(now: Long) = ShoppingItemEntity(
        id = id,
        listId = listId,
        key = key,
        ingredientId = ingredientId,
        displayName = displayName,
        aisleId = aisleId,
        linesJson = Mappers.json.encodeToString(lineList, lines.map { StoredLine(it.quantity, it.unit?.id) }),
        hasUnspecifiedAmount = hasUnspecifiedAmount,
        status = status,
        isManual = isManual,
        sourceRecipeIdsJson = Mappers.encodeStrings(sourceRecipeIds.sorted()),
        createdAt = createdAt.takeIf { it > 0 } ?: now,
        updatedAt = now,
    ).let { entity ->
        val columns = PriceColumns.of(price)
        entity.copy(
            priceCents = columns.priceCents,
            unitPriceCents = columns.unitPriceCents,
            priceAmount = columns.priceAmount,
            priceUnitId = columns.priceUnitId,
        )
    }

    private fun ShoppingItemEntity.toDomain(catalog: UnitCatalog) = ShoppingItem(
        id = id,
        listId = listId,
        key = key,
        displayName = displayName,
        // A line whose unit is no longer known keeps its amount as a plain count.
        lines = runCatching { Mappers.json.decodeFromString(lineList, linesJson) }.getOrDefault(emptyList())
            .map { QuantityLine(it.quantity, it.unitId?.let(catalog::byId)) },
        hasUnspecifiedAmount = hasUnspecifiedAmount,
        ingredientId = ingredientId,
        aisleId = aisleId,
        status = status,
        isManual = isManual,
        sourceRecipeIds = Mappers.decodeStrings(sourceRecipeIdsJson).toSet(),
        createdAt = createdAt,
        updatedAt = updatedAt,
        price = PriceColumns(priceCents, unitPriceCents, priceAmount, priceUnitId).toPrice(catalog),
    )
}

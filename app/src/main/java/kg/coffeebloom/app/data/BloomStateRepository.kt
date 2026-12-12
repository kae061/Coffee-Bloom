package kg.coffeebloom.app.data

import kg.coffeebloom.app.BloomData
import kg.coffeebloom.app.DrinkRecord
import kg.coffeebloom.app.Product
import kotlinx.coroutines.flow.Flow

internal interface BloomStateRepository {
    val menu: Flow<List<DrinkRecord>>
    val lastSync: Long
    suspend fun initialize(): BloomData
    suspend fun save(data: BloomData)
    suspend fun setFavorite(id: String, favorite: Boolean)
    suspend fun syncCatalog(): Int
    suspend fun searchCatalog(query: String): List<Product>
}

package kg.coffeebloom.app.ui

import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kg.coffeebloom.app.Product
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

internal data class CatalogSearch(val term: String = "", val serverMatches: Set<String>? = null)

@Composable
internal fun rememberCatalogSearch(store: BloomViewModel, query: String): CatalogSearch {
    val ui by store.state.collectAsStateWithLifecycle()
    var search by remember { mutableStateOf(CatalogSearch()) }
    LaunchedEffect(query, ui.apiOrigin) {
        val term = query.trim().take(80)
        if (term.isNotEmpty()) delay(350)
        val matches = if (term.isEmpty() || ui.apiOrigin == null) null else try {
            store.searchCatalog(term).map(Product::id).toSet()
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { null }
        search = CatalogSearch(term, matches)
    }
    return search
}

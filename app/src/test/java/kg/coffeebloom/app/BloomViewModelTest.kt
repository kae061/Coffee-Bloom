package kg.coffeebloom.app

import android.app.Application
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.core.app.ApplicationProvider
import kg.coffeebloom.app.data.BloomApiFactory
import kg.coffeebloom.app.data.BloomPreferences
import kg.coffeebloom.app.data.BloomStateRepository
import kg.coffeebloom.app.data.VenueRepository
import kg.coffeebloom.app.data.WeatherRepository
import kg.coffeebloom.app.ui.BloomViewModel
import kg.coffeebloom.app.ui.CatalogUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@OptIn(ExperimentalCoroutinesApi::class)
class BloomViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val models = ViewModelStore()
    private val repository = FakeRepository()

    @Before fun setUp() { Dispatchers.setMain(dispatcher) }

    @After fun tearDown() {
        models.clear()
        Dispatchers.resetMain()
        CatalogState.items = seedProducts
    }

    @Test fun catalogObservesChangesAndReportsEmptyMenu() = runTest(dispatcher) {
        val viewModel = viewModel()
        assertEquals(CatalogUiState.Loading, viewModel.state.value.catalog)
        runCurrent()
        assertEquals(CatalogUiState.Empty, viewModel.state.value.catalog)

        val latte = seedProducts.first { it.id == "latte" }
        repository.menu.value = listOf(latte.record(favorite = true))
        runCurrent()
        assertEquals(CatalogUiState.Data(listOf(latte)), viewModel.state.value.catalog)
        assertEquals(setOf(latte.id), viewModel.state.value.favorites)
    }

    @Test fun failedInitializationCanBeRetried() = runTest(dispatcher) {
        repository.fail = true
        val viewModel = viewModel()
        runCurrent()
        assertTrue(viewModel.state.value.catalog is CatalogUiState.Error)

        repository.fail = false
        repository.menu.value = listOf(seedProducts.first().record())
        viewModel.reload()
        assertEquals(CatalogUiState.Loading, viewModel.state.value.catalog)
        runCurrent()
        assertTrue(viewModel.state.value.catalog is CatalogUiState.Data)
    }

    private fun viewModel(): BloomViewModel {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val api = BloomApiFactory()
        val pilot = PilotOrderClient(context)
        val factory = viewModelFactory {
            initializer {
                BloomViewModel(context, repository, BloomPreferences(context), pilot, WeatherRepository(api.weather()), VenueRepository(api, pilot))
            }
        }
        return ViewModelProvider.create(models, factory)[BloomViewModel::class]
    }

    private class FakeRepository : BloomStateRepository {
        override val menu = MutableStateFlow<List<DrinkRecord>>(emptyList())
        override val lastSync = 0L
        var fail = false
        override suspend fun initialize(): BloomData {
            if (fail) throw IOException()
            return BloomData()
        }
        override suspend fun save(data: BloomData) = Unit
        override suspend fun setFavorite(id: String, favorite: Boolean) = Unit
        override suspend fun syncCatalog() = 0
        override suspend fun searchCatalog(query: String) = emptyList<Product>()
    }
}

package kg.coffeebloom.app.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kg.coffeebloom.app.BloomDatabase
import kg.coffeebloom.app.PilotOrderClient
import kg.coffeebloom.app.data.*
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object AppModule {
    @Provides @Singleton
    fun database(@ApplicationContext context: Context) = BloomDatabase.open(context)

    @Provides @Singleton
    fun pilot(@ApplicationContext context: Context, factory: BloomApiFactory) = PilotOrderClient(context, factory)

    @Provides @Singleton
    fun preferences(@ApplicationContext context: Context) = BloomPreferences(context)

    @Provides @Singleton
    fun factory() = BloomApiFactory()

    @Provides @Singleton
    fun weather(factory: BloomApiFactory) = WeatherRepository(factory.weather())

    @Provides @Singleton
    fun venues(factory: BloomApiFactory, pilot: PilotOrderClient) = VenueRepository(factory, pilot)

    @Provides @Singleton
    fun repository(
        @ApplicationContext context: Context, database: BloomDatabase,
        pilot: PilotOrderClient, factory: BloomApiFactory
    ) = BloomRepository(context, database, client = pilot, apiFactory = factory)

    @Provides
    fun stateRepository(repository: BloomRepository): BloomStateRepository = repository
}

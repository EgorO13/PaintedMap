package com.paintedmap.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import com.paintedmap.core.model.SettingsRepository
import com.paintedmap.data.local.AppDatabase
import com.paintedmap.data.local.MIGRATION_1_2
import com.paintedmap.data.local.UserDao
import com.paintedmap.data.remote.mock.LocalMockServer
import com.paintedmap.data.remote.network.NowTokenProvider
import com.paintedmap.data.remote.network.TokenProvider
import com.paintedmap.data.remote.network.createHttpClient
import com.paintedmap.data.repository.UserRepo
import com.paintedmap.domain.repository.UserRepository
import com.paintedmap.feature.settings.data.SettingsRepo
import com.paintedmap.feature.settings.data.settingsRepo
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.ktor.client.HttpClient
import io.ktor.http.Url
import kotlinx.coroutines.runBlocking
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryBindingsModule {

    @Binds
    @Singleton
    abstract fun bindUserRepository(impl: UserRepo): UserRepository

    @Binds
    @Singleton
    abstract fun bindSettingsRepository(impl: SettingsRepo): SettingsRepository
}

@Module
@InstallIn(SingletonComponent::class)
object AppProvidersModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, "painted_map.db")
            .addMigrations(MIGRATION_1_2)
            .build()

    @Provides
    fun provideUserDao(database: AppDatabase): UserDao = database.userDao()

    @Provides
    @Singleton
    fun providePreferencesDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        context.settingsRepo

    @Provides
    @Singleton
    fun provideTokenProvider(): TokenProvider = NowTokenProvider("token")

    @Provides
    @Singleton
    fun provideMockServer(): LocalMockServer = LocalMockServer()

    @Provides
    @Singleton
    @Named("baseUrl")
    fun provideBaseUrl(mockServer: LocalMockServer): Url = runBlocking {
        mockServer.startAndGetUrl()
    }

    @Provides
    @Singleton
    fun provideHttpClient(
        @Named("baseUrl") baseUrl: Url,
        tokenProvider: TokenProvider
    ): HttpClient = createHttpClient(baseUrl = baseUrl, tokens = tokenProvider)
}
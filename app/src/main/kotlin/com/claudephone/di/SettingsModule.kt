package com.claudephone.di

import com.claudephone.data.local.datastore.SettingsDataStore
import com.claudephone.data.repository.ApiConfigRepositoryImpl
import com.claudephone.data.repository.SettingsRepositoryImpl
import com.claudephone.domain.repository.ApiConfigRepository
import com.claudephone.domain.repository.SettingsRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class SettingsModule {

    @Binds
    @Singleton
    abstract fun bindApiConfigRepository(impl: ApiConfigRepositoryImpl): ApiConfigRepository

    @Binds
    @Singleton
    abstract fun bindSettingsRepository(impl: SettingsRepositoryImpl): SettingsRepository
}

package com.claudephone.di

import com.claudephone.core.constants.ApiConstants
import com.claudephone.data.local.datastore.SettingsDataStore
import com.claudephone.data.remote.api.ClaudeApiService
import com.claudephone.data.remote.api.interceptor.AuthInterceptor
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideLoggingInterceptor(): HttpLoggingInterceptor =
        HttpLoggingInterceptor { message ->
            // Redact API key from logs
            val safe = message.replace(Regex("(x-api-key:\\s*)([^\\n]+)"), "$1***REDACTED***")
            timber.log.Timber.tag("OkHttp").d(safe)
        }.apply { level = HttpLoggingInterceptor.Level.BASIC }

    @Provides
    @Singleton
    fun provideAuthInterceptor(settingsDataStore: SettingsDataStore): AuthInterceptor {
        return AuthInterceptor(
            apiKeyProvider = {
                runBlocking { settingsDataStore.getApiConfig().first().apiKey }
            },
            betaFlagsProvider = { emptyList() }
        )
    }

    @Provides
    @Singleton
    @Named("regular")
    fun provideHttpClient(
        authInterceptor: AuthInterceptor,
        loggingInterceptor: HttpLoggingInterceptor
    ): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(authInterceptor)
        .addInterceptor(loggingInterceptor)
        .connectTimeout(ApiConstants.HTTP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .readTimeout(ApiConstants.HTTP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .writeTimeout(ApiConstants.HTTP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .build()

    @Provides
    @Singleton
    @Named("sse")
    fun provideSseHttpClient(
        authInterceptor: AuthInterceptor,
        loggingInterceptor: HttpLoggingInterceptor
    ): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(authInterceptor)
        .addInterceptor(loggingInterceptor)
        .connectTimeout(ApiConstants.HTTP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .readTimeout(ApiConstants.SSE_READ_TIMEOUT_MS, TimeUnit.MILLISECONDS)  // 0 = no timeout
        .writeTimeout(ApiConstants.HTTP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .build()

    @Provides
    @Singleton
    @Named("localResearch")
    fun provideLocalResearchHttpClient(
        loggingInterceptor: HttpLoggingInterceptor
    ): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(loggingInterceptor)
        .connectTimeout(ApiConstants.HTTP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .readTimeout(ApiConstants.HTTP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .writeTimeout(ApiConstants.HTTP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .build()

    @Provides
    @Singleton
    fun provideClaudeApiService(
        @Named("regular") httpClient: OkHttpClient,
        @Named("sse") sseClient: OkHttpClient,
        settingsDataStore: SettingsDataStore
    ): ClaudeApiService = ClaudeApiService(
        httpClient = httpClient,
        sseClient = sseClient,
        baseUrlProvider = {
            runBlocking { settingsDataStore.getApiConfig().first().baseUrl }
        }
    )
}

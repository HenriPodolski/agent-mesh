package com.webjected.agentmesh.di

import android.content.Context
import com.webjected.agentmesh.R
import com.webjected.agentmesh.data.local.db.LocalModelDao
import com.webjected.agentmesh.data.local.llm.DeviceMemoryMonitor
import com.webjected.agentmesh.data.local.llm.LiteRtLmClient
import com.webjected.agentmesh.data.local.llm.LocalModelManager
import com.webjected.agentmesh.data.local.security.KeyVault
import com.webjected.agentmesh.data.network.HttpsEnforcementInterceptor
import com.webjected.agentmesh.data.network.LocalNetworkAccess
import com.webjected.agentmesh.data.network.LocalNetworkPermissionInterceptor
import com.webjected.agentmesh.data.network.NetworkMonitor
import com.webjected.agentmesh.data.network.RedirectGuardInterceptor
import com.webjected.agentmesh.data.remote.auth.OpenRouterOAuthManager
import com.webjected.agentmesh.data.remote.llm.AnthropicLlmClient
import com.webjected.agentmesh.data.remote.llm.EndpointAutoDetector
import com.webjected.agentmesh.data.remote.llm.ImageGenerationClient
import com.webjected.agentmesh.data.remote.llm.OpenAiCompatibleLlmClient
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkAndLlmModule {

    @Provides
    @Singleton
    fun provideOkHttpClient(@ApplicationContext context: Context): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(HttpsEnforcementInterceptor())
        .addInterceptor(LocalNetworkPermissionInterceptor { LocalNetworkAccess.isGranted(context) })
        // Application interceptors only see the first URL, so both rules are also applied to each redirect hop.
        .addNetworkInterceptor(HttpsEnforcementInterceptor())
        .addNetworkInterceptor(
            RedirectGuardInterceptor { host -> context.getString(R.string.network_redirect_blocked, host) },
        )
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS) // Required for long-lived SSE streams
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    @Provides
    @Singleton
    fun provideNetworkMonitor(@ApplicationContext context: Context): NetworkMonitor =
        NetworkMonitor(context)

    @Provides
    @Singleton
    fun provideAnthropicClient(okHttpClient: OkHttpClient, json: Json): AnthropicLlmClient =
        AnthropicLlmClient(okHttpClient, json)

    @Provides
    @Singleton
    fun provideOpenAiClient(okHttpClient: OkHttpClient, json: Json): OpenAiCompatibleLlmClient =
        OpenAiCompatibleLlmClient(okHttpClient, json)

    @Provides
    @Singleton
    fun provideEndpointAutoDetector(
        openAiClient: OpenAiCompatibleLlmClient,
        anthropicClient: AnthropicLlmClient,
    ): EndpointAutoDetector = EndpointAutoDetector(openAiClient, anthropicClient)

    @Provides
    @Singleton
    fun provideOpenRouterOAuthManager(
        okHttpClient: OkHttpClient,
        json: Json,
        keyVault: KeyVault,
    ): OpenRouterOAuthManager = OpenRouterOAuthManager(okHttpClient, json, keyVault)

    @Provides
    @Singleton
    fun provideImageGenerationClient(
        okHttpClient: OkHttpClient,
        json: Json,
    ): ImageGenerationClient = ImageGenerationClient(okHttpClient, json)

    @Provides
    @Singleton
    fun provideDeviceMemoryMonitor(@ApplicationContext context: Context): DeviceMemoryMonitor =
        DeviceMemoryMonitor(context)

    @Provides
    @Singleton
    fun provideLiteRtLmClient(
        @ApplicationContext context: Context,
        memoryMonitor: DeviceMemoryMonitor,
    ): LiteRtLmClient = LiteRtLmClient(context, memoryMonitor)

    @Provides
    @Singleton
    fun provideLocalModelManager(
        @ApplicationContext context: Context,
        localModelDao: LocalModelDao,
        liteRtLmClient: LiteRtLmClient,
        okHttpClient: OkHttpClient,
    ): LocalModelManager = LocalModelManager(context, localModelDao, liteRtLmClient, okHttpClient)
}

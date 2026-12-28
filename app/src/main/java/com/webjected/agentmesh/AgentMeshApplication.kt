package com.webjected.agentmesh

import android.app.Application
import android.content.ComponentCallbacks2
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.webjected.agentmesh.data.local.llm.LiteRtLmClient
import com.webjected.agentmesh.data.text.AppText
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class AgentMeshApplication : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var liteRtLmClient: LiteRtLmClient

    override fun onCreate() {
        // Before super: Hilt creates singletons there that already need texts.
        AppText.install(this)
        super.onCreate()
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            liteRtLmClient.releaseEngineAsync()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        liteRtLmClient.releaseEngineAsync()
    }
}

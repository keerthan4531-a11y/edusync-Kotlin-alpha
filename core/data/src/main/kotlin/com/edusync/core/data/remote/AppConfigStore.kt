package com.edusync.core.data.remote

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AppControlConfig(
    val maintenanceMode: Boolean = false,
    val maintenanceMessage: String = "",
    val allowStudentRegistration: Boolean = true,
    val globalAnnouncement: String = "",
    val stage2Enabled: Boolean = true,
    val stage3Enabled: Boolean = true,
    val stage4Enabled: Boolean = true
)

object AppConfigStore {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _config = MutableStateFlow(AppControlConfig())
    val config: StateFlow<AppControlConfig> = _config.asStateFlow()

    fun refreshAsync() {
        scope.launch {
            refreshNow()
        }
    }

    suspend fun refreshNow(): AppControlConfig? {
        val fetched = EduSyncApiClient.fetchAppConfig().getOrNull() ?: return null
        _config.value = fetched
        return fetched
    }
}

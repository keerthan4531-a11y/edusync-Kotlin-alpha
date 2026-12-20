package com.edusync.mobile

import android.app.Application
import android.content.ComponentCallbacks2
import com.edusync.core.ai.AiConfig
import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.ai.MultiTierAiGateway
import com.edusync.core.data.remote.AiAdminRemoteApi
import com.edusync.core.data.AiAdminRepository
import com.edusync.core.data.ClassroomRepository
import com.edusync.core.data.FacultyRepository
import com.edusync.core.data.HodRepository
import com.edusync.core.data.MailAndNotifRepository
import com.edusync.core.data.SessionRepository
import com.edusync.core.data.Stage1Repository
import com.edusync.core.data.Stage2Repository
import com.edusync.core.data.Stage3Repository
import com.edusync.core.data.Stage4Repository
import com.edusync.core.data.StudentRepository
import com.edusync.core.data.remote.AppConfigStore
import com.edusync.core.data.remote.AuthTokens
import com.edusync.core.data.remote.E2eeCrypto
import com.edusync.core.data.remote.E2eeKeyPair
import com.edusync.core.data.remote.EduSyncApiClient
import com.edusync.core.data.remote.EduSyncWsClient
import com.edusync.core.designsystem.ThemeManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import com.edusync.core.designsystem.UIengine.AdaptiveUiEngine
import com.edusync.core.designsystem.UIengine.AppCacheCleaner

class EduSyncApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AdaptiveUiEngine.init(this)
        AppCacheCleaner.trimForTier(AdaptiveUiEngine.getActiveTier(this))
        AppCacheCleaner.pruneDiskCachesAsync(this)
        ThemeManager.applySavedTheme(this)
        AiServiceLocator.gateway = MultiTierAiGateway()
        // Attach auth tokens BEFORE the session store so a cached US session can be restored
        // synchronously on cold start (instant routing to the signed-in page, even offline).
        attachAuthTokens()
        bindStore("edusync_ai_admin_store", AiAdminRepository::attachStore)
        bindStore("edusync_faculty_store", FacultyRepository::attachStore)
        bindStore("edusync_hod_store", HodRepository::attachStore)
        bindStore("edusync_session_store", SessionRepository::attachStore)
        bindStore("edusync_student_store", StudentRepository::attachStore)
        bindStore("edusync_classroom_store", ClassroomRepository::attachStore)
        bindStore("edusync_mail_store", MailAndNotifRepository::attachStore)
        bindStore("edusync_stage1_store", Stage1Repository::attachStore)
        bindStore("edusync_stage2_store", Stage2Repository::attachStore)
        bindStore("edusync_stage3_store", Stage3Repository::attachStore)
        bindStore("edusync_stage4_store", Stage4Repository::attachStore)

        attachE2eeKeys()
        LiveSyncCoordinator.init(this)
        AppConfigStore.refreshAsync()
        // Clear static prototype mock data at app startup so only real backend data is shown
        StudentRepository.clearMockDataForLiveSession()
        ClassroomRepository.clearMockDataForLiveSession()
        MailAndNotifRepository.clearMockDataForLiveSession()
        Stage3Repository.clearMockDataForLiveSession()
        Stage4Repository.clearMockDataForLiveSession()
        FacultyRepository.clearMockDataForLiveSession()
        HodRepository.clearMockDataForLiveSession()
        val liveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        AiConfig.onTelemetryAttempt = { featureKey, tierName, providerLabel, modelId, latencyMs, success, errorCode ->
            if (EduSyncApiClient.hasToken()) {
                liveScope.launch {
                    AiAdminRemoteApi.reportTelemetry(
                        featureKey = featureKey,
                        tierUsed = tierName,
                        provider = providerLabel,
                        modelId = modelId,
                        latencyMs = latencyMs,
                        success = success,
                        errorCode = errorCode
                    )
                }
            }
        }
        liveScope.launch {
            SessionRepository.restoreRemoteSessionIfPresent()
            if (EduSyncApiClient.hasToken()) {
                ClassroomRepository.clearMockDataForLiveSession()
                MailAndNotifRepository.clearMockDataForLiveSession()
                E2eeCrypto.publicKeyBase64()?.let { EduSyncApiClient.registerPublicKey(it) }
                AiAdminRemoteApi.fetchClientBundle().onSuccess { bundle ->
                    AiConfig.maxPromptChars = bundle.maxPromptChars
                    AiConfig.updateGuardrails(
                        AiConfig.guardrails.copy(blockUnsafePrompts = bundle.blockPii)
                    )
                }
                StudentRepository.syncFromBackend()
                ClassroomRepository.syncFromBackend()
                MailAndNotifRepository.syncFromBackend()
                Stage1Repository.syncFromBackend()
                Stage2Repository.syncFromBackend()
                Stage3Repository.syncFromBackend()
                Stage4Repository.syncFromBackend()
                FacultyRepository.syncFromBackend()
                HodRepository.syncFromBackend()
                LiveSyncCoordinator.startIfAuthenticated()
            }
        }
    }

    private fun attachE2eeKeys() {
        val userKey = SessionRepository.session.value?.id?.takeIf { it.isNotBlank() } ?: "default"
        attachE2eeKeysForUser(this, userKey)
    }

    companion object {
        /**
         * Stores ECDH keypairs per user ID so testing/switching multiple accounts on the same
         * device never overwrites another user's E2EE private key.
         */
        fun attachE2eeKeysForUser(context: android.content.Context, userKey: String) {
            val prefs = context.getSharedPreferences("edusync_e2ee_keys", MODE_PRIVATE)
            val safeKey = userKey.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "default" }
            E2eeCrypto.attachOrGenerateKeys(
                load = {
                    val pub = prefs.getString("pub_$safeKey", "").orEmpty()
                    val priv = prefs.getString("priv_$safeKey", "").orEmpty()
                    if (pub.isNotBlank() && priv.isNotBlank()) E2eeKeyPair(pub, priv) else null
                },
                save = { pair ->
                    prefs.edit()
                        .putString("pub_$safeKey", pair.publicKeyB64)
                        .putString("priv_$safeKey", pair.privateKeyB64)
                        .apply()
                }
            )
        }
    }

    private fun attachAuthTokens() {
        val prefs = getSharedPreferences("edusync_auth_tokens", MODE_PRIVATE)
        val access = prefs.getString("access_token", "").orEmpty()
        val refresh = prefs.getString("refresh_token", "").orEmpty()
        val initial = if (access.isNotBlank()) AuthTokens(access, refresh) else null
        EduSyncApiClient.attachTokenCallbacks(initial) { tokens ->
            if (tokens == null) {
                prefs.edit().clear().apply()
            } else {
                prefs.edit()
                    .putString("access_token", tokens.accessToken)
                    .putString("refresh_token", tokens.refreshToken)
                    .apply()
            }
        }
    }

    private fun bindStore(
        prefsName: String,
        attach: (load: () -> String?, save: (String) -> Unit) -> Unit
    ) {
        val prefs = getSharedPreferences(prefsName, MODE_PRIVATE)
        attach(
            { prefs.getString("snapshot", null) },
            { snapshot -> prefs.edit().putString("snapshot", snapshot).apply() }
        )
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        AppCacheCleaner.trimMemory(this, level)
    }

    override fun onLowMemory() {
        super.onLowMemory()
        @Suppress("DEPRECATION")
        AppCacheCleaner.trimMemory(this, ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
    }
}

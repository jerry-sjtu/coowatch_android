package com.coowatch.push.wear

import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.coowatch.push.wear.push.WearDataListenerService
import com.coowatch.push.wear.ui.CoowatchWearTheme
import com.coowatch.push.wear.ui.WearPushScreen
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val app: CoowatchWearApp
        get() = application as CoowatchWearApp

    private val pushPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        syncPermissionsAndRefresh()
    }

    private val setActivePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        syncPermissionsAndRefresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            val state by app.pushController.uiState.collectAsStateWithLifecycle()
            CoowatchWearTheme {
                WearPushScreen(
                    state = state,
                    onRefresh = { refreshAndSyncToPhone() },
                    onSetActive = { slotId -> setActiveAndSyncToPhone(slotId) },
                    onRemoveSlot = { slotId -> removeSlotAndSyncToPhone(slotId) },
                    onRequestPushPermission = {
                        pushPermissionLauncher.launch(PERMISSION_PUSH_WATCH_FACES)
                    },
                    onRequestSetActivePermission = {
                        setActivePermissionLauncher.launch(PERMISSION_SET_PUSHED_WATCH_FACE_AS_ACTIVE)
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        syncPermissionsAndRefresh()
    }

    private fun syncPermissionsAndRefresh() {
        val hasPush = hasPermission(PERMISSION_PUSH_WATCH_FACES)
        val hasSetActive = hasPermission(PERMISSION_SET_PUSHED_WATCH_FACE_AS_ACTIVE)
        app.pushController.updatePermissionState(
            hasPushPermission = hasPush,
            hasSetActivePermission = hasSetActive,
        )
        if (hasPush) {
            refreshAndSyncToPhone()
        }
    }

    private fun refreshAndSyncToPhone() {
        lifecycleScope.launch {
            val slots = app.pushController.refreshState()
            WearDataListenerService.publishSlotsSnapshot(applicationContext, slots)
        }
    }

    private fun setActiveAndSyncToPhone(slotId: String) {
        lifecycleScope.launch {
            val slots = app.pushController.setActive(slotId)
            WearDataListenerService.publishSlotsSnapshot(applicationContext, slots)
        }
    }

    private fun removeSlotAndSyncToPhone(slotId: String) {
        lifecycleScope.launch {
            val slots = app.pushController.removeSlot(slotId)
            WearDataListenerService.publishSlotsSnapshot(applicationContext, slots)
        }
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    companion object {
        const val PERMISSION_PUSH_WATCH_FACES = "com.google.wear.permission.PUSH_WATCH_FACES"
        const val PERMISSION_SET_PUSHED_WATCH_FACE_AS_ACTIVE =
            "com.google.wear.permission.SET_PUSHED_WATCH_FACE_AS_ACTIVE"
    }
}

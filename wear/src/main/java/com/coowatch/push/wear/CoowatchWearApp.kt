package com.coowatch.push.wear

import android.app.Application
import com.coowatch.push.core.protocol.WatchFaceSyncProtocol
import com.coowatch.push.wear.push.AndroidWatchFacePushClient
import com.coowatch.push.wear.push.PushApkValidator
import com.coowatch.push.wear.push.SharedPrefsSlotMetadataStore
import com.coowatch.push.wear.push.WatchFacePushController

class CoowatchWearApp : Application() {

    lateinit var apkValidator: PushApkValidator
        private set

    lateinit var pushController: WatchFacePushController
        private set

    override fun onCreate() {
        super.onCreate()
        apkValidator = PushApkValidator(
            tempRootDir = cacheDir,
            requiredPackagePrefix = WatchFaceSyncProtocol.WATCH_FACE_PACKAGE_PREFIX,
        )
        // Remove any temp APKs orphaned by an earlier crash or process kill.
        apkValidator.cleanupStaleTempFiles()

        pushController = WatchFacePushController(
            client = AndroidWatchFacePushClient(applicationContext),
            validator = apkValidator,
            metadataStore = SharedPrefsSlotMetadataStore(applicationContext),
            maxSlots = WatchFaceSyncProtocol.MAX_PUSH_SLOTS,
        )
    }
}

package com.coowatch.push.mobile

import android.app.Application
import com.coowatch.push.core.api.CoowatchApiClient
import com.coowatch.push.mobile.billing.PlayBillingManager
import com.coowatch.push.mobile.data.AiCustomRepository
import com.coowatch.push.mobile.data.AuthRepository
import com.coowatch.push.mobile.data.BillingRepository
import com.coowatch.push.mobile.data.CatalogRepository
import com.coowatch.push.mobile.data.FavoritesStore
import com.coowatch.push.mobile.data.SecureTokenStore
import com.coowatch.push.mobile.data.WatchPushBridge
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import java.util.concurrent.TimeUnit

/**
 * Application subclass wiring Coowatch Mobile's manual DI container.
 * Keeps dependencies lightweight with no codegen/annotation-processing overhead.
 */
class CoowatchMobileApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    override fun onTerminate() {
        if (::container.isInitialized) {
            container.watchPushBridge.stopListening()
            container.playBillingManager.close()
        }
        super.onTerminate()
    }
}

class AppContainer(app: Application) {

    val tokenStore: SecureTokenStore = SecureTokenStore(app)

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .apply {
            if (BuildConfig.DEBUG) {
                addInterceptor(
                    HttpLoggingInterceptor().apply {
                        level = HttpLoggingInterceptor.Level.BASIC
                        redactHeader("Authorization")
                    },
                )
            }
        }
        .build()

    val apiClient: CoowatchApiClient = CoowatchApiClient(
        baseUrl = BuildConfig.API_BASE_URL,
        tokenStore = tokenStore,
        httpClient = okHttpClient,
    )

    val authRepository: AuthRepository = AuthRepository(
        context = app,
        apiClient = apiClient,
        tokenStore = tokenStore,
        googleWebClientId = BuildConfig.GOOGLE_WEB_CLIENT_ID,
        enableDemoLogin = BuildConfig.ENABLE_DEMO_LOGIN,
    )

    val catalogRepository: CatalogRepository = CatalogRepository(apiClient)

    val favoritesStore: FavoritesStore = FavoritesStore(app)

    val playBillingManager: PlayBillingManager = PlayBillingManager(app)

    val billingRepository: BillingRepository = BillingRepository(
        apiClient = apiClient,
        billingManager = playBillingManager,
        authRepository = authRepository,
    )

    val aiCustomRepository: AiCustomRepository = AiCustomRepository(
        apiClient = apiClient,
        catalogRepository = catalogRepository,
    )

    val watchPushBridge: WatchPushBridge = WatchPushBridge(app)
}

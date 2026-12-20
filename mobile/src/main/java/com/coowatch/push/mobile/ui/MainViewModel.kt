package com.coowatch.push.mobile.ui

import android.app.Activity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.coowatch.push.core.model.AiPushJob
import com.coowatch.push.core.model.AiPushQuota
import com.coowatch.push.core.model.AiThemePreset
import com.coowatch.push.core.model.BillingProduct
import com.coowatch.push.core.model.CatalogDetailResponse
import com.coowatch.push.core.model.CatalogItem
import com.coowatch.push.core.model.CoowatchApiException
import com.coowatch.push.core.model.Entitlements
import com.coowatch.push.core.model.WatchFaceCategory
import com.coowatch.push.core.protocol.PushSource
import com.coowatch.push.core.protocol.PushStatusState
import com.coowatch.push.core.protocol.WatchFacePushStatusPayload
import com.coowatch.push.core.protocol.WatchFaceSlotsPayload
import com.coowatch.push.mobile.AppContainer
import com.coowatch.push.mobile.BuildConfig
import com.coowatch.push.mobile.billing.PlayBillingEvent
import com.coowatch.push.mobile.data.AiCustomRepository
import com.coowatch.push.mobile.data.AuthRepository
import com.coowatch.push.mobile.data.BillingRepository
import com.coowatch.push.mobile.data.CatalogRepository
import com.coowatch.push.mobile.data.ConnectedWatchInfo
import com.coowatch.push.mobile.data.FavoriteSource
import com.coowatch.push.mobile.data.FavoriteWatchFace
import com.coowatch.push.mobile.data.FavoritesStore
import com.coowatch.push.mobile.data.WatchPushBridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Pure push phase representation used by [MainUiState] and unit-tested independently.
 */
enum class PushPhase {
    IDLE,
    DOWNLOADING,
    VERIFYING,
    TRANSFERRING,
    PUSHING_ON_WATCH,
    INSTALLED,
    FAILED;

    val isBusy: Boolean
        get() = this == DOWNLOADING || this == VERIFYING || this == TRANSFERRING || this == PUSHING_ON_WATCH
}

/**
 * Pure reducer mapping watch-side [PushStatusState] updates into the mobile [PushPhase] state machine.
 */
object PushStateMachine {
    fun fromWatchStatus(currentPhase: PushPhase, watchStatus: PushStatusState): PushPhase {
        return when (watchStatus) {
            PushStatusState.IDLE -> if (currentPhase == PushPhase.DOWNLOADING || currentPhase == PushPhase.VERIFYING) {
                currentPhase
            } else {
                PushPhase.IDLE
            }
            PushStatusState.RECEIVING -> PushPhase.TRANSFERRING
            PushStatusState.VALIDATING -> PushPhase.VERIFYING
            PushStatusState.PUSHING -> PushPhase.PUSHING_ON_WATCH
            PushStatusState.INSTALLED -> PushPhase.INSTALLED
            PushStatusState.FAILED -> PushPhase.FAILED
        }
    }

    fun isSlotOverwrite(slots: WatchFaceSlotsPayload, targetPackageName: String?): Boolean {
        if (slots.slotUsed <= 0) return false
        val activePkg = slots.activePackageName
        return activePkg == null || activePkg != targetPackageName
    }
}

/**
 * Complete UI state snapshot for the Coowatch Mobile Compose screens.
 */
data class MainUiState(
    // Auth & Member
    val isAuthenticated: Boolean = false,
    val authLoading: Boolean = false,
    val authError: String? = null,
    val enableDemoLogin: Boolean = BuildConfig.ENABLE_DEMO_LOGIN,
    val userId: String? = null,
    val displayName: String? = null,
    val entitlements: Entitlements = Entitlements(),

    // Catalog Browse / Search
    val catalogItems: List<CatalogItem> = emptyList(),
    val catalogLoading: Boolean = false,
    val catalogLoadingMore: Boolean = false,
    val catalogQuery: String = "",
    val selectedCategory: WatchFaceCategory = WatchFaceCategory.ALL,
    val catalogNextCursor: String? = null,
    val catalogError: String? = null,

    // Detail Sheet / Screen
    val selectedDetail: CatalogDetailResponse? = null,
    val detailLoading: Boolean = false,
    val detailError: String? = null,
    val ambientPreviewEnabled: Boolean = false,

    // Watch Connection & 1-Slot Push State
    val connectedWatch: ConnectedWatchInfo = ConnectedWatchInfo(),
    val slotsState: WatchFaceSlotsPayload = WatchFaceSlotsPayload(slotUsed = 0),
    val pushStatus: WatchFacePushStatusPayload = WatchFacePushStatusPayload(status = PushStatusState.IDLE),
    val pushPhase: PushPhase = PushPhase.IDLE,
    val pushTargetName: String? = null,
    val pushError: String? = null,

    // Favorites ("My Watch Faces" 1-slot workaround)
    val favorites: List<FavoriteWatchFace> = emptyList(),

    // AI Custom Watch Face Studio
    val aiPrompt: String = "",
    val aiTheme: AiThemePreset = AiThemePreset.TIDE,
    val aiIncludeComplications: Boolean = false,
    val aiCurrentJob: AiPushJob? = null,
    val aiRecentJobs: List<AiPushJob> = emptyList(),
    val aiGenerating: Boolean = false,
    val aiError: String? = null,

    // Billing / Subscriptions
    val billingProducts: List<BillingProduct> = emptyList(),
    val billingLoading: Boolean = false,
    val billingError: String? = null,

    // Transient Feedback
    val snackbarMessage: String? = null,
) {
    val isPushBusy: Boolean get() = pushPhase.isBusy

    val aiQuota: AiPushQuota get() = entitlements.aiPushQuota

    val activeFavorite: FavoriteWatchFace? get() = favorites.firstOrNull { it.isActiveOnWatch }

    fun isFavoriteListing(listingId: String): Boolean =
        favorites.any { it.id == FavoritesStore.catalogFavoriteId(listingId) }

    fun isFavoriteAiJob(jobId: String): Boolean =
        favorites.any { it.id == FavoritesStore.aiCustomFavoriteId(jobId) }

    fun canAccessCatalogItem(item: CatalogItem): Boolean =
        BillingRepository.canAccessCatalogItem(
            entitlements = entitlements,
            listingId = item.id,
            isFree = item.isFree,
            productId = item.productId,
            serverEntitledFlag = item.entitled,
        )
}

/**
 * Single ViewModel powering all `:mobile` screens (`AuthScreen`, `CatalogScreen`,
 * `DetailScreen`, `FavoritesScreen`, `AiStudioScreen`, `AccountBillingScreen`).
 */
class MainViewModel(
    private val authRepository: AuthRepository,
    private val catalogRepository: CatalogRepository,
    private val favoritesStore: FavoritesStore,
    private val billingRepository: BillingRepository,
    private val aiCustomRepository: AiCustomRepository,
    private val watchPushBridge: WatchPushBridge,
) : ViewModel() {

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var aiPollJob: Job? = null
    private var pendingPushFavoriteId: String? = null

    init {
        watchPushBridge.startListening()
        observeRepositories()
        viewModelScope.launch {
            watchPushBridge.refreshConnectedWatch()
            watchPushBridge.syncCachedState()
            if (authRepository.authState.value.isAuthenticated) {
                onAuthenticatedBootstrap()
            }
        }
    }

    private fun observeRepositories() {
        viewModelScope.launch {
            authRepository.authState.collect { auth ->
                _uiState.update { state ->
                    state.copy(
                        isAuthenticated = auth.isAuthenticated,
                        userId = auth.userId,
                        displayName = auth.displayName,
                        entitlements = auth.entitlements,
                    )
                }
            }
        }
        viewModelScope.launch {
            favoritesStore.items.collect { list ->
                _uiState.update { it.copy(favorites = list) }
            }
        }
        viewModelScope.launch {
            watchPushBridge.connectedWatch.collect { watch ->
                _uiState.update { it.copy(connectedWatch = watch) }
            }
        }
        viewModelScope.launch {
            watchPushBridge.slotsState.collect { slots ->
                _uiState.update { it.copy(slotsState = slots) }
                slots.activePackageName?.let { pkg ->
                    favoritesStore.markActive(
                        favoriteId = null,
                        packageName = pkg,
                        pushedAtEpochMs = if (slots.updatedAtEpochMs > 0L) slots.updatedAtEpochMs else System.currentTimeMillis(),
                    )
                }
            }
        }
        viewModelScope.launch {
            watchPushBridge.pushStatus.collect { status ->
                _uiState.update { state ->
                    val nextPhase = PushStateMachine.fromWatchStatus(state.pushPhase, status.status)
                    val errMsg = if (status.status == PushStatusState.FAILED) {
                        status.errorMessage ?: "Push failed on watch."
                    } else {
                        null
                    }
                    state.copy(
                        pushStatus = status,
                        pushPhase = nextPhase,
                        pushError = errMsg,
                    )
                }
                if (status.status == PushStatusState.INSTALLED) {
                    val targetFavId = pendingPushFavoriteId
                    pendingPushFavoriteId = null
                    favoritesStore.markActive(
                        favoriteId = targetFavId,
                        packageName = status.packageName,
                        pushedAtEpochMs = if (status.updatedAtEpochMs > 0L) status.updatedAtEpochMs else System.currentTimeMillis(),
                    )
                    _uiState.update {
                        it.copy(snackbarMessage = "${status.displayName ?: "Watch face"} installed on watch!")
                    }
                } else if (status.status == PushStatusState.FAILED) {
                    pendingPushFavoriteId = null
                }
            }
        }
        viewModelScope.launch {
            billingRepository.billingEvents.collect { event ->
                when (event) {
                    is PlayBillingEvent.PurchasesReceived -> {
                        event.purchases.forEach { purchase ->
                            billingRepository.verifyAndAcknowledge(purchase)
                                .onSuccess {
                                    _uiState.update {
                                        it.copy(
                                            billingError = null,
                                            snackbarMessage = "Purchase verified and unlocked!",
                                        )
                                    }
                                    refreshCatalog()
                                }
                                .onFailure { err ->
                                    _uiState.update {
                                        it.copy(billingError = err.readableMessage())
                                    }
                                }
                        }
                    }

                    PlayBillingEvent.UserCanceled -> {
                        _uiState.update { it.copy(snackbarMessage = "Purchase canceled.") }
                    }

                    is PlayBillingEvent.Error -> {
                        _uiState.update { it.copy(billingError = event.message) }
                    }
                }
            }
        }
    }

    private suspend fun onAuthenticatedBootstrap() {
        authRepository.refreshMe()
        refreshCatalog()
        loadBillingProducts()
        refreshAiJobs()
    }

    // --- Auth Actions ---

    fun signInWithGoogle(activity: Activity) {
        viewModelScope.launch {
            _uiState.update { it.copy(authLoading = true, authError = null) }
            authRepository.signInWithGoogle(activity)
                .onSuccess {
                    _uiState.update { it.copy(authLoading = false, authError = null) }
                    onAuthenticatedBootstrap()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(authLoading = false, authError = err.readableMessage())
                    }
                }
        }
    }

    fun signInDemo() {
        viewModelScope.launch {
            _uiState.update { it.copy(authLoading = true, authError = null) }
            authRepository.signInDemo()
                .onSuccess {
                    _uiState.update { it.copy(authLoading = false, authError = null) }
                    onAuthenticatedBootstrap()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(authLoading = false, authError = err.readableMessage())
                    }
                }
        }
    }

    fun signOut() {
        aiPollJob?.cancel()
        aiPollJob = null
        viewModelScope.launch {
            authRepository.logout()
            _uiState.update {
                MainUiState(
                    connectedWatch = it.connectedWatch,
                    slotsState = it.slotsState,
                    favorites = it.favorites,
                    enableDemoLogin = BuildConfig.ENABLE_DEMO_LOGIN,
                )
            }
        }
    }

    fun clearAuthError() {
        _uiState.update { it.copy(authError = null) }
    }

    // --- Catalog Actions ---

    fun updateCatalogQuery(query: String) {
        _uiState.update { it.copy(catalogQuery = query) }
    }

    fun selectCategory(category: WatchFaceCategory) {
        _uiState.update { it.copy(selectedCategory = category) }
        refreshCatalog()
    }

    fun refreshCatalog() {
        val state = _uiState.value
        viewModelScope.launch {
            _uiState.update { it.copy(catalogLoading = true, catalogError = null) }
            catalogRepository.browse(
                query = state.catalogQuery.takeIf { it.isNotBlank() },
                category = state.selectedCategory.queryValue,
            ).onSuccess { page ->
                _uiState.update {
                    it.copy(
                        catalogItems = page.items,
                        catalogNextCursor = page.nextCursor,
                        catalogLoading = false,
                        catalogError = null,
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        catalogLoading = false,
                        catalogError = err.readableMessage(),
                    )
                }
            }
        }
    }

    fun loadMoreCatalog() {
        val state = _uiState.value
        val cursor = state.catalogNextCursor ?: return
        if (state.catalogLoadingMore || state.catalogLoading) return

        viewModelScope.launch {
            _uiState.update { it.copy(catalogLoadingMore = true) }
            catalogRepository.browse(
                query = state.catalogQuery.takeIf { it.isNotBlank() },
                category = state.selectedCategory.queryValue,
                cursor = cursor,
            ).onSuccess { page ->
                _uiState.update { current ->
                    val existingIds = current.catalogItems.mapTo(hashSetOf()) { it.id }
                    val merged = current.catalogItems + page.items.filterNot { it.id in existingIds }
                    current.copy(
                        catalogItems = merged,
                        catalogNextCursor = page.nextCursor,
                        catalogLoadingMore = false,
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        catalogLoadingMore = false,
                        snackbarMessage = err.readableMessage(),
                    )
                }
            }
        }
    }

    fun openCatalogDetail(listingId: String) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    detailLoading = true,
                    detailError = null,
                    ambientPreviewEnabled = false,
                )
            }
            catalogRepository.getDetail(listingId)
                .onSuccess { detail ->
                    _uiState.update {
                        it.copy(
                            selectedDetail = detail,
                            detailLoading = false,
                            detailError = null,
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            detailLoading = false,
                            detailError = err.readableMessage(),
                        )
                    }
                }
        }
    }

    fun closeDetail() {
        _uiState.update {
            it.copy(
                selectedDetail = null,
                detailError = null,
                ambientPreviewEnabled = false,
            )
        }
    }

    fun toggleAmbientPreview(enabled: Boolean) {
        _uiState.update { it.copy(ambientPreviewEnabled = enabled) }
    }

    // --- Watch Push & 1-Slot Favorites Actions ---

    fun refreshConnectedWatch() {
        viewModelScope.launch {
            watchPushBridge.refreshConnectedWatch()
            watchPushBridge.syncCachedState()
        }
    }

    fun toggleFavorite(item: CatalogItem) {
        val favId = FavoritesStore.catalogFavoriteId(item.id)
        if (favoritesStore.contains(favId)) {
            favoritesStore.remove(favId)
            _uiState.update { it.copy(snackbarMessage = "Removed ${item.title} from Favorites.") }
        } else {
            favoritesStore.addOrUpdate(
                FavoriteWatchFace(
                    id = favId,
                    displayName = item.title,
                    designer = item.designerName,
                    previewUrl = item.previewUrl,
                    source = FavoriteSource.CATALOG,
                    listingId = item.id,
                    versionCode = item.versionCode,
                ),
            )
            _uiState.update { it.copy(snackbarMessage = "Saved ${item.title} to Favorites.") }
        }
    }

    fun removeFavorite(favoriteId: String) {
        favoritesStore.remove(favoriteId)
    }

    fun reorderFavorite(fromIndex: Int, toIndex: Int) {
        favoritesStore.reorder(fromIndex, toIndex)
    }

    /**
     * Downloads, SHA-256 verifies, and pushes a catalog watch face to the watch.
     * Automatically saves/updates it in Favorites so the user can switch back later.
     */
    fun pushCatalogWatchFace(item: CatalogItem) {
        if (_uiState.value.isPushBusy) return
        if (!_uiState.value.canAccessCatalogItem(item)) {
            _uiState.update {
                it.copy(snackbarMessage = "Subscribe or purchase ${item.title} to push it to your watch.")
            }
            return
        }

        val favId = FavoritesStore.catalogFavoriteId(item.id)
        pendingPushFavoriteId = favId

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    pushPhase = PushPhase.DOWNLOADING,
                    pushTargetName = item.title,
                    pushError = null,
                )
            }
            catalogRepository.downloadAndVerifyCatalogArtifact(item.id)
                .onSuccess { artifact ->
                    favoritesStore.addOrUpdate(
                        FavoriteWatchFace(
                            id = favId,
                            displayName = item.title,
                            designer = item.designerName,
                            previewUrl = item.previewUrl,
                            source = FavoriteSource.CATALOG,
                            listingId = item.id,
                            packageName = artifact.descriptor.packageName,
                            versionCode = artifact.descriptor.versionCode,
                        ),
                    )
                    _uiState.update { it.copy(pushPhase = PushPhase.TRANSFERRING) }
                    watchPushBridge.sendWatchFacePush(
                        artifact = artifact,
                        displayName = item.title,
                        listingId = item.id,
                        source = PushSource.CATALOG,
                    ).onFailure { err ->
                        pendingPushFavoriteId = null
                        _uiState.update {
                            it.copy(
                                pushPhase = PushPhase.FAILED,
                                pushError = err.readableMessage(),
                            )
                        }
                    }
                }
                .onFailure { err ->
                    pendingPushFavoriteId = null
                    _uiState.update {
                        it.copy(
                            pushPhase = PushPhase.FAILED,
                            pushError = err.readableMessage(),
                        )
                    }
                }
        }
    }

    /**
     * Switches to a saved favorite by downloading a fresh verified descriptor and overwriting
     * the single Watch Face Push slot on the connected Wear OS 6 watch.
     */
    fun switchAndOverwriteFavorite(favorite: FavoriteWatchFace) {
        if (_uiState.value.isPushBusy) return
        pendingPushFavoriteId = favorite.id

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    pushPhase = PushPhase.DOWNLOADING,
                    pushTargetName = favorite.displayName,
                    pushError = null,
                )
            }

            val artifactResult = when (favorite.source) {
                FavoriteSource.CATALOG -> {
                    val listingId = favorite.listingId
                        ?: return@launch failPush("Missing listing ID for favorite watch face.")
                    catalogRepository.downloadAndVerifyCatalogArtifact(listingId)
                }

                FavoriteSource.AI_CUSTOM -> {
                    val jobId = favorite.aiJobId
                        ?: return@launch failPush("Missing AI job ID for favorite watch face.")
                    val jobResult = aiCustomRepository.getJob(jobId)
                    jobResult.fold(
                        onSuccess = { job -> aiCustomRepository.downloadAndVerifyJobArtifact(job) },
                        onFailure = { Result.failure(it) },
                    )
                }
            }

            artifactResult.onSuccess { artifact ->
                val source = if (favorite.source == FavoriteSource.AI_CUSTOM) {
                    PushSource.AI_CUSTOM
                } else {
                    PushSource.CATALOG
                }
                _uiState.update { it.copy(pushPhase = PushPhase.TRANSFERRING) }
                watchPushBridge.sendWatchFacePush(
                    artifact = artifact,
                    displayName = favorite.displayName,
                    listingId = favorite.listingId ?: favorite.aiJobId,
                    source = source,
                ).onFailure { err -> failPush(err.readableMessage()) }
            }.onFailure { err ->
                failPush(err.readableMessage())
            }
        }
    }

    private fun failPush(message: String) {
        pendingPushFavoriteId = null
        _uiState.update {
            it.copy(
                pushPhase = PushPhase.FAILED,
                pushError = message,
            )
        }
    }

    fun clearPushStatus() {
        watchPushBridge.resetStatusToIdle()
        _uiState.update {
            it.copy(
                pushPhase = PushPhase.IDLE,
                pushTargetName = null,
                pushError = null,
            )
        }
    }

    // --- AI Custom Watch Face Studio Actions ---

    fun updateAiPrompt(prompt: String) {
        _uiState.update { it.copy(aiPrompt = prompt, aiError = null) }
    }

    fun selectAiTheme(theme: AiThemePreset) {
        _uiState.update { it.copy(aiTheme = theme) }
    }

    fun toggleAiComplications(enabled: Boolean) {
        _uiState.update { it.copy(aiIncludeComplications = enabled) }
    }

    fun generateAiWatchFace() {
        val state = _uiState.value
        if (state.aiGenerating) return
        if (state.aiPrompt.isBlank()) {
            _uiState.update { it.copy(aiError = "Describe the watch face you want to create.") }
            return
        }
        if (!state.entitlements.canGenerateAiPush() && state.entitlements.aiPushQuota.limit > 0) {
            _uiState.update {
                it.copy(aiError = "Daily AI watch face quota reached. Try again tomorrow.")
            }
            return
        }

        aiPollJob?.cancel()
        aiPollJob = viewModelScope.launch {
            _uiState.update { it.copy(aiGenerating = true, aiError = null) }
            val submitted = aiCustomRepository.submitJob(
                prompt = state.aiPrompt,
                theme = state.aiTheme,
                includeComplications = state.aiIncludeComplications,
            )
            val initialJob = submitted.getOrElse { err ->
                _uiState.update {
                    it.copy(aiGenerating = false, aiError = err.readableMessage())
                }
                return@launch
            }
            authRepository.decrementAiQuotaOptimistic()
            _uiState.update { it.copy(aiCurrentJob = initialJob) }
            pollAiJobInternal(initialJob.id, initialJob)
        }
    }

    fun retryPollAiJob() {
        val jobId = _uiState.value.aiCurrentJob?.id ?: return
        aiPollJob?.cancel()
        aiPollJob = viewModelScope.launch {
            _uiState.update { it.copy(aiGenerating = true, aiError = null) }
            pollAiJobInternal(jobId, null)
        }
    }

    fun cancelAiJob() {
        aiPollJob?.cancel()
        aiPollJob = null
        _uiState.update { it.copy(aiGenerating = false) }
    }

    private suspend fun pollAiJobInternal(jobId: String, initialJob: AiPushJob?) {
        try {
            aiCustomRepository.pollUntilTerminal(
                jobId = jobId,
                initialJob = initialJob,
                onUpdate = { updated ->
                    _uiState.update { state ->
                        val updatedRecent = listOf(updated) + state.aiRecentJobs.filterNot { it.id == updated.id }
                        state.copy(
                            aiCurrentJob = updated,
                            aiRecentJobs = updatedRecent.take(20),
                        )
                    }
                },
            ).onSuccess { readyJob ->
                _uiState.update {
                    it.copy(
                        aiCurrentJob = readyJob,
                        aiGenerating = false,
                        aiError = null,
                        snackbarMessage = "Your AI watch face is ready to push!",
                    )
                }
                authRepository.refreshMe()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        aiGenerating = false,
                        aiError = err.readableMessage(),
                    )
                }
            }
        } catch (cancel: CancellationException) {
            _uiState.update { it.copy(aiGenerating = false) }
            throw cancel
        }
    }

    fun refreshAiJobs() {
        viewModelScope.launch {
            aiCustomRepository.listJobs()
                .onSuccess { jobs ->
                    _uiState.update { it.copy(aiRecentJobs = jobs) }
                }
        }
    }

    fun saveAiJobToFavorites(job: AiPushJob) {
        val favId = FavoritesStore.aiCustomFavoriteId(job.id)
        val title = job.prompt.trim().take(28).ifBlank { "AI Custom (${job.theme})" }
        favoritesStore.addOrUpdate(
            FavoriteWatchFace(
                id = favId,
                displayName = title,
                designer = "Coowatch AI • ${job.theme.replaceFirstChar { it.uppercase() }}",
                previewUrl = job.previewUrl,
                source = FavoriteSource.AI_CUSTOM,
                aiJobId = job.id,
                packageName = job.packageName,
                versionCode = job.versionCode,
            ),
        )
        _uiState.update { it.copy(snackbarMessage = "Saved AI watch face to Favorites.") }
    }

    fun pushAiJobToWatch(job: AiPushJob) {
        if (_uiState.value.isPushBusy) return
        val favId = FavoritesStore.aiCustomFavoriteId(job.id)
        val title = job.prompt.trim().take(28).ifBlank { "AI Custom (${job.theme})" }
        pendingPushFavoriteId = favId

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    pushPhase = PushPhase.DOWNLOADING,
                    pushTargetName = title,
                    pushError = null,
                )
            }
            aiCustomRepository.downloadAndVerifyJobArtifact(job)
                .onSuccess { artifact ->
                    favoritesStore.addOrUpdate(
                        FavoriteWatchFace(
                            id = favId,
                            displayName = title,
                            designer = "Coowatch AI • ${job.theme.replaceFirstChar { it.uppercase() }}",
                            previewUrl = job.previewUrl,
                            source = FavoriteSource.AI_CUSTOM,
                            aiJobId = job.id,
                            packageName = artifact.descriptor.packageName,
                            versionCode = artifact.descriptor.versionCode,
                        ),
                    )
                    _uiState.update { it.copy(pushPhase = PushPhase.TRANSFERRING) }
                    watchPushBridge.sendWatchFacePush(
                        artifact = artifact,
                        displayName = title,
                        listingId = job.id,
                        source = PushSource.AI_CUSTOM,
                    ).onFailure { err -> failPush(err.readableMessage()) }
                }
                .onFailure { err -> failPush(err.readableMessage()) }
        }
    }

    // --- Billing & Account Actions ---

    fun refreshAccountAndBilling() {
        viewModelScope.launch {
            _uiState.update { it.copy(billingLoading = true, billingError = null) }
            authRepository.refreshMe()
            loadBillingProducts()
        }
    }

    private suspend fun loadBillingProducts() {
        billingRepository.loadProducts()
            .onSuccess { products ->
                _uiState.update {
                    it.copy(
                        billingProducts = products,
                        billingLoading = false,
                        billingError = null,
                    )
                }
            }
            .onFailure { err ->
                _uiState.update {
                    it.copy(
                        billingLoading = false,
                        billingError = err.readableMessage(),
                    )
                }
            }
    }

    fun purchaseProduct(activity: Activity, product: BillingProduct) {
        viewModelScope.launch {
            _uiState.update { it.copy(billingError = null) }
            billingRepository.launchPurchase(activity, product)
                .onFailure { err ->
                    _uiState.update { it.copy(billingError = err.readableMessage()) }
                }
        }
    }

    fun buySingleWatchFace(activity: Activity, item: CatalogItem) {
        val productId = item.productId
        if (productId.isNullOrBlank()) {
            _uiState.update { it.copy(snackbarMessage = "This watch face is available via subscription.") }
            return
        }
        viewModelScope.launch {
            billingRepository.launchPurchaseById(
                activity = activity,
                productId = productId,
                isSubscription = false,
            ).onFailure { err ->
                _uiState.update { it.copy(snackbarMessage = err.readableMessage()) }
            }
        }
    }

    fun restorePurchases() {
        viewModelScope.launch {
            _uiState.update { it.copy(billingLoading = true, billingError = null) }
            billingRepository.restorePurchases()
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            billingLoading = false,
                            snackbarMessage = "Purchases restored.",
                        )
                    }
                    refreshCatalog()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            billingLoading = false,
                            billingError = err.readableMessage(),
                        )
                    }
                }
        }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    private fun Throwable.readableMessage(): String {
        return when (this) {
            is CoowatchApiException -> message.ifBlank { "Server error ($statusCode)." }
            else -> message?.ifBlank { null } ?: "Something went wrong. Please try again."
        }
    }

    override fun onCleared() {
        aiPollJob?.cancel()
        super.onCleared()
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory {
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return MainViewModel(
                        authRepository = container.authRepository,
                        catalogRepository = container.catalogRepository,
                        favoritesStore = container.favoritesStore,
                        billingRepository = container.billingRepository,
                        aiCustomRepository = container.aiCustomRepository,
                        watchPushBridge = container.watchPushBridge,
                    ) as T
                }
            }
        }
    }
}

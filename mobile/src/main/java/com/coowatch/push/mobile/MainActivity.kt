package com.coowatch.push.mobile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.coowatch.push.mobile.ui.MainUiState
import com.coowatch.push.mobile.ui.MainViewModel
import com.coowatch.push.mobile.ui.screens.AccountBillingScreen
import com.coowatch.push.mobile.ui.screens.AiStudioScreen
import com.coowatch.push.mobile.ui.screens.AuthScreen
import com.coowatch.push.mobile.ui.screens.CatalogScreen
import com.coowatch.push.mobile.ui.screens.DetailScreen
import com.coowatch.push.mobile.ui.screens.FavoritesScreen
import com.coowatch.push.mobile.ui.theme.CoowatchTheme
import com.coowatch.push.mobile.ui.theme.CoowatchThemeTokens

private sealed class MobileRoute(val route: String) {
    data object Catalog : MobileRoute("catalog")
    data object Favorites : MobileRoute("favorites")
    data object AiStudio : MobileRoute("ai_studio")
    data object Account : MobileRoute("account")
    data object Detail : MobileRoute("detail/{listingId}") {
        const val ARG_LISTING_ID = "listingId"
        fun createRoute(listingId: String): String = "detail/$listingId"
    }
}

private data class BottomNavTab(
    val route: MobileRoute,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
)

private val BottomNavTabs = listOf(
    BottomNavTab(
        route = MobileRoute.Catalog,
        label = "Catalog",
        selectedIcon = Icons.Rounded.GridView,
        unselectedIcon = Icons.Outlined.GridView,
    ),
    BottomNavTab(
        route = MobileRoute.Favorites,
        label = "Favorites",
        selectedIcon = Icons.Rounded.Favorite,
        unselectedIcon = Icons.Outlined.FavoriteBorder,
    ),
    BottomNavTab(
        route = MobileRoute.AiStudio,
        label = "AI Studio",
        selectedIcon = Icons.Rounded.AutoAwesome,
        unselectedIcon = Icons.Outlined.AutoAwesome,
    ),
    BottomNavTab(
        route = MobileRoute.Account,
        label = "Account",
        selectedIcon = Icons.Rounded.Person,
        unselectedIcon = Icons.Outlined.Person,
    ),
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val appContainer = (application as CoowatchMobileApp).container

        setContent {
            CoowatchTheme {
                val viewModel: MainViewModel = viewModel(
                    factory = MainViewModel.factory(appContainer),
                )
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()

                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    AnimatedContent(
                        targetState = uiState.isAuthenticated,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "authGate",
                    ) { isAuthenticated ->
                        if (!isAuthenticated) {
                            AuthScreen(
                                isLoading = uiState.authLoading,
                                errorMessage = uiState.authError,
                                enableDemoLogin = uiState.enableDemoLogin,
                                onGoogleSignIn = { viewModel.signInWithGoogle(this@MainActivity) },
                                onDemoSignIn = { viewModel.signInDemo() },
                                onDismissError = { viewModel.clearAuthError() },
                            )
                        } else {
                            CoowatchMainScaffold(
                                uiState = uiState,
                                viewModel = viewModel,
                                activity = this@MainActivity,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CoowatchMainScaffold(
    uiState: MainUiState,
    viewModel: MainViewModel,
    activity: ComponentActivity,
) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val isDetailRoute = currentDestination?.route?.startsWith("detail/") == true
    val extended = CoowatchThemeTokens.extendedColors

    LaunchedEffect(uiState.snackbarMessage) {
        val message = uiState.snackbarMessage
        if (!message.isNullOrBlank()) {
            snackbarHostState.showSnackbar(message)
            viewModel.clearSnackbar()
        }
    }

    val navigateToTab: (MobileRoute) -> Unit = { target ->
        navController.navigate(target.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    actionColor = MaterialTheme.colorScheme.primary,
                )
            }
        },
        bottomBar = {
            if (!isDetailRoute) {
                Box(modifier = Modifier.navigationBarsPadding()) {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = extended.hairline,
                    )
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        tonalElevation = 0.dp,
                    ) {
                        BottomNavTabs.forEach { tab ->
                            val selected = currentDestination?.hierarchy?.any {
                                it.route == tab.route.route
                            } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTab(tab.route) },
                                icon = {
                                    if (tab.route == MobileRoute.Favorites && uiState.favorites.isNotEmpty()) {
                                        BadgedBox(
                                            badge = {
                                                Badge(
                                                    containerColor = MaterialTheme.colorScheme.primary,
                                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                                ) {
                                                    Text(text = uiState.favorites.size.toString())
                                                }
                                            },
                                        ) {
                                            Icon(
                                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = tab.label,
                                            )
                                        }
                                    } else {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label,
                                        )
                                    }
                                },
                                label = {
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                            )
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = MobileRoute.Catalog.route,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            composable(MobileRoute.Catalog.route) {
                CatalogScreen(
                    uiState = uiState,
                    onQueryChange = viewModel::updateCatalogQuery,
                    onSearchSubmit = viewModel::refreshCatalog,
                    onCategorySelected = viewModel::selectCategory,
                    onRefresh = viewModel::refreshCatalog,
                    onLoadMore = viewModel::loadMoreCatalog,
                    onItemClick = { item ->
                        viewModel.openCatalogDetail(item.id)
                        navController.navigate(MobileRoute.Detail.createRoute(item.id))
                    },
                    onToggleFavorite = viewModel::toggleFavorite,
                    onWatchPillClick = viewModel::refreshConnectedWatch,
                )
            }

            composable(
                route = MobileRoute.Detail.route,
                arguments = listOf(
                    navArgument(MobileRoute.Detail.ARG_LISTING_ID) {
                        type = NavType.StringType
                    },
                ),
            ) { backStackEntry ->
                val listingId = backStackEntry.arguments?.getString(MobileRoute.Detail.ARG_LISTING_ID)
                LaunchedEffect(listingId) {
                    if (!listingId.isNullOrBlank() && uiState.selectedDetail?.item?.id != listingId && !uiState.detailLoading) {
                        viewModel.openCatalogDetail(listingId)
                    }
                }
                DetailScreen(
                    uiState = uiState,
                    onBack = {
                        viewModel.closeDetail()
                        navController.popBackStack()
                    },
                    onRetry = {
                        if (!listingId.isNullOrBlank()) {
                            viewModel.openCatalogDetail(listingId)
                        }
                    },
                    onToggleAmbient = viewModel::toggleAmbientPreview,
                    onToggleFavorite = viewModel::toggleFavorite,
                    onPushToWatch = viewModel::pushCatalogWatchFace,
                    onBuySingle = { item -> viewModel.buySingleWatchFace(activity, item) },
                    onOpenSubscription = {
                        viewModel.closeDetail()
                        navController.popBackStack()
                        navigateToTab(MobileRoute.Account)
                    },
                )
            }

            composable(MobileRoute.Favorites.route) {
                FavoritesScreen(
                    uiState = uiState,
                    onSwitchAndOverwrite = viewModel::switchAndOverwriteFavorite,
                    onRemoveFavorite = viewModel::removeFavorite,
                    onReorderFavorite = viewModel::reorderFavorite,
                    onRefreshWatch = viewModel::refreshConnectedWatch,
                    onBrowseCatalog = { navigateToTab(MobileRoute.Catalog) },
                )
            }

            composable(MobileRoute.AiStudio.route) {
                AiStudioScreen(
                    uiState = uiState,
                    onPromptChange = viewModel::updateAiPrompt,
                    onThemeSelect = viewModel::selectAiTheme,
                    onToggleComplications = viewModel::toggleAiComplications,
                    onGenerate = viewModel::generateAiWatchFace,
                    onCancelJob = viewModel::cancelAiJob,
                    onRetryPoll = viewModel::retryPollAiJob,
                    onRefreshJobs = viewModel::refreshAiJobs,
                    onPushJobToWatch = viewModel::pushAiJobToWatch,
                    onSaveJobToFavorites = viewModel::saveAiJobToFavorites,
                )
            }

            composable(MobileRoute.Account.route) {
                AccountBillingScreen(
                    uiState = uiState,
                    onRefresh = viewModel::refreshAccountAndBilling,
                    onPurchaseProduct = { product -> viewModel.purchaseProduct(activity, product) },
                    onRestorePurchases = viewModel::restorePurchases,
                    onSignOut = viewModel::signOut,
                )
            }
        }
    }
}

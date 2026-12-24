package com.officetrack.navigation

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.officetrack.data.AppDependencies
import com.officetrack.domain.model.AttendanceEventType
import com.officetrack.ui.screens.AttendanceCameraRoute
import com.officetrack.ui.screens.AttendanceRoute
import com.officetrack.ui.screens.ClaimsRoute
import com.officetrack.ui.screens.DashboardRoute
import com.officetrack.ui.screens.ExpensesRoute
import com.officetrack.ui.screens.LoginRoute
import com.officetrack.ui.screens.MoreRoute
import com.officetrack.ui.screens.ProfileRoute
import com.officetrack.ui.screens.SettingsRoute
import com.officetrack.ui.screens.SyncStatusRoute
import com.officetrack.ui.screens.TravelRoute
import com.officetrack.ui.theme.OfficeTrackTheme
import com.officetrack.ui.viewmodel.OfficeTrackViewModelFactory

@Composable
fun OfficeTrackApp(
    dependencies: AppDependencies = AppDependencies(),
    cameraPreviewEnabled: Boolean = true,
    permissionOverride: Boolean? = null,
) {
    val navController = rememberNavController()
    val factory = remember(dependencies) {
        OfficeTrackViewModelFactory(dependencies)
    }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    OfficeTrackTheme {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.surface,
            contentWindowInsets = if (currentRoute == OfficeTrackRoutes.ATTENDANCE_CAMERA) {
                WindowInsets(0.dp, 0.dp, 0.dp, 0.dp)
            } else {
                ScaffoldDefaults.contentWindowInsets
            },
            topBar = {
                if (
                    currentRoute != OfficeTrackRoutes.LOGIN &&
                    currentRoute != OfficeTrackRoutes.DASHBOARD &&
                    currentRoute != OfficeTrackRoutes.ATTENDANCE &&
                    currentRoute != OfficeTrackRoutes.ATTENDANCE_CAMERA
                ) {
                    OfficeTrackTopAppBar(
                        title = OfficeTrackRoutes.titleFor(currentRoute),
                        canNavigateBack = currentRoute in OfficeTrackRoutes.nestedRoutes,
                        onNavigateBack = {
                            navController.popBackStack()
                        },
                        onSync = {
                            navController.navigate(OfficeTrackRoutes.SYNC)
                        },
                    )
                }
            },
            bottomBar = {
                if (currentRoute in OfficeTrackRoutes.topLevelRoutes) {
                    OfficeTrackBottomBar(
                        currentRoute = currentRoute,
                        onNavigate = { route ->
                            navController.navigateTopLevel(route)
                        },
                    )
                }
            },
        ) { innerPadding ->
            OfficeTrackNavHost(
                navController = navController,
                factory = factory,
                cameraPreviewEnabled = cameraPreviewEnabled,
                permissionOverride = permissionOverride,
                currentRoute = currentRoute,
                modifier = Modifier.padding(innerPadding),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OfficeTrackTopAppBar(
    title: String,
    canNavigateBack: Boolean,
    onNavigateBack: () -> Unit,
    onSync: () -> Unit,
) {
    TopAppBar(
        title = { Text(title) },
        navigationIcon = {
            if (canNavigateBack) {
                TextButton(onClick = onNavigateBack) {
                    Text("Back")
                }
            }
        },
        actions = {
            TextButton(onClick = onSync) {
                Text("Sync")
            }
        },
    )
}

@Composable
private fun OfficeTrackBottomBar(
    currentRoute: String?,
    onNavigate: (String) -> Unit,
) {
    NavigationBar(
        modifier = Modifier.fillMaxWidth(),
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
    ) {
        topLevelDestinations.forEach { destination ->
            NavigationBarItem(
                modifier = Modifier.testTag("nav-${destination.route}"),
                selected = currentRoute == destination.route,
                onClick = { onNavigate(destination.route) },
                icon = {
                    Icon(
                        imageVector = destination.icon,
                        contentDescription = destination.label,
                    )
                },
                label = { Text(destination.label) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        }
    }
}

private fun NavController.navigateTopLevel(route: String) {
    navigate(route) {
        popUpTo(OfficeTrackRoutes.DASHBOARD) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun OfficeTrackNavHost(
    navController: NavHostController,
    factory: OfficeTrackViewModelFactory,
    cameraPreviewEnabled: Boolean,
    permissionOverride: Boolean?,
    currentRoute: String?,
    modifier: Modifier = Modifier,
) {
    NavHost(
        navController = navController,
        startDestination = OfficeTrackRoutes.LOGIN,
        modifier = modifier,
    ) {
        composable(OfficeTrackRoutes.LOGIN) {
            LoginRoute(
                factory = factory,
                onLoggedIn = {
                    navController.navigate(OfficeTrackRoutes.DASHBOARD) {
                        popUpTo(OfficeTrackRoutes.LOGIN) {
                            inclusive = true
                        }
                        launchSingleTop = true
                    }
                },
            )
        }

        composable(OfficeTrackRoutes.DASHBOARD) {
            DashboardRoute(
                factory = factory,
                onNavigate = navController::navigate,
                isVisible = currentRoute == OfficeTrackRoutes.DASHBOARD,
            )
        }

        composable(OfficeTrackRoutes.ATTENDANCE) {
            AttendanceRoute(
                factory = factory,
                onCamera = { eventType ->
                    navController.navigate(
                        OfficeTrackRoutes.attendanceCameraRoute(eventType),
                    )
                },
                onBack = {
                    navController.popBackStack()
                },
                onSync = {
                    navController.navigate(OfficeTrackRoutes.SYNC)
                },
                isVisible = currentRoute == OfficeTrackRoutes.ATTENDANCE,
            )
        }

        composable(
            route = OfficeTrackRoutes.ATTENDANCE_CAMERA,
            arguments = listOf(navArgument("eventType") { type = NavType.StringType }),
        ) { backStackEntry ->
            val eventType = AttendanceEventType.valueOf(
                requireNotNull(backStackEntry.arguments?.getString("eventType")),
            )
            AttendanceCameraRoute(
                factory = factory,
                eventType = eventType,
                cameraPreviewEnabled = cameraPreviewEnabled,
                permissionOverride = permissionOverride,
                onCompleted = {
                    navController.popBackStack()
                },
                onBack = {
                    navController.popBackStack()
                },
            )
        }

        composable(OfficeTrackRoutes.TRAVEL) {
            TravelRoute(factory = factory)
        }

        composable(OfficeTrackRoutes.EXPENSES) {
            ExpensesRoute(
                factory = factory,
                cameraPreviewEnabled = cameraPreviewEnabled,
                permissionOverride = permissionOverride,
            )
        }

        composable(OfficeTrackRoutes.CLAIMS) {
            ClaimsRoute(factory = factory)
        }

        composable(OfficeTrackRoutes.PROFILE) {
            ProfileRoute(factory = factory)
        }

        composable(OfficeTrackRoutes.SETTINGS) {
            SettingsRoute(factory = factory)
        }

        composable(OfficeTrackRoutes.SYNC) {
            SyncStatusRoute(factory = factory)
        }

        composable(OfficeTrackRoutes.MORE) {
            MoreRoute(
                factory = factory,
                onNavigate = navController::navigate,
                onLoggedOut = {
                    navController.navigate(OfficeTrackRoutes.LOGIN) {
                        popUpTo(OfficeTrackRoutes.DASHBOARD) {
                            inclusive = true
                        }
                        launchSingleTop = true
                    }
                },
            )
        }
    }
}

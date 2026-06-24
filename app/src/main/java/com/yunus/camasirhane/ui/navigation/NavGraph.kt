package com.yunus.camasirhane.ui.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.yunus.camasirhane.R
import com.yunus.camasirhane.feature.auth.LoginScreen
import com.yunus.camasirhane.feature.home.HomeScreen
import com.yunus.camasirhane.feature.reservation.ReservationScreen
import com.yunus.camasirhane.feature.reservation.MyReservationsScreen
import com.yunus.camasirhane.feature.calendar.CalendarScreen
import kotlinx.serialization.Serializable

sealed interface Route {
    @Serializable
    object Login : Route

    @Serializable
    object Home : Route

    @Serializable
    data class Reservation(val machineId: Int) : Route

    @Serializable
    object MyReservations : Route

    @Serializable
    object Calendar : Route

    @Serializable
    object Profile : Route
}

@Composable
fun NavGraph(
    navController: NavHostController = rememberNavController(),
    startDestination: Route = Route.Login
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    
    val showBottomBar = currentDestination?.hasRoute<Route.Login>() == false

    data class NavItem(
        val route: Route,
        val selectedIcon: androidx.compose.ui.graphics.vector.ImageVector,
        val unselectedIcon: androidx.compose.ui.graphics.vector.ImageVector,
        val label: String
    )

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                @OptIn(ExperimentalMaterial3Api::class)
                CompositionLocalProvider(
                    LocalRippleConfiguration provides null
                ) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = NavigationBarDefaults.Elevation
                    ) {
                        val items = listOf(
                            NavItem(Route.Home, Icons.Filled.Home, Icons.Outlined.Home, stringResource(R.string.nav_home)),
                            NavItem(Route.MyReservations, Icons.AutoMirrored.Filled.ListAlt, Icons.AutoMirrored.Outlined.ListAlt, stringResource(R.string.nav_reservations)),
                            NavItem(Route.Calendar, Icons.Filled.CalendarMonth, Icons.Outlined.CalendarMonth, stringResource(R.string.nav_calendar)),
                            NavItem(Route.Profile, Icons.Filled.Person, Icons.Outlined.Person, "Profil")
                        )

                        items.forEach { item ->
                            val isSelected = currentDestination?.hierarchy?.any { 
                                when(item.route) {
                                    is Route.Home -> it.hasRoute<Route.Home>()
                                    is Route.Login -> it.hasRoute<Route.Login>()
                                    is Route.MyReservations -> it.hasRoute<Route.MyReservations>()
                                    is Route.Calendar -> it.hasRoute<Route.Calendar>()
                                    is Route.Profile -> it.hasRoute<Route.Profile>()
                                    else -> false
                                }
                            } == true
                            
                            NavigationBarItem(
                                icon = { 
                                    Icon(
                                        imageVector = if (isSelected) item.selectedIcon else item.unselectedIcon, 
                                        contentDescription = item.label,
                                        modifier = Modifier.size(if (isSelected) 28.dp else 24.dp)
                                    ) 
                                },
                                label = { Text(item.label) },
                                selected = isSelected,
                                onClick = {
                                    if (!isSelected) {
                                        navController.navigate(item.route) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onSurface,
                                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                                    indicatorColor = androidx.compose.ui.graphics.Color.Transparent
                                )
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable<Route.Login> {
                LoginScreen(
                    onLoginSuccess = {
                        navController.navigate(Route.Home) {
                            popUpTo<Route.Login> { inclusive = true }
                        }
                    }
                )
            }

            composable<Route.Home> {
                HomeScreen(
                    onMachineClick = { machineId ->
                        navController.navigate(Route.Reservation(machineId))
                    },
                    onMyReservationsClick = {
                        navController.navigate(Route.MyReservations)
                    },
                    onCalendarClick = {
                        navController.navigate(Route.Calendar)
                    },
                    onProfileClick = {
                        navController.navigate(Route.Profile)
                    },
                    onLogout = {
                        navController.navigate(Route.Login) {
                            popUpTo<Route.Home> { inclusive = true }
                        }
                    }
                )
            }

            composable<Route.Reservation> { backStackEntry ->
                val route = backStackEntry.toRoute<Route.Reservation>()
                ReservationScreen(
                    machineId = route.machineId,
                    onBack = { navController.popBackStack() },
                    onReservationCreated = {
                        navController.popBackStack()
                    }
                )
            }

            composable<Route.MyReservations> {
                MyReservationsScreen(
                    onBack = { navController.popBackStack() }
                )
            }

            composable<Route.Calendar> {
                CalendarScreen(
                    onBack = { navController.popBackStack() }
                )
            }

            composable<Route.Profile> {
                com.yunus.camasirhane.feature.profile.ProfileScreen(
                    onBack = { navController.popBackStack() },
                    onLogout = {
                        navController.navigate(Route.Login) {
                            popUpTo<Route.Home> { inclusive = true }
                        }
                    },
                    padding = innerPadding
                )
            }
        }
    }
}


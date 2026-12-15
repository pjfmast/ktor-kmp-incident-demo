package incident.client.navigation

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.savedstate.serialization.SavedStateConfiguration
import incident.client.auth.ui.LoginScreen
import incident.client.auth.ui.RegisterScreen
import incident.client.incidents.ui.MyIncidentDetailScreen
import incident.client.incidents.ui.MyIncidentListScreen
import incident.client.incidents.ui.ReportIncidentScreen
import incident.client.management.ui.AllIncidentListScreen
import incident.client.management.ui.IncidentDetailScreen
import incident.client.management.ui.IncidentMapScreen
import incident.client.statistics.ui.StatisticsScreen
import incident.client.users.ui.UserManagementScreen
import incident.client.users.ui.UserProfileScreen
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import kotlinx.serialization.modules.subclass

// The saved back stack has to know every NavKey: Android finds them by reflection, desktop and web
// cannot. Add new destinations here as well.
private val navBackStackConfiguration = SavedStateConfiguration {
    serializersModule = SerializersModule {
        polymorphic(NavKey::class) {
            subclass(LoginKey::class)
            subclass(MyIncidentListKey::class)
            subclass(RegisterKey::class)
            subclass(MyIncidentDetailKey::class)
            subclass(ReportIncidentKey::class)
            subclass(IncidentListKey::class)
            subclass(IncidentMapKey::class)
            subclass(UserManagementKey::class)
            subclass(UserProfileKey::class)
            subclass(IncidentDetailKey::class)
            subclass(StatisticsKey::class)
        }
    }
}

@Composable
fun AppNavigation() {
    val backStack = rememberNavBackStack(navBackStackConfiguration, LoginKey)

    // Switch to a bottom-navigation tab: only that tab stays on the back stack
    fun switchToTab(tab: NavKey) {
        backStack.removeAll { it::class != tab::class }
        if (backStack.none { it::class == tab::class }) backStack.add(tab)
    }
    val navigateToStatistics: () -> Unit = { switchToTab(StatisticsKey) }

    NavDisplay(
        backStack = backStack,
        onBack = { backStack.removeLastOrNull() },
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator()
        ),
        entryProvider = entryProvider {
            entry<LoginKey> {
                LoginScreen(
                    onNavigateToIncidentList = {
                        backStack.removeAll { true }
                        backStack.add(MyIncidentListKey)
                    },
                    onNavigateToReport = { backStack.add(ReportIncidentKey) },
                    onNavigateToRegister = { backStack.add(RegisterKey) }
                )
            }

            entry<RegisterKey> {
                RegisterScreen(
                    onNavigateToLogin = {
                        backStack.removeLastOrNull() }
                )
            }

            entry<MyIncidentListKey> {
                MyIncidentListScreen(
                    onNavigateToStatistics = navigateToStatistics,
                    backStack = backStack,
                    onNavigateToDetail = { backStack.add(MyIncidentDetailKey) },
                    onNavigateToUserProfile = { userJson ->
                        backStack.add(UserProfileKey(userJson))
                    },
                    onNavigateToReport = { backStack.add(ReportIncidentKey) },
                    onLogout = {
                        backStack.removeAll { true }
                        backStack.add(LoginKey)
                    },
                    onNavigateToIncidentList = {
                        backStack.removeAll { it !is IncidentListKey }
                        if (backStack.none { it is IncidentListKey }) {
                            backStack.add(IncidentListKey)
                        }
                    },
                    onNavigateToIncidentMap = {
                        backStack.removeAll { it !is IncidentMapKey }
                        if (backStack.none { it is IncidentMapKey }) {
                            backStack.add(IncidentMapKey)
                        }
                    },
                    onNavigateToUserManagement = {
                        backStack.removeAll { it !is UserManagementKey }
                        if (backStack.none { it is UserManagementKey }) {
                            backStack.add(UserManagementKey)
                        }
                    }
                )
            }

            entry<MyIncidentDetailKey> {
                MyIncidentDetailScreen(
                    onNavigateBack = {
                        backStack.removeLastOrNull()
                    }
                )
            }

            entry<ReportIncidentKey> {
                ReportIncidentScreen(
                    onNavigateBack = {
                        backStack.removeLastOrNull()
                    },
                    onNavigateToLogin = {
                        backStack.removeAll { true }
                        backStack.add(LoginKey)
                    },
                    onNavigateToIncidentList = {
                        backStack.removeAll { true }
                        backStack.add(MyIncidentListKey)
                    }
                )
            }

            entry<IncidentListKey> {
                AllIncidentListScreen(
                    onNavigateToStatistics = navigateToStatistics,
                    onNavigateToDetail = { incidentId: Long ->
                        backStack.add(IncidentDetailKey(incidentId))
                    },
                    onNavigateToIncidentMap = {
                        backStack.removeAll { it !is IncidentMapKey }
                        if (backStack.none { it is IncidentMapKey }) {
                            backStack.add(IncidentMapKey)
                        }
                    },
                    onNavigateToUserManagement = {
                        backStack.removeAll { it !is UserManagementKey }
                        if (backStack.none { it is UserManagementKey }) {
                            backStack.add(UserManagementKey)
                        }
                    },
                    onNavigateToMyIncidentList = {
                        backStack.removeAll { it !is MyIncidentListKey }
                        if (backStack.none { it is MyIncidentListKey }) {
                            backStack.add(MyIncidentListKey)
                        }
                    }
                )
            }

            entry<IncidentMapKey> {
                IncidentMapScreen(
                    onNavigateToStatistics = navigateToStatistics,
                    onNavigateToDetail = { incidentId : Long ->
                        backStack.add(IncidentDetailKey(incidentId))
                    },
                    onNavigateToMyIncidentList = {
                        backStack.removeAll { it !is MyIncidentListKey }
                        if (backStack.none { it is MyIncidentListKey }) {
                            backStack.add(MyIncidentListKey)
                        }
                    },
                    onNavigateToIncidentList = {
                        backStack.removeAll { it !is IncidentListKey }
                        if (backStack.none { it is IncidentListKey }) {
                            backStack.add(IncidentListKey)
                        }
                    },
                    onNavigateToUserManagement = {
                        backStack.removeAll { it !is UserManagementKey }
                        if (backStack.none { it is UserManagementKey }) {
                            backStack.add(UserManagementKey)
                        }
                    }
                )
            }

            entry<StatisticsKey> {
                StatisticsScreen(
                    onNavigateToIncidentList = { switchToTab(IncidentListKey) },
                    onNavigateToIncidentMap = { switchToTab(IncidentMapKey) },
                    onNavigateToUserManagement = { switchToTab(UserManagementKey) },
                    onNavigateToMyIncidentList = { switchToTab(MyIncidentListKey) }
                )
            }

            entry<UserManagementKey> {
                UserManagementScreen(
                    onNavigateToStatistics = navigateToStatistics,
                    onNavigateToMyIncidentList = {
                        backStack.removeAll { it !is MyIncidentListKey }
                        if (backStack.none { it is MyIncidentListKey }) {
                            backStack.add(MyIncidentListKey)
                        }
                    },
                    onNavigateToIncidentList = {
                        backStack.removeAll { it !is IncidentListKey }
                        if (backStack.none { it is IncidentListKey }) {
                            backStack.add(IncidentListKey)
                        }
                    },
                    onNavigateToIncidentMap = {
                        backStack.removeAll { it !is IncidentMapKey }
                        if (backStack.none { it is IncidentMapKey }) {
                            backStack.add(IncidentMapKey)
                        }
                    },
                )
            }

            entry<UserProfileKey> {
                UserProfileScreen(
                    userJson = it.userJson,
                    onNavigateBack = { backStack.removeLastOrNull() }
                )
            }

            entry<IncidentDetailKey> {
                IncidentDetailScreen(
                    incidentId = it.incidentId,
                    onNavigateBack = { backStack.removeLastOrNull() },
                    onNavigateToIncident = { incidentId -> backStack.add(IncidentDetailKey(incidentId)) },
                    onNavigateToMyIncidentList = {
                        backStack.removeAll { true }
                        backStack.add(MyIncidentListKey)
                    }
                )
            }
        }
    )
}


package incident.client.incidents.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import incident.client.core.designsystem.components.LoadingOverlay
import incident.client.core.designsystem.components.LocalToaster
import incident.client.core.designsystem.icons.AddIcon
import incident.client.core.designsystem.icons.LanguageIcon
import incident.client.core.designsystem.icons.LogoutIcon
import incident.client.core.designsystem.icons.PersonIcon
import incident.client.core.designsystem.icons.SettingsIcon
import incident.client.core.designsystem.icons.UserAttributesIcon
import incident.client.core.offline.LogoutWithPendingChangesDialog
import incident.client.core.platform.rememberOpenLanguageSettings
import incident.client.incidents.ui.IncidentDisplayHelper.formatCategoryText
import incident.client.incidents.ui.IncidentDisplayHelper.formatDateForDisplay
import incident.client.incidents.ui.IncidentDisplayHelper.getStatusColor
import incident.client.incidents.ui.components.FilterDialog
import incident.client.incidents.ui.components.SearchAndFilterBar
import incident.client.incidents.ui.components.VehicleSummary
import incident.client.navigation.BottomNavBar
import incident.client.navigation.IncidentListKey
import incident.client.navigation.IncidentMapKey
import incident.client.navigation.MyIncidentListKey
import incident.client.navigation.StatisticsKey
import incident.client.navigation.UserManagementKey
import incident.client.resources.*
import incident.core.incidents.Status
import incident.core.users.Role
import kotlinx.serialization.json.Json
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun MyIncidentListScreen(
    onNavigateToDetail: () -> Unit,
    onNavigateToUserProfile: (String) -> Unit,
    onNavigateToReport: () -> Unit,
    onNavigateToIncidentList: () -> Unit,
    onNavigateToIncidentMap: () -> Unit,
    onNavigateToUserManagement: () -> Unit,
    onNavigateToStatistics: () -> Unit,
    onLogout: () -> Unit,
    viewModel: MyIncidentListViewModel = koinViewModel(),
    backStack: NavBackStack<NavKey>
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isBusy by viewModel.isLoading.collectAsStateWithLifecycle()
    val userRole = uiState.userRole
    val toaster = LocalToaster.current
    var showFilterDialog by remember { mutableStateOf(false) }

    LaunchedEffect(backStack) {
        snapshotFlow { backStack.lastOrNull() }
            .collect { currentKey ->
                if (currentKey == MyIncidentListKey) {
                    viewModel.refreshIncidents()
                }
            }
    }

    LaunchedEffect(uiState.toastMessage) {
        uiState.toastMessage?.let { message ->
            toaster.show(message.resolve())
            viewModel.clearToastMessage()
        }
    }

    LaunchedEffect(uiState.logoutEvent) {
        if (uiState.logoutEvent) {
            onLogout()
            viewModel.resetLogoutEvent()
        }
    }

    uiState.pendingChangesOnLogout?.let { pending ->
        LogoutWithPendingChangesDialog(
            pendingChanges = pending,
            onConfirm = { viewModel.confirmLogout() },
            onCancel = { viewModel.cancelLogout() }
        )
    }

    val fullName = uiState.user?.username ?: stringResource(Res.string.loading)
    val totalIncidents = uiState.incidents.size
    val activeIncidents =
        uiState.incidents.count { it.status == Status.ASSIGNED  }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (userRole == Role.OFFICIAL || userRole == Role.ADMIN) {
                BottomNavBar(
                    modifier = Modifier.navigationBarsPadding(),
                    currentKey = MyIncidentListKey,
                    userRole = userRole,
                    onNavigateTo = { route ->
                        when (route) {
                            IncidentListKey -> onNavigateToIncidentList()
                            IncidentMapKey -> onNavigateToIncidentMap()
                            UserManagementKey -> onNavigateToUserManagement()
                            StatisticsKey -> onNavigateToStatistics()
                            else -> {}
                        }
                    }
                )
            }
        }
    ) { paddingValues ->
        MyIncidentListContent(
            paddingValues = paddingValues,
            uiState = uiState,
            isBusy = isBusy,
            onIncidentClick = { incident ->
                viewModel.saveSelectedIncident(incident)
                onNavigateToDetail()
            },
            onNavigateToReport = onNavigateToReport,
            onNavigateToUserProfile = onNavigateToUserProfile,
            onOpenLanguageSettings = rememberOpenLanguageSettings(),
            onLogout = { viewModel.logout() },
            onRefresh = { viewModel.refreshIncidents() },
            onSearchQueryChange = { viewModel.updateSearchQuery(it) },
            onFilterClick = { showFilterDialog = true }
        )
    }

    if (showFilterDialog) {
        FilterDialog(
            selectedPriority = uiState.selectedPriorityFilter,
            selectedStatus = uiState.selectedStatusFilter,
            selectedCategory = uiState.selectedCategoryFilter,
            onUpdatePriority = { viewModel.updatePriorityFilter(it) },
            onUpdateStatus = { viewModel.updateStatusFilter(it) },
            onUpdateCategory = { viewModel.updateCategoryFilter(it) },
            onClearAll = { viewModel.clearAllFilters() },
            onDismiss = { showFilterDialog = false }
        )
    }
}

@Composable
private fun MyIncidentListContent(
    paddingValues: PaddingValues,
    uiState: incident.client.incidents.ui.MyIncidentListUiState,
    isBusy: Boolean,
    onIncidentClick: (incident.core.incidents.IncidentResponse) -> Unit,
    onNavigateToReport: () -> Unit,
    onNavigateToUserProfile: (String) -> Unit,
    // null where the platform has no language settings screen (desktop, web): the item is hidden
    onOpenLanguageSettings: (() -> Unit)?,
    onLogout: () -> Unit,
    onRefresh: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onFilterClick: () -> Unit,
) {
    val fullName = uiState.user?.username ?: stringResource(Res.string.loading)
    val totalIncidents = uiState.incidents.size
    val activeIncidents =
        uiState.incidents.count { it.status == Status.ASSIGNED }

    var isDropdownVisible by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(paddingValues)
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                Color(0xFF0D47A1),
                                Color(0xFF1976D2)
                            )
                        )
                    )
                    .padding(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(60.dp)
                            .shadow(
                                elevation = 4.dp,
                                shape = CircleShape,
                                ambientColor = Color.Black.copy(alpha = 0.2f)
                            )
                            .clip(CircleShape)
                            .background(Color.White),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = PersonIcon,
                            contentDescription = stringResource(Res.string.cd_user_avatar),
                            tint = Color(0xFF0D47A1),
                            modifier = Modifier.size(32.dp)
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 15.dp)
                    ) {
                        Text(
                            text = fullName,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = stringResource(Res.string.account_dashboard),
                            fontSize = 14.sp,
                            color = Color.White.copy(alpha = 0.8f)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.2f))
                            .clickable { isDropdownVisible = !isDropdownVisible },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = SettingsIcon,
                            contentDescription = stringResource(Res.string.cd_settings),
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalArrangement = Arrangement.spacedBy(15.dp)
            ) {
                StatCard(
                    modifier = Modifier.weight(1f),
                    title = stringResource(Res.string.total_incidents),
                    value = totalIncidents.toString(),
                    valueColor = Color(0xFF0D47A1)
                )

                StatCard(
                    modifier = Modifier.weight(1f),
                    title = stringResource(Res.string.active),
                    value = activeIncidents.toString(),
                    valueColor = Color(0xFFFF6B35)
                )
            }

            Text(
                text = stringResource(Res.string.my_incidents),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 0.dp)
            )

            if (uiState.incidents.isNotEmpty()) {
                SearchAndFilterBar(
                    query = uiState.searchQuery,
                    onQueryChange = onSearchQueryChange,
                    hasActiveFilters = uiState.hasActiveFilters,
                    onFilterClick = onFilterClick
                )
            }

            PullToRefreshBox(
                isRefreshing = isBusy,
                onRefresh = onRefresh,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                if (uiState.filteredIncidents.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(Res.string.no_incidents_found),
                            color = Color.Gray,
                            fontSize = 16.sp
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(15.dp),
                        contentPadding = PaddingValues(vertical = 15.dp)
                    ) {
                        items(uiState.filteredIncidents, key = { it.id }) { incident ->
                            IncidentCard(
                                incident = incident,
                                onClick = { onIncidentClick(incident) }
                            )
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { onNavigateToReport() },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(bottom = 20.dp, end = 20.dp),
            containerColor = Color(0xFF0D47A1),
            shape = CircleShape
        ) {
            Icon(
                imageVector = AddIcon,
                contentDescription = stringResource(Res.string.create_incident),
                tint = Color.White,
                modifier = Modifier.size(28.dp)
            )
        }

        if (isDropdownVisible) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable { isDropdownVisible = false }
            )
        }

        AnimatedVisibility(
            visible = isDropdownVisible,
            enter = fadeIn() + slideInVertically(initialOffsetY = { -20 }),
            exit = fadeOut() + slideOutVertically(targetOffsetY = { -20 }),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 80.dp, end = 20.dp)
        ) {
            Surface(
                modifier = Modifier
                    .width(200.dp)
                    .shadow(
                        elevation = 8.dp,
                        shape = RoundedCornerShape(12.dp)
                    ),
                shape = RoundedCornerShape(12.dp),
                color = Color.White
            ) {
                Column {
                    DropdownMenuItem(
                        text = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = UserAttributesIcon,
                                    contentDescription = stringResource(Res.string.cd_user_profile),
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    stringResource(Res.string.profile),
                                    color = Color.Black,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        },
                        onClick = {
                            isDropdownVisible = false
                            uiState.user?.let { userData ->
                                val userJson = Json.encodeToString(userData)
                                onNavigateToUserProfile(userJson)
                            }
                        },
                        modifier = Modifier.padding(vertical = 4.dp)
                    )

                    HorizontalDivider(color = Color(0xFFEEEEEE))

                    if (onOpenLanguageSettings != null) {
                        DropdownMenuItem(
                            text = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(
                                        imageVector = LanguageIcon,
                                        contentDescription = stringResource(Res.string.cd_language_settings),
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        stringResource(Res.string.language),
                                        color = Color.Black,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            },
                            onClick = {
                                isDropdownVisible = false
                                onOpenLanguageSettings()
                            },
                            modifier = Modifier.padding(vertical = 4.dp)
                        )

                        HorizontalDivider(color = Color(0xFFEEEEEE))
                    }

                    DropdownMenuItem(
                        text = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = LogoutIcon,
                                    contentDescription = stringResource(Res.string.logout),
                                    tint = Color(0xFFD32F2F),
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    stringResource(Res.string.logout),
                                    color = Color(0xFFD32F2F),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        },
                        onClick = {
                            isDropdownVisible = false
                            onLogout()
                        },
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
            }
        }

        LoadingOverlay(isLoading = isBusy)
    }
}

@Composable
private fun StatCard(
    title: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .shadow(
                elevation = 4.dp,
                shape = RoundedCornerShape(15.dp)
            ),
        shape = RoundedCornerShape(15.dp),
        color = Color.White
    ) {
        Column(
            modifier = Modifier.padding(15.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = value,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = valueColor
            )
            Text(
                text = title,
                fontSize = 12.sp,
                color = Color(0xFF666666)
            )
        }
    }
}

@Composable
private fun IncidentCard(
    incident: incident.core.incidents.IncidentResponse,
    onClick: () -> Unit
) {
    val shortDescription = if (incident.description.length > 60) {
        incident.description.take(60) + "..."
    } else {
        incident.description
    }

    val formattedDate = formatDateForDisplay(incident.createdAt)
    val formattedCategory = formatCategoryText(incident.category)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = 3.dp,
                shape = RoundedCornerShape(15.dp)
            )
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(15.dp),
        color = Color.White
    ) {
        Row(
            modifier = Modifier
                .padding(20.dp, 15.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = formattedCategory,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.Black
                )

                Text(
                    text = shortDescription,
                    fontSize = 14.sp,
                    color = Color(0xFF666666),
                    maxLines = 2,
                    lineHeight = 16.sp
                )

                incident.licensePlate?.let { licensePlate ->
                    VehicleSummary(licensePlate = licensePlate, vehicle = incident.vehicle)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = getStatusColor(incident.status).copy(alpha = 0.1f)
                    ) {
                        Text(
                            text = IncidentDisplayHelper.formatStatusText(incident.status).uppercase(),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = getStatusColor(incident.status),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }

                    Text(
                        text = formattedDate,
                        fontSize = 12.sp,
                        color = Color(0xFF888888)
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Text(
                text = "›",
                fontSize = 24.sp,
                color = Color(0xFFCCCCCC)
            )
        }
    }
}
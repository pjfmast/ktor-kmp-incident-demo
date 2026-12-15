package incident.client.auth.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import incident.client.core.designsystem.components.IncidentsTextField
import incident.client.core.designsystem.components.LoadingOverlay
import incident.client.core.platform.hasLocalNetworkPermission
import incident.client.core.platform.rememberOpenAppSettings
import incident.client.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun LoginScreen(
    viewModel: LoginViewModel = koinViewModel(),
    onNavigateToIncidentList: () -> Unit,
    onNavigateToReport: () -> Unit,
    onNavigateToRegister: () -> Unit
) {
    val isBusy by viewModel.isLoading.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.checkAutoLogin()
    }

    LaunchedEffect(uiState.autoLoginState) {
        if (uiState.autoLoginState is AutoLoginState.TokenFound) {
            onNavigateToIncidentList()
        }
    }

    LaunchedEffect(uiState.loginState) {
        if (uiState.loginState is LoginState.Success) {
            onNavigateToIncidentList()
        }
    }

    LoginContent(
        uiState = uiState,
        isBusy = isBusy,
        onLogin = { u, p -> viewModel.login(u, p) },
        onClearError = { viewModel.clearLoginState() },
        onNavigateToReport = onNavigateToReport,
        onNavigateToRegister = onNavigateToRegister,
    )
}

@Composable
fun LoginContent(
    uiState: LoginUiState,
    isBusy: Boolean,
    onLogin: (String, String) -> Unit,
    onClearError: () -> Unit,
    onNavigateToReport: () -> Unit,
    onNavigateToRegister: () -> Unit,
) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val focusManager = LocalFocusManager.current

    val isLoggingIn = remember {
        derivedStateOf {
            uiState.loginState is LoginState.Loading || (isBusy && uiState.loginState !is LoginState.Error)
        }
    }

    // "Done" on the keyboard logs in as well, so the keyboard does not have to be closed first
    val submit = {
        focusManager.clearFocus()
        if (!isLoggingIn.value && username.isNotBlank() && password.isNotBlank()) {
            onLogin(username, password)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF42A5F5), Color(0xFF6EE7FF)))
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Image(
                painter = painterResource(Res.drawable.logo),
                contentDescription = stringResource(Res.string.cd_app_logo),
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .height(200.dp)
                    .padding(vertical = 16.dp)
            )

            Surface(
                modifier = Modifier.width(360.dp),
                shape = RoundedCornerShape(20.dp),
                color = Color.White,
                tonalElevation = 8.dp
            ) {
                Column(
                    modifier = Modifier.padding(30.dp)
                ) {
                    IncidentsTextField(
                        value = username,
                        onValueChange = {
                            username = it
                            if (uiState.loginState is LoginState.Error) {
                                onClearError()
                            }
                        },
                        placeholder = stringResource(Res.string.username),
                        isError = uiState.loginState is LoginState.Error,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) })
                    )

                    Spacer(modifier = Modifier.height(20.dp))

                    IncidentsTextField(
                        value = password,
                        onValueChange = {
                            password = it
                            if (uiState.loginState is LoginState.Error) {
                                onClearError()
                            }
                        },
                        placeholder = stringResource(Res.string.password),
                        isPassword = true,
                        isError = uiState.loginState is LoginState.Error,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { submit() })
                    )

                    Spacer(modifier = Modifier.height(20.dp))

                    if (uiState.loginState is LoginState.Error) {
                        LoginErrorMessage(uiState.loginState.reason)
                        Spacer(modifier = Modifier.height(20.dp))
                    }

                    Button(
                        onClick = { submit() },
                        shape = RoundedCornerShape(25.dp),
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !isLoggingIn.value && username.isNotBlank() && password.isNotBlank()
                    ) {
                        Text(stringResource(Res.string.login))
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Button(
                        onClick = { onNavigateToReport() },
                        shape = RoundedCornerShape(25.dp),
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !isLoggingIn.value
                    ) {
                        Text(stringResource(Res.string.report_anonymously))
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = stringResource(Res.string.don_t_have_an_account_register_here),
                        fontSize = 14.sp,
                        color = Color(0xFF0D47A1),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (!isLoggingIn.value) {
                                    onNavigateToRegister()
                                }
                            }
                    )
                }
            }
        }

        LoadingOverlay(
            isLoading = uiState.autoLoginState is AutoLoginState.Checking || isLoggingIn.value
        )
    }
}

@Composable
private fun LoginErrorMessage(reason: LoginError) {
    // Without the local network permission (Android 17+) the server cannot be reached at all,
    // which otherwise looks like an ordinary network problem
    val missingLocalNetworkPermission = (reason == LoginError.NETWORK || reason == LoginError.TIMEOUT) &&
            !hasLocalNetworkPermission()

    val openAppSettings = rememberOpenAppSettings()

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(
                if (missingLocalNetworkPermission) Res.string.error_local_network_permission else reason.messageRes()
            ),
            color = Color.Red,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        if (missingLocalNetworkPermission && openAppSettings != null) {
            TextButton(onClick = openAppSettings) {
                Text(stringResource(Res.string.open_app_settings))
            }
        }
    }
}


private fun LoginError.messageRes(): StringResource = when (this) {
    LoginError.EMPTY_FIELDS -> Res.string.login_error_empty_fields
    LoginError.INVALID_CREDENTIALS -> Res.string.login_error_invalid_credentials
    LoginError.TOO_MANY_ATTEMPTS -> Res.string.login_error_too_many_attempts
    LoginError.NETWORK -> Res.string.error_network
    LoginError.TIMEOUT -> Res.string.error_timeout
    LoginError.SERVER -> Res.string.error_server
    LoginError.UNKNOWN -> Res.string.error_unknown
}
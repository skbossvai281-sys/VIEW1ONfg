package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.data.repository.AuthService
import com.example.data.repository.isValidEmailAddress
import com.example.data.security.SecuritySanitizer
import com.example.ui.components.View1onBrandLogo
import com.example.ui.navigation.ForgotPasswordRoute
import com.example.ui.navigation.LoginRoute
import com.example.ui.navigation.SignUpRoute
import kotlinx.coroutines.launch

@Composable
fun AuthNavHost(
    authService: AuthService,
    allowAutoGoogleSignIn: Boolean = true,
    onAuthFlowBusyChanged: (Boolean) -> Unit = {},
    onAuthSuccess: () -> Unit,
    startRoute: Any = LoginRoute
) {
    val navController = rememberNavController()
    val context = LocalContext.current

    LaunchedEffect(allowAutoGoogleSignIn) {
        if (allowAutoGoogleSignIn) {
            onAuthFlowBusyChanged(true)
            val signedIn = try {
                authService.attemptAutoGoogleSignIn(context)
            } finally {
                onAuthFlowBusyChanged(false)
            }
            if (signedIn) {
                onAuthSuccess()
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = startRoute
    ) {
        composable<LoginRoute> {
            LoginScreen(
                authService = authService,
                onAuthFlowBusyChanged = onAuthFlowBusyChanged,
                onNavigateToSignUp = {
                    navController.navigate(SignUpRoute) {
                        launchSingleTop = true
                    }
                },
                onNavigateToForgotPassword = {
                    navController.navigate(ForgotPasswordRoute) {
                        launchSingleTop = true
                    }
                },
                onLoginSuccess = onAuthSuccess
            )
        }

        composable<SignUpRoute> {
            SignUpScreen(
                authService = authService,
                onAuthFlowBusyChanged = onAuthFlowBusyChanged,
                onNavigateToLogin = {
                    if (!navController.popBackStack(LoginRoute, inclusive = false)) {
                        navController.navigate(LoginRoute) {
                            popUpTo(0) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                },
                onSignUpSuccess = onAuthSuccess
            )
        }

        composable<ForgotPasswordRoute> {
            ForgotPasswordScreen(
                authService = authService,
                onBackToLogin = {
                    if (!navController.popBackStack()) {
                        navController.navigate(LoginRoute) {
                            launchSingleTop = true
                        }
                    }
                }
            )
        }
    }
}

@Composable
fun LoginScreen(
    authService: AuthService,
    onAuthFlowBusyChanged: (Boolean) -> Unit = {},
    onNavigateToSignUp: () -> Unit,
    onNavigateToForgotPassword: () -> Unit,
    onLoginSuccess: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var isGoogleLoading by remember { mutableStateOf(false) }
    var isAppleLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val anyLoading = isLoading || isGoogleLoading || isAppleLoading

    fun submitLogin() {
        val trimmedEmail = email.trim()
        if (!isValidEmailAddress(trimmedEmail)) {
            errorMessage = "Please enter a valid email address."
            return
        }
        if (password.isEmpty()) {
            errorMessage = "Please enter your password."
            return
        }
        focusManager.clearFocus()
        isLoading = true
        errorMessage = null
        scope.launch {
            authService.login(trimmedEmail, password)
                .onSuccess {
                    isLoading = false
                    onLoginSuccess()
                }
                .onFailure { err ->
                    isLoading = false
                    errorMessage = err.message ?: "Login failed. Please check your credentials."
                }
        }
    }

    fun submitGoogleSignIn() {
        if (anyLoading) return
        focusManager.clearFocus()
        isGoogleLoading = true
        errorMessage = null
        onAuthFlowBusyChanged(true)
        scope.launch {
            authService.signInWithGoogle(context)
                .onSuccess { signedIn ->
                    isGoogleLoading = false
                    onAuthFlowBusyChanged(false)
                    if (signedIn) {
                        onLoginSuccess()
                    }
                }
                .onFailure { err ->
                    isGoogleLoading = false
                    onAuthFlowBusyChanged(false)
                    errorMessage = err.message ?: "Google Sign-In failed. Please try again."
                }
        }
    }

    fun submitAppleSignIn() {
        if (anyLoading) return
        focusManager.clearFocus()
        isAppleLoading = true
        errorMessage = null
        onAuthFlowBusyChanged(true)
        scope.launch {
            authService.signInWithApple(context)
                .onSuccess { signedIn ->
                    isAppleLoading = false
                    onAuthFlowBusyChanged(false)
                    if (signedIn) {
                        onLoginSuccess()
                    }
                }
                .onFailure { err ->
                    isAppleLoading = false
                    onAuthFlowBusyChanged(false)
                    errorMessage = err.message ?: "Apple Sign-In failed. Please try again."
                }
        }
    }

    AuthPageShell(
        title = "Sign in to VIEW1ON",
        subtitle = "Watch HD videos, follow creators, and manage your channel."
    ) {
        OutlinedTextField(
            value = email,
            onValueChange = {
                email = it
                if (errorMessage != null) errorMessage = null
            },
            label = { Text("Email Address") },
            leadingIcon = { Icon(Icons.Filled.Email, contentDescription = null) },
            singleLine = true,
            enabled = !anyLoading,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Next
            ),
            keyboardActions = KeyboardActions(
                onNext = { focusManager.moveFocus(FocusDirection.Down) }
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("login_email_input")
        )

        Spacer(modifier = Modifier.height(14.dp))

        OutlinedTextField(
            value = password,
            onValueChange = {
                password = it
                if (errorMessage != null) errorMessage = null
            },
            label = { Text("Password") },
            leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null) },
            trailingIcon = {
                IconButton(
                    onClick = { passwordVisible = !passwordVisible },
                    modifier = Modifier.testTag("login_password_visibility_toggle")
                ) {
                    Icon(
                        imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = if (passwordVisible) "Hide password" else "Show password"
                    )
                }
            },
            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            singleLine = true,
            enabled = !anyLoading,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(
                onDone = { submitLogin() }
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("login_password_input")
        )

        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.CenterEnd
        ) {
            TextButton(
                onClick = onNavigateToForgotPassword,
                enabled = !anyLoading,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("forgot_password_link")
            ) {
                Text(
                    text = "Forgot Password?",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }

        if (errorMessage != null) {
            AuthFeedbackCard(
                message = errorMessage ?: "",
                isError = true,
                testTag = "login_error_banner"
            )
            Spacer(modifier = Modifier.height(14.dp))
        }

        Button(
            onClick = { submitLogin() },
            enabled = !anyLoading,
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("login_button")
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    color = Color.White,
                    strokeWidth = 2.dp
                )
            } else {
                Text(
                    text = "Login",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color.White
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        AuthOrDivider()

        Spacer(modifier = Modifier.height(14.dp))

        GoogleContinueButton(
            isLoading = isGoogleLoading,
            enabled = !anyLoading,
            testTag = "google_signin_button",
            onClick = { submitGoogleSignIn() }
        )

        Spacer(modifier = Modifier.height(10.dp))

        AppleContinueButton(
            isLoading = isAppleLoading,
            enabled = !anyLoading,
            testTag = "apple_signin_button",
            onClick = { submitAppleSignIn() }
        )

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "New to VIEW1ON?",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(
                onClick = onNavigateToSignUp,
                enabled = !anyLoading,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("go_to_signup_link")
            ) {
                Text(
                    text = "Create Account",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                )
            }
        }
    }
}

@Composable
fun SignUpScreen(
    authService: AuthService,
    onAuthFlowBusyChanged: (Boolean) -> Unit = {},
    onNavigateToLogin: () -> Unit,
    onSignUpSuccess: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    var fullName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var confirmPasswordVisible by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var isGoogleLoading by remember { mutableStateOf(false) }
    var isAppleLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val anyLoading = isLoading || isGoogleLoading || isAppleLoading

    fun submitSignUp() {
        val trimmedName = fullName.trim()
        val trimmedEmail = email.trim()
        if (trimmedName.length < 2) {
            errorMessage = "Please enter your full name."
            return
        }
        if (!isValidEmailAddress(trimmedEmail)) {
            errorMessage = "Please enter a valid email address."
            return
        }
        val passwordCheck = SecuritySanitizer.validateStrongPassword(password)
        if (!passwordCheck.isValid) {
            errorMessage = passwordCheck.reason ?: "Password must be at least 8 characters with letters and numbers."
            return
        }
        if (password != confirmPassword) {
            errorMessage = "Passwords do not match."
            return
        }

        focusManager.clearFocus()
        isLoading = true
        errorMessage = null
        onAuthFlowBusyChanged(true)
        scope.launch {
            authService.signUp(trimmedName, trimmedEmail, password)
                .onSuccess {
                    isLoading = false
                    onAuthFlowBusyChanged(false)
                    onSignUpSuccess()
                }
                .onFailure { err ->
                    isLoading = false
                    onAuthFlowBusyChanged(false)
                    errorMessage = err.message ?: "Unable to create account."
                }
        }
    }

    fun submitGoogleSignUp() {
        if (anyLoading) return
        focusManager.clearFocus()
        isGoogleLoading = true
        errorMessage = null
        onAuthFlowBusyChanged(true)
        scope.launch {
            authService.signInWithGoogle(context)
                .onSuccess { signedIn ->
                    isGoogleLoading = false
                    onAuthFlowBusyChanged(false)
                    if (signedIn) {
                        onSignUpSuccess()
                    }
                }
                .onFailure { err ->
                    isGoogleLoading = false
                    onAuthFlowBusyChanged(false)
                    errorMessage = err.message ?: "Google Sign-In failed. Please try again."
                }
        }
    }

    fun submitAppleSignUp() {
        if (anyLoading) return
        focusManager.clearFocus()
        isAppleLoading = true
        errorMessage = null
        onAuthFlowBusyChanged(true)
        scope.launch {
            authService.signInWithApple(context)
                .onSuccess { signedIn ->
                    isAppleLoading = false
                    onAuthFlowBusyChanged(false)
                    if (signedIn) {
                        onSignUpSuccess()
                    }
                }
                .onFailure { err ->
                    isAppleLoading = false
                    onAuthFlowBusyChanged(false)
                    errorMessage = err.message ?: "Apple Sign-In failed. Please try again."
                }
        }
    }

    AuthPageShell(
        title = "Create VIEW1ON Account",
        subtitle = "Sign up with email, Google, or Apple to publish videos, Shorts, and build your channel."
    ) {
        OutlinedTextField(
            value = fullName,
            onValueChange = {
                fullName = it
                if (errorMessage != null) errorMessage = null
            },
            label = { Text("Full Name") },
            leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null) },
            singleLine = true,
            enabled = !anyLoading,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                imeAction = ImeAction.Next
            ),
            keyboardActions = KeyboardActions(
                onNext = { focusManager.moveFocus(FocusDirection.Down) }
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("signup_fullname_input")
        )

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = email,
            onValueChange = {
                email = it
                if (errorMessage != null) errorMessage = null
            },
            label = { Text("Email Address") },
            leadingIcon = { Icon(Icons.Filled.Email, contentDescription = null) },
            singleLine = true,
            enabled = !anyLoading,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Next
            ),
            keyboardActions = KeyboardActions(
                onNext = { focusManager.moveFocus(FocusDirection.Down) }
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("signup_email_input")
        )

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = password,
            onValueChange = {
                password = it
                if (errorMessage != null) errorMessage = null
            },
            label = { Text("Password") },
            leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null) },
            trailingIcon = {
                IconButton(
                    onClick = { passwordVisible = !passwordVisible },
                    modifier = Modifier.testTag("signup_password_visibility_toggle")
                ) {
                    Icon(
                        imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = if (passwordVisible) "Hide password" else "Show password"
                    )
                }
            },
            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            singleLine = true,
            enabled = !anyLoading,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Next
            ),
            keyboardActions = KeyboardActions(
                onNext = { focusManager.moveFocus(FocusDirection.Down) }
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("signup_password_input")
        )

        val strengthLabel = remember(password) { SecuritySanitizer.passwordStrengthLabel(password) }
        if (strengthLabel.isNotEmpty()) {
            Text(
                text = "Password strength: $strengthLabel (min 8 chars, letters + number/symbol)",
                style = MaterialTheme.typography.labelSmall,
                color = if (strengthLabel == "Weak") {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, start = 4.dp)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = confirmPassword,
            onValueChange = {
                confirmPassword = it
                if (errorMessage != null) errorMessage = null
            },
            label = { Text("Confirm Password") },
            leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null) },
            trailingIcon = {
                IconButton(
                    onClick = { confirmPasswordVisible = !confirmPasswordVisible },
                    modifier = Modifier.testTag("signup_confirm_password_visibility_toggle")
                ) {
                    Icon(
                        imageVector = if (confirmPasswordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = if (confirmPasswordVisible) "Hide confirm password" else "Show confirm password"
                    )
                }
            },
            visualTransformation = if (confirmPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            singleLine = true,
            enabled = !anyLoading,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(
                onDone = { submitSignUp() }
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("signup_confirm_password_input")
        )

        Spacer(modifier = Modifier.height(16.dp))

        if (errorMessage != null) {
            AuthFeedbackCard(
                message = errorMessage ?: "",
                isError = true,
                testTag = "signup_error_banner"
            )
            Spacer(modifier = Modifier.height(14.dp))
        }

        Button(
            onClick = { submitSignUp() },
            enabled = !anyLoading,
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("create_account_button")
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    color = Color.White,
                    strokeWidth = 2.dp
                )
            } else {
                Text(
                    text = "Create Account",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color.White
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        AuthOrDivider()

        Spacer(modifier = Modifier.height(14.dp))

        GoogleContinueButton(
            isLoading = isGoogleLoading,
            enabled = !anyLoading,
            testTag = "signup_google_signin_button",
            onClick = { submitGoogleSignUp() }
        )

        Spacer(modifier = Modifier.height(10.dp))

        AppleContinueButton(
            isLoading = isAppleLoading,
            enabled = !anyLoading,
            testTag = "signup_apple_signin_button",
            onClick = { submitAppleSignUp() }
        )

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Existing account?",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(
                onClick = onNavigateToLogin,
                enabled = !anyLoading,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("go_to_login_link")
            ) {
                Text(
                    text = "Login",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                )
            }
        }
    }
}

@Composable
fun ForgotPasswordScreen(
    authService: AuthService,
    onBackToLogin: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    var email by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var successMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun submitReset() {
        val trimmedEmail = email.trim()
        if (!isValidEmailAddress(trimmedEmail)) {
            errorMessage = "Please enter a valid email address."
            successMessage = null
            return
        }
        focusManager.clearFocus()
        isLoading = true
        errorMessage = null
        successMessage = null
        scope.launch {
            authService.sendPasswordReset(trimmedEmail)
                .onSuccess {
                    isLoading = false
                    successMessage = "Password reset email sent to $trimmedEmail. Check your inbox or spam folder."
                }
                .onFailure { err ->
                    isLoading = false
                    errorMessage = err.message ?: "Failed to send password reset email."
                }
        }
    }

    AuthPageShell(
        title = "Reset Your Password",
        subtitle = "Enter the email linked to your VIEW1ON account and we will send you a reset link."
    ) {
        OutlinedTextField(
            value = email,
            onValueChange = {
                email = it
                if (errorMessage != null) errorMessage = null
                if (successMessage != null) successMessage = null
            },
            label = { Text("Email Address") },
            leadingIcon = { Icon(Icons.Filled.Email, contentDescription = null) },
            singleLine = true,
            enabled = !isLoading,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(
                onDone = { submitReset() }
            ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("forgot_email_input")
        )

        Spacer(modifier = Modifier.height(16.dp))

        if (successMessage != null) {
            AuthFeedbackCard(
                message = successMessage ?: "",
                isError = false,
                testTag = "forgot_success_banner"
            )
            Spacer(modifier = Modifier.height(14.dp))
        }

        if (errorMessage != null) {
            AuthFeedbackCard(
                message = errorMessage ?: "",
                isError = true,
                testTag = "forgot_error_banner"
            )
            Spacer(modifier = Modifier.height(14.dp))
        }

        Button(
            onClick = { submitReset() },
            enabled = !isLoading,
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("send_reset_email_button")
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    color = Color.White,
                    strokeWidth = 2.dp
                )
            } else {
                Text(
                    text = "Send Password Reset Email",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color.White
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        OutlinedButton(
            onClick = onBackToLogin,
            enabled = !isLoading,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("back_to_login_button")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Back to Login",
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

@Composable
private fun AuthPageShell(
    title: String,
    subtitle: String,
    content: @Composable () -> Unit
) {
    val bgBrush = Brush.verticalGradient(
        colors = listOf(
            MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
            MaterialTheme.colorScheme.background,
            MaterialTheme.colorScheme.background
        )
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgBrush)
            .safeDrawingPadding()
            .imePadding()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            View1onBrandLogo(large = true)

            Spacer(modifier = Modifier.height(20.dp))

            Surface(
                shape = RoundedCornerShape(24.dp),
                tonalElevation = 2.dp,
                shadowElevation = 2.dp,
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(22.dp))

                    content()
                }
            }
        }
    }
}

@Composable
private fun AuthFeedbackCard(
    message: String,
    isError: Boolean,
    testTag: String
) {
    val containerColor = if (isError) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val contentColor = if (isError) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = containerColor),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (isError) Icons.Filled.ErrorOutline else Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = message,
                color = contentColor,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
private fun AuthOrDivider() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.outlineVariant
        )
        Text(
            text = "OR",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp)
        )
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.outlineVariant
        )
    }
}

@Composable
private fun GoogleContinueButton(
    isLoading: Boolean,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .testTag(testTag)
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp
            )
        } else {
            GoogleGIcon(modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = "Continue with Google",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
            )
        }
    }
}

@Composable
private fun GoogleGIcon(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val strokeWidth = size.minDimension * 0.21f
        val inset = strokeWidth / 2f
        val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
        val topLeft = Offset(inset, inset)
        val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Butt)

        // Google "G" brand arcs
        drawArc(
            color = Color(0xFFEA4335),
            startAngle = 205f,
            sweepAngle = 115f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = stroke
        )
        drawArc(
            color = Color(0xFFFBBC05),
            startAngle = 140f,
            sweepAngle = 65f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = stroke
        )
        drawArc(
            color = Color(0xFF34A853),
            startAngle = 45f,
            sweepAngle = 95f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = stroke
        )
        drawArc(
            color = Color(0xFF4285F4),
            startAngle = -5f,
            sweepAngle = 52f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = stroke
        )
        drawLine(
            color = Color(0xFF4285F4),
            start = Offset(size.width * 0.50f, size.height * 0.50f),
            end = Offset(size.width - inset * 0.45f, size.height * 0.50f),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Butt
        )
    }
}

@Composable
private fun AppleContinueButton(
    isLoading: Boolean,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val container = MaterialTheme.colorScheme.onBackground
    val content = MaterialTheme.colorScheme.background

    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = container,
            contentColor = content,
            disabledContainerColor = container.copy(alpha = 0.5f),
            disabledContentColor = content.copy(alpha = 0.7f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .testTag(testTag)
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                color = content,
                strokeWidth = 2.dp
            )
        } else {
            AppleLogoIcon(
                tint = content,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = "Continue with Apple",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
            )
        }
    }
}

@Composable
private fun AppleLogoIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        // Top leaf
        val leafPath = Path().apply {
            moveTo(w * 0.52f, h * 0.25f)
            cubicTo(w * 0.51f, h * 0.14f, w * 0.59f, h * 0.06f, w * 0.69f, h * 0.05f)
            cubicTo(w * 0.70f, h * 0.16f, w * 0.62f, h * 0.25f, w * 0.52f, h * 0.25f)
            close()
        }
        drawPath(path = leafPath, color = tint)

        // Apple body silhouette with right bite
        val bodyPath = Path().apply {
            moveTo(w * 0.85f, h * 0.37f)
            cubicTo(w * 0.78f, h * 0.28f, w * 0.66f, h * 0.27f, w * 0.58f, h * 0.30f)
            cubicTo(w * 0.53f, h * 0.32f, w * 0.49f, h * 0.32f, w * 0.44f, h * 0.30f)
            cubicTo(w * 0.34f, h * 0.26f, w * 0.21f, h * 0.29f, w * 0.16f, h * 0.41f)
            cubicTo(w * 0.09f, h * 0.57f, w * 0.17f, h * 0.84f, w * 0.30f, h * 0.94f)
            cubicTo(w * 0.36f, h * 0.98f, w * 0.42f, h * 0.94f, w * 0.50f, h * 0.94f)
            cubicTo(w * 0.58f, h * 0.94f, w * 0.63f, h * 0.98f, w * 0.70f, h * 0.94f)
            cubicTo(w * 0.78f, h * 0.88f, w * 0.84f, h * 0.79f, w * 0.88f, h * 0.69f)
            cubicTo(w * 0.76f, h * 0.63f, w * 0.74f, h * 0.46f, w * 0.85f, h * 0.37f)
            close()
        }
        drawPath(path = bodyPath, color = tint)
    }
}

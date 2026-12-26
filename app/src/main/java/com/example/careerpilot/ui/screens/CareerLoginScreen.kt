package com.example.careerpilot.ui.screens

import androidx.activity.compose.BackHandler
import kotlinx.coroutines.launch
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R

private val LoginWhite = Color(0xFFF8FAFC)
private val LoginSecondary = Color(0xFFC8D4E4)
private val LoginBlue = Color(0xFF1647DB)
private val LoginError = Color(0xFFFFB4AB)
private val LoginGlass = Color(0xCC1E2B40)
private val LoginOutline = Color(0xFF718198)

private enum class LoginMode { Chooser, SignIn, SignUp }

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun CareerLoginScreen(
    loading: Boolean,
    onEmailSignIn: (String, String) -> Unit,
    onEmailSignUp: (String, String, String) -> Unit,
    onGoogleSignIn: () -> Unit,
    onContinueLocal: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onRequestReset: (suspend (String) -> String?)? = null
) {
    var resetOpen by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf(LoginMode.Chooser) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var emailError by remember { mutableStateOf<String?>(null) }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var nameError by remember { mutableStateOf<String?>(null) }
    val focusManager = LocalFocusManager.current

    fun changeMode(target: LoginMode) {
        focusManager.clearFocus()
        mode = target
        nameError = null
        emailError = null
        passwordError = null
        password = ""
        visible = false
    }

    fun submit() {
        if (loading) return
        val emailClean = email.trim()
        val passwordClean = password
        val nameClean = name.trim()
        nameError = if (mode == LoginMode.SignUp && nameClean.isBlank()) "Please enter your name" else null
        emailError = when {
            emailClean.isBlank() -> "Email is required"
            !emailClean.contains("@") || !emailClean.contains(".") -> "Please enter a valid email address"
            else -> null
        }
        passwordError = when {
            passwordClean.isBlank() -> "Password is required"
            passwordClean.length < 6 -> "Password must be at least 6 characters"
            else -> null
        }
        if (nameError == null && emailError == null && passwordError == null) {
            focusManager.clearFocus()
            if (mode == LoginMode.SignUp) onEmailSignUp(nameClean, emailClean, passwordClean)
            else if (mode == LoginMode.SignIn) onEmailSignIn(emailClean, passwordClean)
        }
    }

    if (resetOpen && onRequestReset != null) {
        PasswordResetDialog(email, onRequestReset) { resetOpen = false }
    }

    BackHandler(enabled = mode != LoginMode.Chooser && !loading) { changeMode(LoginMode.Chooser) }
    Box(modifier.fillMaxSize().background(Color(0xFF09122A)).semantics { testTagsAsResourceId = true }) {
        Image(painterResource(R.drawable.career_login_compass), contentDescription = null,
            modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color(0x45040A16),
                    .45f to Color(0x18040A16),
                    .66f to Color(0x88040A16),
                    1f to Color(0xF4040A16)
                )
            )
        )

        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
            val viewportHeight = maxHeight
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .heightIn(min = viewportHeight).padding(horizontal = 24.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.fillMaxWidth()) {
                        IconButton(
                            onClick = { if (mode == LoginMode.Chooser) onBack() else changeMode(LoginMode.Chooser) },
                            enabled = !loading,
                            modifier = Modifier.align(Alignment.CenterStart)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = LoginWhite)
                        }
                    }
                    LoginBrand()
                    if (mode != LoginMode.Chooser) Spacer(Modifier.height(24.dp))
                }
                if (mode == LoginMode.Chooser) {
                    Column(
                        Modifier.fillMaxWidth().padding(top = 68.dp, bottom = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            "Build your next move.",
                            fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold,
                            fontSize = 25.sp, lineHeight = 31.sp, letterSpacing = (-.45).sp,
                            textAlign = TextAlign.Center, color = LoginWhite
                        )
                        Text(
                            "Assess skills, prepare for interviews, and organize your career plan.",
                            color = LoginSecondary, textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(Modifier.height(4.dp))
                        if (loading) CircularProgressIndicator(
                            Modifier.size(26.dp).testTag("career_login_loading"), color = LoginWhite, strokeWidth = 2.dp)
                        OutlinedButton(
                            onClick = onGoogleSignIn,
                            enabled = !loading,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("google_signin_button"),
                            shape = RoundedCornerShape(28.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = LoginGlass, contentColor = LoginWhite,
                                disabledContainerColor = LoginGlass, disabledContentColor = LoginSecondary
                            ),
                            border = BorderStroke(1.dp, LoginOutline)
                        ) {
                            Icon(Icons.Default.AccountCircle, contentDescription = null, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(9.dp))
                            Text("Continue with Google", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                        }
                        Button(
                            onClick = { changeMode(LoginMode.SignIn) }, enabled = !loading,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("auth_email_method"),
                            shape = RoundedCornerShape(28.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = LoginWhite, contentColor = Color(0xFF111C35),
                                disabledContainerColor = LoginSecondary, disabledContentColor = Color(0xFF46536A))
                        ) {
                            Icon(Icons.Default.Email, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(9.dp))
                            Text("Continue with email", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                        }
                        TextButton(
                            onClick = { changeMode(LoginMode.SignUp) }, enabled = !loading,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("career_login_create"),
                            colors = ButtonDefaults.textButtonColors(contentColor = LoginWhite)
                        ) { Text("Create account", fontWeight = FontWeight.SemiBold) }
                        HorizontalDivider(color = LoginOutline.copy(alpha = .45f))
                        TextButton(
                            onClick = onContinueLocal, enabled = !loading,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("career_login_local"),
                            colors = ButtonDefaults.textButtonColors(contentColor = LoginSecondary)
                        ) { Text("Continue on this device", fontWeight = FontWeight.Medium) }
                        Text(
                            "Sign-in is optional for your local profile. Cloud features require an account.",
                            style = MaterialTheme.typography.bodySmall, color = LoginSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    Surface(
                        color = Color(0xF0162235), shape = RoundedCornerShape(24.dp),
                        border = BorderStroke(1.dp, LoginOutline.copy(alpha = .7f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(9.dp)
                        ) {
                            Text(if (mode == LoginMode.SignUp) "Create your account" else "Welcome back",
                                color = LoginWhite, fontSize = 23.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold,
                                letterSpacing = (-.35).sp)
                            Text(if (mode == LoginMode.SignUp) "Use your email to create a Career Hub account." else "Sign in with your email and password.",
                                color = LoginSecondary, style = MaterialTheme.typography.bodyMedium)
                            if (mode == LoginMode.SignUp) {
                                OutlinedTextField(
                                    value = name, onValueChange = { name = it; if (it.isNotBlank()) nameError = null },
                                    label = { Text("Your Full Name") }, singleLine = true, enabled = !loading,
                                    isError = nameError != null,
                                    supportingText = if (nameError != null) { { Text(nameError!!, color = LoginError) } } else null,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Next),
                                    colors = loginFieldColors(), shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth().testTag("auth_name_field")
                                )
                            }
                            OutlinedTextField(
                                value = email, onValueChange = { email = it; if (it.isNotBlank()) emailError = null },
                                label = { Text("Email Address") }, singleLine = true, enabled = !loading,
                                isError = emailError != null,
                                supportingText = if (emailError != null) { { Text(emailError!!, color = LoginError) } } else null,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                                colors = loginFieldColors(), shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().testTag("auth_email_field")
                            )
                            OutlinedTextField(
                                value = password, onValueChange = { password = it; if (it.isNotBlank()) passwordError = null },
                                label = { Text("Password") }, singleLine = true, enabled = !loading,
                                isError = passwordError != null,
                                supportingText = if (passwordError != null) { { Text(passwordError!!, color = LoginError) } } else null,
                                visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { visible = !visible }, enabled = !loading) {
                                        Icon(if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                            contentDescription = if (visible) "Hide password" else "Show password", tint = LoginSecondary)
                                    }
                                },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                                colors = loginFieldColors(), shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().testTag("auth_password_field")
                            )
                            Button(
                                onClick = ::submit, enabled = !loading,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("email_auth_submit_button"),
                                shape = RoundedCornerShape(26.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = LoginBlue, contentColor = LoginWhite,
                                    disabledContainerColor = LoginGlass, disabledContentColor = LoginSecondary)
                            ) {
                                if (loading) {
                                    CircularProgressIndicator(Modifier.size(24.dp), color = LoginWhite, strokeWidth = 2.dp)
                                } else {
                                    Text(if (mode == LoginMode.SignUp) "Create Free Account" else "Sign In",
                                        fontWeight = FontWeight.SemiBold)
                                }
                            }
                            if (mode == LoginMode.SignIn && onRequestReset != null) {
                                TextButton(
                                    onClick = { focusManager.clearFocus(); resetOpen = true },
                                    enabled = !loading,
                                    modifier = Modifier.fillMaxWidth().testTag("forgot_password"),
                                    colors = ButtonDefaults.textButtonColors(contentColor = LoginWhite)
                                ) { Text("Forgot password?") }
                            }
                            TextButton(
                                onClick = { changeMode(if (mode == LoginMode.SignUp) LoginMode.SignIn else LoginMode.SignUp) },
                                enabled = !loading, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                colors = ButtonDefaults.textButtonColors(contentColor = LoginWhite)
                            ) {
                                Text(if (mode == LoginMode.SignUp) "Already have an account? Sign in" else "New here? Create account")
                            }
                            TextButton(
                                onClick = { changeMode(LoginMode.Chooser) }, enabled = !loading,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                colors = ButtonDefaults.textButtonColors(contentColor = LoginSecondary)
                            ) { Text("Other sign-in options") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LoginBrand() {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(58.dp).clip(RoundedCornerShape(18.dp)).background(LoginBlue), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_editorial_growth), contentDescription = null,
                tint = LoginWhite, modifier = Modifier.size(39.dp))
        }
        Text("Career Hub", modifier = Modifier.testTag("career_login_heading"),
            color = LoginWhite, fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold,
            fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-.6).sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun loginFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = LoginWhite, unfocusedTextColor = LoginWhite, disabledTextColor = LoginSecondary,
    focusedBorderColor = Color(0xFFADC5FF), unfocusedBorderColor = LoginOutline,
    focusedLabelColor = Color(0xFFADC5FF), unfocusedLabelColor = LoginSecondary,
    errorBorderColor = LoginError, errorLabelColor = LoginError, errorSupportingTextColor = LoginError,
    cursorColor = LoginWhite
)

@Composable
internal fun PasswordResetDialog(
    initialAddress: String,
    request: suspend (String) -> String?,
    onClose: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var address by remember { mutableStateOf(initialAddress.trim()) }
    var sending by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Reset password") },
        text = {
            if (sent) {
                Text("If the address is eligible, check your inbox for a reset link.")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Use the email address you registered with Career Hub.")
                    OutlinedTextField(
                        value = address, onValueChange = { address = it; error = null },
                        singleLine = true, enabled = !sending, isError = error != null,
                        label = { Text("Email address") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        modifier = Modifier.fillMaxWidth().testTag("reset_address")
                    )
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = {
            if (sent) TextButton(onClick = onClose) { Text("Done") }
            else TextButton(
                enabled = !sending && address.isNotBlank(),
                modifier = Modifier.testTag("send_reset_link"),
                onClick = {
                    if (!sending) {
                        sending = true
                        scope.launch {
                            try {
                                error = request(address.trim())
                                sent = error == null
                            } finally {
                                sending = false
                            }
                        }
                    }
                }
            ) { Text(if (sending) "Requesting…" else "Send reset link") }
        },
        dismissButton = {
            if (!sent) TextButton(onClick = onClose) { Text("Close") }
        }
    )
}

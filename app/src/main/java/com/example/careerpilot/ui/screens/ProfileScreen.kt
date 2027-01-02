package com.example.careerpilot.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.careerpilot.data.repository.BenchmarkCatalog
import com.example.careerpilot.ui.animation.*
import com.example.careerpilot.ui.components.*
import com.example.careerpilot.ui.theme.*
import com.example.careerpilot.ui.viewmodel.CareerViewModel

@Composable
fun ProfileScreen(
    viewModel: CareerViewModel,
    modifier: Modifier = Modifier,
    onOpenAuth: () -> Unit = {}
) {
    val storedProfile by viewModel.userProfile.collectAsState()
    val authUser by viewModel.authUserState.collectAsState()
    val profileOwner = viewModel.profileOwnerFor(authUser)
    val profile = storedProfile?.takeIf { it.id == profileOwner }
    val syncStatus by viewModel.cloudSyncStatus.collectAsState()
    val savingProfile by viewModel.isSavingProfile.collectAsState()

    var fullName by remember(profileOwner, profile) { mutableStateOf(profile?.fullName ?: "") }
    var headline by remember(profileOwner, profile) { mutableStateOf(profile?.headline ?: "") }
    var bio by remember(profileOwner, profile) { mutableStateOf(profile?.bio ?: "") }
    var location by remember(profileOwner, profile) { mutableStateOf(profile?.location ?: "") }
    var education by remember(profileOwner, profile) { mutableStateOf(profile?.education ?: "") }
    var expYears by remember(profileOwner, profile) { mutableStateOf(profile?.experienceYears?.toString() ?: "") }
    var targetRole by remember(profileOwner, profile) { mutableStateOf(profile?.targetRole ?: "") }
    var targetIndustry by remember(profileOwner, profile) { mutableStateOf(profile?.targetIndustry ?: "") }
    var targetSalary by remember(profileOwner, profile) { mutableStateOf(profile?.targetSalary ?: "") }
    var targetCompanyTier by remember(profileOwner, profile) { mutableStateOf(profile?.targetCompanyTier ?: "") }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("profile_screen_list")
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column {
                Text(
                    text = "Career Profile & Calibration",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (profileOwner == null) "Sign in to save profile details on this cloud-configured installation."
                        else "Set your background and career target objectives",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
        }

        // Firebase Auth & Cloud Firestore Persistence Hero
        item {
            AnimatedGlowingGlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("firebase_auth_firestore_card"),
                backgroundColor = BgSurfaceElevated
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (authUser.isAuthenticated) SuccessGreen.copy(alpha = 0.15f) else PrimaryBlue.copy(alpha = 0.15f))
                                .border(1.dp, if (authUser.isAuthenticated) SuccessGreen else PrimaryBlueGlow, RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (authUser.isAuthenticated) Icons.Default.CloudDone else Icons.Default.Person,
                                contentDescription = null,
                                tint = if (authUser.isAuthenticated) SuccessGreen else PrimaryBlueGlow,
                                modifier = Modifier.size(24.dp)
                            )
                        }

                        Column {
                            StatusBadge(
                                text = if (authUser.isAuthenticated) "ACCOUNT ACTIVE" else "ACCOUNT & SYNC",
                                statusType = if (authUser.isAuthenticated) "success" else "primary"
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (authUser.isAuthenticated) (authUser.displayName ?: "Engineer") else "Sign In to Career Hub",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Text(
                                text = if (authUser.isAuthenticated) (authUser.email ?: "") else "Sync skills, applications and interview notes",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                                fontSize = 11.sp
                            )
                        }
                    }

                    if (authUser.isAuthenticated) {
                        OutlinedButton(
                            onClick = { viewModel.signOut() },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = DangerRed),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("Sign Out", fontSize = 11.sp)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (!authUser.isAuthenticated) {
                    Text(
                        text = "You are working on this device. Sign in if you want to connect a cloud account.",
                        style = MaterialTheme.typography.bodyMedium, color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = onOpenAuth,
                        colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("profile_open_auth")
                    ) {
                        Text("Sign in or create account", fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    // Authenticated state: sync controls
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Cloud Firestore Persistence:",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = AccentCyan
                            )
                            Text(
                                text = syncStatus.syncStatus,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }

                        Button(
                            onClick = { viewModel.triggerCloudSync() },
                            colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.testTag("firestore_sync_button")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                if (syncStatus.isSyncing) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), color = TextPrimary, strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Sync Now", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }

        // 1-Click Career Starter Presets
        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("career_starter_presets_card"),
                borderColor = AccentCyan.copy(alpha = 0.4f),
                backgroundColor = BgSurfaceElevated
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Career Target Presets",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = PrimaryBlueLighter
                        )
                        Text(
                            text = if (authUser.isAuthenticated)
                                "Quickly calibrate profile, skills, roadmap and projects for a target discipline"
                            else "Career presets require a signed-in workspace. You can enter your local profile manually.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                val presets = listOf(
                    "Full Stack Engineer",
                    "Android Mobile Engineer",
                    "AI / Machine Learning Engineer",
                    "DevOps / Cloud Architect"
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    presets.forEach { presetRole ->
                        val isSelected = targetRole.equals(presetRole, ignoreCase = true)
                        Surface(
                            onClick = {
                                viewModel.applyCareerStarterTemplate(presetRole)
                            },
                            enabled = authUser.isAuthenticated,
                            color = if (isSelected) PrimaryBlue.copy(alpha = 0.2f) else BgCard,
                            shape = RoundedCornerShape(10.dp),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (isSelected) PrimaryBlueGlow else BorderSubtle
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = presetRole,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isSelected) PrimaryBlueGlow else TextPrimary
                                    )
                                    Text(
                                        text = if (isSelected) "Active Profile Trajectory" else "Tap to apply preset",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isSelected) SuccessGreen else TextMuted
                                    )
                                }
                                Text(
                                    text = if (isSelected) "Active" else "Apply",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) SuccessGreen else PrimaryBlueLighter
                                )
                            }
                        }
                    }
                }
            }
        }

        // 1. Personal Information Card
        item {
            var showSavedFeedback by remember { mutableStateOf(false) }

            GlassCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeader(
                    title = "Personal Information",
                    subtitle = "Profile identity and public summary"
                )
                Spacer(modifier = Modifier.height(14.dp))

                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it },
                    label = { Text("Full Name") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PrimaryBlue,
                        unfocusedBorderColor = BorderSubtle,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("profile_fullname_input")
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = headline,
                    onValueChange = { headline = it },
                    label = { Text("Professional Headline") },
                    placeholder = { Text("e.g. Senior Backend & Distributed Systems Engineer") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PrimaryBlue,
                        unfocusedBorderColor = BorderSubtle,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("profile_headline_input")
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = bio,
                    onValueChange = { bio = it },
                    label = { Text("Executive Summary / Bio") },
                    minLines = 3,
                    maxLines = 6,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PrimaryBlue,
                        unfocusedBorderColor = BorderSubtle,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("profile_bio_input")
                )
            }
        }

        // 2. Education & Background Card
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeader(
                    title = "Education & Background",
                    subtitle = "Credentials, industry tenure, and location"
                )
                Spacer(modifier = Modifier.height(14.dp))

                OutlinedTextField(
                    value = education,
                    onValueChange = { education = it },
                    label = { Text("Education / Highest Degree") },
                    placeholder = { Text("e.g. B.S. in Computer Science") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PrimaryBlue,
                        unfocusedBorderColor = BorderSubtle,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("profile_education_input")
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = expYears,
                        onValueChange = { expYears = it },
                        label = { Text("Experience (Years)") },
                        placeholder = { Text("e.g. 4.5") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = PrimaryBlue,
                            unfocusedBorderColor = BorderSubtle,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier.weight(1f).testTag("profile_experience_input")
                    )
                    OutlinedTextField(
                        value = location,
                        onValueChange = { location = it },
                        label = { Text("Location") },
                        placeholder = { Text("e.g. Remote / US") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = PrimaryBlue,
                            unfocusedBorderColor = BorderSubtle,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier.weight(1f).testTag("profile_location_input")
                    )
                }
            }
        }

        // 3. Career Target Preferences Card
        item {

            GlassCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeader(
                    title = "Target Career Preferences",
                    subtitle = "Target role, compensation, and company tier"
                )
                Spacer(modifier = Modifier.height(14.dp))

                OutlinedTextField(
                    value = targetRole,
                    onValueChange = { targetRole = it },
                    label = { Text("Target Engineering Role") },
                    placeholder = { Text("e.g. Full Stack Engineer") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PrimaryBlue,
                        unfocusedBorderColor = BorderSubtle,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_target_role_input")
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = targetIndustry,
                    onValueChange = { targetIndustry = it },
                    label = { Text("Target Industry") },
                    placeholder = { Text("e.g. FinTech / Enterprise SaaS / AI") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PrimaryBlue,
                        unfocusedBorderColor = BorderSubtle,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("profile_industry_input")
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = targetSalary,
                        onValueChange = { targetSalary = it },
                        label = { Text("Target Comp Range") },
                        placeholder = { Text("e.g. $160K - $190K") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = PrimaryBlue,
                            unfocusedBorderColor = BorderSubtle,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier.weight(1f).testTag("profile_salary_input")
                    )

                    OutlinedTextField(
                        value = targetCompanyTier,
                        onValueChange = { targetCompanyTier = it },
                        label = { Text("Company Tier") },
                        placeholder = { Text("e.g. Series B+ / Tier-1") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = PrimaryBlue,
                            unfocusedBorderColor = BorderSubtle,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier.weight(1f).testTag("profile_company_tier_input")
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = {
                        val parsedYears = expYears.toFloatOrNull()?.takeIf { it.isFinite() && it >= 0f } ?: 0f
                        viewModel.updateProfile(
                            fullName = fullName.trim(),
                            headline = headline.trim(),
                            bio = bio.trim(),
                            location = location.trim(),
                            education = education.trim(),
                            experienceYears = parsedYears,
                            targetRole = targetRole.trim(),
                            targetIndustry = targetIndustry.trim(),
                            targetSalary = targetSalary.trim(),
                            targetCompanyTier = targetCompanyTier.trim(),
                            expectedOwner = profileOwner
                        )
                    },
                    enabled = profileOwner != null && !savingProfile,
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("save_profile_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        if (savingProfile) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (savingProfile) "Saving…" else "Save Profile & Recalibrate",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Trust, Privacy & Security Controls
        item {
            var showPasswordDialog by remember { mutableStateOf(false) }
            var showDeleteDialog by remember { mutableStateOf(false) }
            var showDataControlsDialog by remember { mutableStateOf(false) }

            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("trust_security_controls_card")
            ) {
                SectionHeader(
                    title = "Trust & Security Controls",
                    subtitle = "Account settings, connected accounts, privacy, and data governance"
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Account Settings Row
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Change Password
                    Surface(
                        onClick = { showPasswordDialog = true },
                        shape = RoundedCornerShape(10.dp),
                        color = BgSurfaceElevated,
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("change_password_item")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Default.Lock, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(20.dp))
                                Column {
                                    Text("Password management", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                                    Text("Not available in this build", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                                }
                            }
                            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = TextMuted)
                        }
                    }

                    // Connected Accounts
                    Surface(
                        onClick = { showDataControlsDialog = true },
                        shape = RoundedCornerShape(10.dp),
                        color = BgSurfaceElevated,
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("connected_accounts_item")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Default.Link, contentDescription = null, tint = PrimaryBlue, modifier = Modifier.size(20.dp))
                                Column {
                                    Text("Connected Accounts", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                                    Text(
                                        text = if (authUser.isAuthenticated) "Firebase account signed in" else "No third-party accounts connected",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                }
                            }
                            StatusBadge(text = if (authUser.isAuthenticated) "LINKED" else "OFFLINE", statusType = if (authUser.isAuthenticated) "success" else "neutral")
                        }
                    }

                    // Privacy & Data Controls
                    Surface(
                        onClick = { showDataControlsDialog = true },
                        shape = RoundedCornerShape(10.dp),
                        color = BgSurfaceElevated,
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("data_controls_item")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Default.Security, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(20.dp))
                                Column {
                                    Text("Privacy & Data Controls", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                                    Text("Local Room database and cloud sync policies", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                                }
                            }
                            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = TextMuted)
                        }
                    }

                    // Delete Account
                    Surface(
                        onClick = { showDeleteDialog = true },
                        shape = RoundedCornerShape(10.dp),
                        color = DangerRed.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, DangerRed.copy(alpha = 0.3f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("delete_account_item")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = DangerRed, modifier = Modifier.size(20.dp))
                                Column {
                                    Text("Account deletion", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = DangerRed)
                                    Text("Not available in this build", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                                }
                            }
                            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = DangerRed)
                        }
                    }
                }
            }

            if (showPasswordDialog) {
                if (authUser.isAuthenticated && !authUser.email.isNullOrBlank()) {
                    key(authUser.uid) {
                        PasswordResetDialog(authUser.email.orEmpty(), viewModel.authManager::requestPasswordReset) {
                            showPasswordDialog = false
                        }
                    }
                } else {
                    AlertDialog(
                        onDismissRequest = { showPasswordDialog = false },
                        title = { Text("Password management") },
                        text = { Text("This profile has no email password. Use Forgot password on the email sign-in screen for a cloud account.") },
                        confirmButton = { TextButton(onClick = { showPasswordDialog = false }) { Text("Close") } }
                    )
                }
            }

            // Data Controls Dialog
            if (showDataControlsDialog) {
                AlertDialog(
                    onDismissRequest = { showDataControlsDialog = false },
                    title = { Text("Privacy & Data Controls", color = TextPrimary, fontWeight = FontWeight.Bold) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "Career records are stored in app-private Room storage on this device. Local storage is not a guarantee of database-level encryption.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                "Optional Firebase sync transmits supported account records when configured. Gemini-powered features can transmit the supplied input to the configured provider; offline practice does not require live AI. Signing out does not delete stored data.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = { showDataControlsDialog = false },
                            colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("Close")
                        }
                    },
                    containerColor = BgSurfaceElevated
                )
            }

            // Sign-out is not account or data deletion.
            if (showDeleteDialog) {
                AlertDialog(
                    onDismissRequest = { showDeleteDialog = false },
                    title = { Text("Account deletion unavailable") },
                    text = {
                        Text("This build does not implement end-to-end account and cloud-data deletion. Signing out does not delete your account or stored records.")
                    },
                    confirmButton = { TextButton(onClick = { showDeleteDialog = false }) { Text("Close") } }
                )
            }
        }
    }
}

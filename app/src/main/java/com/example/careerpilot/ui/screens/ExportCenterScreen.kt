package com.example.careerpilot.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.careerpilot.data.model.UserProfile
import com.example.careerpilot.data.repository.buildAtsResumeText
import com.example.careerpilot.data.repository.CheatSheetProvider
import com.example.careerpilot.ui.components.GlassCard
import com.example.careerpilot.ui.components.SectionHeader
import com.example.careerpilot.ui.components.StatusBadge
import com.example.careerpilot.ui.theme.*
import com.example.careerpilot.ui.viewmodel.CareerViewModel

@Composable
fun ExportCenterScreen(
    viewModel: CareerViewModel,
    modifier: Modifier = Modifier
) {
    val clipboardManager = LocalClipboardManager.current
    val profileState by viewModel.userProfile.collectAsState()
    val skills by viewModel.userSkills.collectAsState()
    val projects by viewModel.projects.collectAsState()
    val roadmap by viewModel.activeRoadmap.collectAsState()
    val roadmapItems by viewModel.roadmapItems.collectAsState()

    val profile = profileState ?: UserProfile(
        fullName = "",
        email = "",
        location = "",
        targetRole = "",
        bio = "",
        education = ""
    )

    var draftFullName by remember(profile.id, profile.fullName) { mutableStateOf(profile.fullName) }
    var draftHeadline by remember(profile.id, profile.headline) { mutableStateOf(profile.headline) }
    var draftBio by remember(profile.id, profile.bio) { mutableStateOf(profile.bio) }
    var draftLocation by remember(profile.id, profile.location) { mutableStateOf(profile.location) }
    var draftEducation by remember(profile.id, profile.education) { mutableStateOf(profile.education) }
    var draftTargetRole by remember(profile.id, profile.targetRole) { mutableStateOf(profile.targetRole) }
    val draftProfile = remember(profile, draftFullName, draftHeadline, draftBio, draftLocation, draftEducation, draftTargetRole) {
        profile.copy(
            fullName = draftFullName,
            headline = draftHeadline,
            bio = draftBio,
            location = draftLocation,
            education = draftEducation,
            targetRole = draftTargetRole
        )
    }

    var selectedTab by remember { mutableIntStateOf(0) } // 0: System Design, 1: Resume Builder, 2: Plain Text Export, 3: Roadmap Export
    val tabTitles = listOf("System Design Cheats", "Resume Builder", "Plain Text Export", "Roadmap Export")
    var copiedMessage by remember { mutableStateOf<String?>(null) }

    val cheatSheets = CheatSheetProvider.CHEAT_SHEETS

    // Resume output is built only from user-entered profile, skills and portfolio data.
    val atsPlainText = remember(draftProfile, skills, projects) {
        buildAtsResumeText(draftProfile, skills, projects)
    }

    // Roadmap Export text
    val roadmapExportText = remember(profile, roadmap, roadmapItems) {
        buildString {
            appendLine("# CAREER PILOT - PERSONALIZED ROADMAP")
            appendLine("Target Role: ${profile.targetRole}")
            val progressVal = roadmap?.progressPercent?.toInt() ?: 0
            appendLine("Overall Progress: $progressVal%")
            appendLine()
            appendLine("## MILESTONES & PHASES")
            roadmapItems.forEach { item ->
                val status = if (item.isCompleted) "[X]" else "[ ]"
                appendLine("$status Phase ${item.phaseNumber}: ${item.title} (${item.estimatedHours}h)")
                appendLine("    Description: ${item.description}")
            }
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header
        item {
            Column {
                Text(
                    text = "Export & Architecture Cheat Sheets",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "1-click ATS resumes, architecture blueprints & milestone cheat sheets",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Resume exports use only saved profile, skill and project data. Career Hub does not invent employers, grades, experience or achievements.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }

        // Tab Selector
        item {
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = BgCard,
                contentColor = PrimaryBlueGlow,
                indicator = { tabPositions ->
                    TabRowDefaults.SecondaryIndicator(
                        Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                        color = PrimaryBlueGlow
                    )
                }
            ) {
                tabTitles.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = {
                            selectedTab = index
                            copiedMessage = null
                        },
                        text = {
                            Text(
                                text = title,
                                fontSize = 12.sp,
                                fontWeight = if (selectedTab == index) FontWeight.Bold else FontWeight.Normal,
                                color = if (selectedTab == index) PrimaryBlueGlow else TextSecondary
                            )
                        }
                    )
                }
            }
        }

        copiedMessage?.let { msg ->
            item {
                Text(
                    text = msg,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = SuccessGreen,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SuccessGreen.copy(alpha = 0.1f), RoundedCornerShape(8.dp))
                        .padding(10.dp)
                )
            }
        }

        when (selectedTab) {
            0 -> {
                // System Design Cheat Sheets
                items(cheatSheets) { sheet ->
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = sheet.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = AccentCyan
                                )
                                Text(
                                    text = sheet.category,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AccentPurple
                                )
                            }

                            Button(
                                onClick = {
                                    val cheatText = "${sheet.title}\n\nKey Concept:\n${sheet.keyConcept}\n\nArchitecture Pattern:\n${sheet.architecturePattern}\n\nTrade-offs:\n${sheet.keyTradeoffs.joinToString("\n")}\n\nTalking Points:\n${sheet.interviewTalkingPoints.joinToString("\n")}"
                                    clipboardManager.setText(AnnotatedString(cheatText))
                                    copiedMessage = "Copied '${sheet.title}' cheat sheet to clipboard."
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue),
                                shape = RoundedCornerShape(6.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Copy", fontSize = 11.sp)
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = sheet.keyConcept,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary
                        )

                        Spacer(modifier = Modifier.height(10.dp))
                        Text("Architecture Blueprint:", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                        Text(
                            text = sheet.architecturePattern,
                            fontSize = 11.sp,
                            color = TextMuted,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(BgSurface, RoundedCornerShape(6.dp))
                                .padding(8.dp)
                        )

                        Spacer(modifier = Modifier.height(10.dp))
                        Text("Interview Talking Points:", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = SuccessGreen)
                        sheet.interviewTalkingPoints.forEach { point ->
                            Text(text = "• $point", fontSize = 11.sp, color = TextSecondary)
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = sheet.codeSnippetOrFormula,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = PrimaryBlueGlow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFF0D1117), RoundedCornerShape(6.dp))
                                .padding(8.dp)
                        )
                    }
                }
            }

            1 -> {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text("Resume Profile Builder", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = TextPrimary)
                        Spacer(modifier = Modifier.height(Dimens.SpaceSm))
                        Text(
                            "Edit the profile details used in your resume. Skills and projects are pulled from your saved Career Hub records.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        Spacer(modifier = Modifier.height(Dimens.SpaceMd))
                        OutlinedTextField(value = draftFullName, onValueChange = { draftFullName = it }, label = { Text("Full name") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        Spacer(modifier = Modifier.height(Dimens.SpaceSm))
                        OutlinedTextField(value = draftTargetRole, onValueChange = { draftTargetRole = it }, label = { Text("Target role") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        Spacer(modifier = Modifier.height(Dimens.SpaceSm))
                        OutlinedTextField(value = draftHeadline, onValueChange = { draftHeadline = it }, label = { Text("Professional headline") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        Spacer(modifier = Modifier.height(Dimens.SpaceSm))
                        OutlinedTextField(value = draftBio, onValueChange = { draftBio = it }, label = { Text("Professional summary") }, modifier = Modifier.fillMaxWidth(), minLines = 3)
                        Spacer(modifier = Modifier.height(Dimens.SpaceSm))
                        OutlinedTextField(value = draftLocation, onValueChange = { draftLocation = it }, label = { Text("Location") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        Spacer(modifier = Modifier.height(Dimens.SpaceSm))
                        OutlinedTextField(value = draftEducation, onValueChange = { draftEducation = it }, label = { Text("Education") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                        Spacer(modifier = Modifier.height(Dimens.SpaceMd))
                        Text(
                            "Work-history entries are not stored in this builder yet. The export will show only profile-reported experience and will not invent employers or achievements.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        Spacer(modifier = Modifier.height(Dimens.SpaceMd))
                        Button(
                            onClick = {
                                viewModel.updateProfile(
                                    draftFullName,
                                    draftHeadline,
                                    draftBio,
                                    draftLocation,
                                    draftEducation,
                                    profile.experienceYears,
                                    draftTargetRole,
                                    profile.targetIndustry,
                                    profile.targetSalary,
                                    profile.targetCompanyTier,
                                    expectedOwner = profile.id
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue)
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Save Resume Profile")
                        }
                    }
                }
            }

            2 -> {
                // Plain Text Resume Exporter
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Plain Text Resume Preview",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )

                            Button(
                                onClick = {
                                    clipboardManager.setText(AnnotatedString(atsPlainText))
                                    copiedMessage = "Copied plain-text resume draft to clipboard."
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.testTag("copy_ats_resume_button")
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Copy Resume Text")
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = atsPlainText,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            color = TextSecondary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFF0D1117), RoundedCornerShape(8.dp))
                                .padding(12.dp)
                        )
                    }
                }
            }

            3 -> {
                // Roadmap Export
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Career Roadmap Markdown Export",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )

                            Button(
                                onClick = {
                                    clipboardManager.setText(AnnotatedString(roadmapExportText))
                                    copiedMessage = "Copied career roadmap markdown to clipboard."
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.testTag("copy_roadmap_export_button")
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Copy Markdown")
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = roadmapExportText,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            color = TextSecondary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFF0D1117), RoundedCornerShape(8.dp))
                                .padding(12.dp)
                        )
                    }
                }
            }
        }
    }
}

package com.example.careerpilot.data.repository

import com.example.careerpilot.data.model.PortfolioProject
import com.example.careerpilot.data.model.UserProfile
import com.example.careerpilot.data.model.UserSkill

internal fun buildAtsResumeText(
    profile: UserProfile,
    skills: List<UserSkill>,
    projects: List<PortfolioProject>
): String {
    val sampleProjects = projects.filter { project ->
        project.repositoryUrl.contains("github.com/alexchen/", ignoreCase = true)
    }
    val userProjects = projects.filterNot { project ->
        project.repositoryUrl.contains("github.com/alexchen/", ignoreCase = true)
    }

    return buildString {
        val displayName = profile.fullName.trim().ifEmpty { "NAME NOT PROVIDED" }
        appendLine(displayName.uppercase())
        val role = profile.targetRole.trim()
        if (role.isNotEmpty() && (profile.onboardingCompleted || role != "Full Stack Engineer")) appendLine("TARGET ROLE: $role")

        val contact = listOf(profile.email, profile.location).filter { it.isNotBlank() }
        if (contact.isNotEmpty()) appendLine(contact.joinToString(" | "))
        appendLine()

        if (profile.bio.isNotBlank()) {
            appendLine("PROFESSIONAL SUMMARY")
            appendLine(profile.bio.trim())
            appendLine()
        }

        if (profile.education.isNotBlank()) {
            appendLine("EDUCATION")
            appendLine(profile.education.trim())
            appendLine()
        }

        appendLine("EXPERIENCE")
        if (profile.experienceYears > 0f) {
            appendLine("Profile-reported experience: ${profile.experienceYears} years. Detailed employment history has not been added.")
        } else {
            appendLine("No professional experience has been added.")
        }
        appendLine()

        appendLine("SKILLS")
        if (skills.isEmpty()) {
            appendLine("No skills have been added.")
        } else {
            skills.sortedByDescending { it.proficiencyLevel }.forEach { skill ->
                val evidenceLabel = if (skill.verified) "verified" else "self-reported"
                appendLine("${skill.skillName} (Level ${skill.proficiencyLevel}, $evidenceLabel)")
            }
        }
        appendLine()

        if (userProjects.isNotEmpty()) {
            appendLine("PROJECTS (user-entered; not independently verified)")
            userProjects.forEach { project ->
                appendLine(project.title)
                if (project.description.isNotBlank()) appendLine(project.description)
                if (project.technologies.isNotBlank()) appendLine("Technologies: ${project.technologies}")
                if (project.repositoryUrl.isNotBlank()) appendLine("Repository: ${project.repositoryUrl}")
                if (project.liveUrl.isNotBlank()) appendLine("Live demo: ${project.liveUrl}")
                appendLine()
            }
        }

        if (sampleProjects.isNotEmpty()) {
            appendLine("NOTE: ${sampleProjects.size} legacy starter-template project example(s) were excluded because ownership was not verified.")
        }
        appendLine("Only information currently stored in this profile, skills and project records is included. Review every detail before sharing.")
    }
}

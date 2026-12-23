package com.example.careerpilot.data.repository

import com.example.careerpilot.data.model.PortfolioProject
import com.example.careerpilot.data.model.UserProfile
import com.example.careerpilot.data.model.UserSkill
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ResumeDocumentExporterTest {
    @Test
    fun profileResumeUsesOnlySavedUserDataAndExcludesLegacyStarterProjects() {
        val profile = UserProfile(
            fullName = "Test Candidate",
            email = "candidate@example.test",
            headline = "Junior AI Engineer",
            bio = "Builds reliable AI applications.",
            location = "Coimbatore, India",
            education = "B.Tech Artificial Intelligence and Machine Learning",
            experienceYears = 0f,
            targetRole = "Full Stack Engineer",
            onboardingCompleted = false
        )
        val skills = listOf(
            UserSkill(skillName = "Kotlin", category = "Programming", proficiencyLevel = 4, verified = true),
            UserSkill(skillName = "Python", category = "Programming", proficiencyLevel = 3, verified = false)
        )
        val projects = listOf(
            PortfolioProject(
                title = "Owned Project", description = "User-entered project.",
                repositoryUrl = "https://github.com/example/owned", liveUrl = "",
                status = "completed", technologies = "Kotlin", skillsTargeted = "Android"
            ),
            PortfolioProject(
                title = "Legacy Sample", description = "Starter template.",
                repositoryUrl = "https://github.com/alexchen/sample", liveUrl = "",
                status = "completed", technologies = "Python", skillsTargeted = "Python"
            )
        )

        val text = buildAtsResumeText(profile, skills, projects)

        assertTrue(text.contains("TEST CANDIDATE"))
        assertTrue(text.contains("candidate@example.test"))
        assertTrue(text.contains("Kotlin (Level 4, verified)"))
        assertTrue(text.contains("Python (Level 3, self-reported)"))
        assertTrue(text.contains("Owned Project"))
        assertFalse(text.contains("Legacy Sample"))
        assertFalse(text.contains("TARGET ROLE: Full Stack Engineer"))
        assertTrue(text.contains("No professional experience has been added."))
    }

    @Test
    fun docxExporterCreatesOpenXmlPackageAndEscapesUserText() {
        val bytes = ResumeDocumentExporter.createDocxBytes("Candidate & Co.\nRole <Engineer>")

        val entries = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries[entry.name] = zip.readBytes().toString(Charsets.UTF_8)
                zip.closeEntry()
            }
        }

        assertNotNull(entries["[Content_Types].xml"])
        assertNotNull(entries["_rels/.rels"])
        val document = entries["word/document.xml"]
        assertNotNull(document)
        assertTrue(document!!.contains("Candidate &amp; Co."))
        assertTrue(document.contains("Role &lt;Engineer&gt;"))
    }
    @Test
    fun pdfLineWrappingBreaksLongUnspacedTokensWithoutLosingCharacters() {
        val lines = wrapTextLine(
            line = "short extraordinarilylongtoken end",
            maxWidth = 8f,
            measureText = { it.length.toFloat() },
            breakText = { value, width -> width.toInt().coerceAtMost(value.length) }
        )

        assertTrue(lines.all { it.length <= 8 })
        assertTrue(lines.joinToString("") == "shortextraordinarilylongtokenend")
    }

    @Test
    fun pdfLineWrappingPreservesBlankLines() {
        val lines = wrapTextLine(
            line = "",
            maxWidth = 10f,
            measureText = { it.length.toFloat() },
            breakText = { value, width -> width.toInt().coerceAtMost(value.length) }
        )
        assertTrue(lines == listOf(""))
    }
}

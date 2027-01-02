package com.example.careerpilot.data.repository

import com.example.careerpilot.data.model.UserProfile
import org.junit.Assert.assertEquals
import org.junit.Test

class ResumeParserNameTest {
    @Test fun contactAddressesDoNotBecomeJobRequirementsOrJoinPhrases() {
        val contact = "Apply to <Java+AWS@go.example> or git@example.org"
        assertEquals(emptyList<String>(), JobMatcherEngine.extractSkills(contact))
        assertEquals(listOf("Kotlin"), JobMatcherEngine.extractSkills("Kotlin. $contact"))
        assertEquals(emptyList<String>(), JobMatcherEngine.extractSkills("Machine java@go.example Learning"))
        assertEquals(listOf("Java", "Go"), JobMatcherEngine.extractSkills("Java and Go. $contact"))
    }

    @Test fun partialResumeDoesNotResetEditedProfileFields() {
        val saved = UserProfile(id = "local", fullName = "R K", email = "rk@example.org",
            headline = "Student", bio = "My own bio", targetRole = "Android Engineer",
            education = "B.Tech", experienceYears = 2.5f)
        val parsed = ResumeParser.parseResumeText("SKILLS\nKotlin, JavaScript\nPROJECTS\nGoogle Maps integration")
        assertEquals(saved, parsed.fillMissingProfileFields(saved))
        assertEquals(listOf("Kotlin", "JavaScript"), parsed.skillsDetected)
        assertEquals(UserProfile(id = "local"), parsed.fillMissingProfileFields(UserProfile(id = "local")))
    }

    @Test fun onlyExplicitMentionsCanAddSkillsEvenWithModelSuggestions() {
        val text = "SKILLS\nJavaScript · C++ · Spring   Boot\nGoogle Maps and classrooms\njava@go.ai"
        val skills = ResumeParser.supportedSkills(text, listOf("Java", "Go", "Room", " javaScript ", "Kafka", "C++"))
        assertEquals(listOf("JavaScript", "C++", "Spring Boot"), skills)
        assertEquals("Not detected", ResumeParser.parseResumeText(text).targetRole)
        assertEquals(listOf("Java", "Go"), ResumeParser.parseResumeText("SKILLS\nJava, Go").skillsDetected)
    }

    @Test fun fillsOnlyGapsAndPreservesTheCompleteAddress() {
        val saved = UserProfile(id = "local", fullName = "Meera K", targetRole = "Designer")
        val parsed = ResumeParser.parseResumeText(
            "Name: Someone Else\ncontact@example.engineering\nAndroid developer\nB.Tech at Example College\n3 years")
        val result = parsed.fillMissingProfileFields(saved)
        assertEquals("Meera K", result.fullName)
        assertEquals("Designer", result.targetRole)
        assertEquals("contact@example.engineering", result.email)
        assertEquals("B.Tech at Example College", result.education)
        assertEquals(3f, result.experienceYears, 0.0f)
    }

    @Test fun sampleHeaderWithColonDoesNotBecomeSummary() {
        val sample = ResumeParser.SAMPLE_PDF_RESUMES.single { it.id == "sample_pdf_2" }
        val parsed = ResumeParser.parseResumeText(sample.rawContent)
        assertEquals("PRIYA PATEL", parsed.fullName)
        assertEquals("PRIYA PATEL", parsed.profileNameOrExisting("Alex Rivera"))
    }

    @Test fun sectionHeadingDoesNotOverwriteExistingName() {
        val parsed = ResumeParser.parseResumeText("SUMMARY\nExperienced Android developer\nSKILLS\nKotlin")
        assertEquals("Not detected", parsed.fullName)
        assertEquals("Alex Rivera", parsed.profileNameOrExisting("Alex Rivera"))
    }

    @Test fun explicitNameAndHyphenatedSurnameRemainDetectable() {
        val parsed = ResumeParser.parseResumeText("Name: Alex Rivera-Smith\nSoftware Engineer\nSUMMARY")
        assertEquals("Alex Rivera-Smith", parsed.fullName)
    }
}

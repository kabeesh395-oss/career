package com.example.careerpilot.data.repository

import org.junit.Assert.assertEquals
import org.junit.Test

class ResumeParserNameTest {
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

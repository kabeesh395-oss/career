package com.example.careerpilot.data.repository

/** A preview is editable only when it identifies a single complete line in the source. */
internal object ResumeBulletEdit {
    private val marker = Regex("""^(?:[•▪‣*–—]|-(?!\d)|\d+[.)](?=\s))\s*""")
    private val line = Regex("""[^\r\n]+""")
    private val number = Regex("""[+-]?(?:[$€£₹]\s*)?\d+(?:[.,]\d+)*(?:\s*%|[kKmMbB]\b)?""")

    fun body(value: String): String = value.trim().replaceFirst(marker, "").trim()

    fun preservesNumbers(source: String, candidate: String): Boolean {
        fun claims(text: String) = number.findAll(text).map { it.value }.toList()
        return claims(source) == claims(candidate)
    }

    fun replace(resume: String, original: String, replacement: String): String {
        val before = body(original)
        val after = body(replacement)
        require(before.isNotEmpty() && after.isNotEmpty() &&
            listOf(original, replacement).none { '\n' in it || '\r' in it }) {
            "Use one complete, non-empty resume line."
        }
        require(before != after) { "This suggestion already matches the original." }
        require(preservesNumbers(before, after)) { "The suggested numbers differ from the original." }
        val matches = line.findAll(resume).filter { body(it.value) == before }.take(2).toList()
        require(matches.isNotEmpty()) { "Preview only. Paste a complete line from the latest resume to apply an edit." }
        require(matches.size == 1) { "This line appears twice or more. Make it unique in the resume first." }
        val match = matches.single()
        val offset = match.range.first + match.value.trimEnd().length - before.length
        return resume.replaceRange(offset, offset + before.length, after)
    }
}

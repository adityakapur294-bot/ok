package com.example.domain.filename

data class ResolvedFilenameInfo(
    val baseSuggestedFilename: String,
    val finalOutputFilename: String,
    val wasDeduplicated: Boolean
)

/**
 * Enforces the mandatory Output Filename rule:
 * - Always derives the default output filename from the FIRST selected video's original filename.
 * - Preserves spelling, spaces, underscores, and numbers from the original filename.
 * - Never generates random/timestamp names (e.g., VID_20261126_123456.mp4 or merged_12345.mp4).
 * - Prevents accidental overwriting by appending (1), (2), ... when a duplicate already exists.
 */
object OutputFilenameResolver {

    private val invalidFilenameChars = Regex("""[/\\:*?"<>|\u0000-\u001F]""")

    fun sanitizePreservingOriginal(rawName: String): String {
        val trimmed = rawName.trim()
        val cleaned = invalidFilenameChars.replace(trimmed, "")
        return cleaned.ifBlank { "Video" }
    }

    fun extractBaseName(originalFilename: String): String {
        val sanitized = sanitizePreservingOriginal(originalFilename)
        val dotIndex = sanitized.lastIndexOf('.')
        return if (dotIndex > 0) {
            sanitized.substring(0, dotIndex)
        } else {
            sanitized
        }
    }

    fun buildDefaultOutputFilename(
        firstClipOriginalFilename: String,
        outputExtension: String = "mp4"
    ): String {
        val ext = outputExtension.trimStart('.').lowercase().ifBlank { "mp4" }
        val base = extractBaseName(firstClipOriginalFilename)
        return "$base.$ext"
    }

    fun resolveUniqueOutputFilename(
        firstClipOriginalFilename: String,
        userEditedFilename: String? = null,
        outputExtension: String = "mp4",
        exists: (candidateFilename: String) -> Boolean
    ): ResolvedFilenameInfo {
        val ext = outputExtension.trimStart('.').lowercase().ifBlank { "mp4" }
        val rawCandidate = if (!userEditedFilename.isNullOrBlank()) {
            userEditedFilename
        } else {
            firstClipOriginalFilename
        }

        val base = extractBaseName(rawCandidate)
        val preferredFilename = "$base.$ext"

        if (!exists(preferredFilename)) {
            return ResolvedFilenameInfo(
                baseSuggestedFilename = preferredFilename,
                finalOutputFilename = preferredFilename,
                wasDeduplicated = false
            )
        }

        var counter = 1
        while (counter < 10_000) {
            val candidate = "$base($counter).$ext"
            if (!exists(candidate)) {
                return ResolvedFilenameInfo(
                    baseSuggestedFilename = preferredFilename,
                    finalOutputFilename = candidate,
                    wasDeduplicated = true
                )
            }
            counter++
        }

        return ResolvedFilenameInfo(
            baseSuggestedFilename = preferredFilename,
            finalOutputFilename = "$base($counter).$ext",
            wasDeduplicated = true
        )
    }
}

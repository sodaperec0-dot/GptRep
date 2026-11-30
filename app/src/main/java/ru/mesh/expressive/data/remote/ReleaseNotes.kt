package ru.mesh.expressive.data.remote

private val versionPattern = Regex("[vV]?[0-9]+(?:\\.[0-9]+){1,3}")
private val sectionPattern = Regex("(?m)^## ([0-9.]+)[ \\t]*$")
private val markdownLink = Regex("\\[([^]]+)]\\(https?://[^)]+\\)")

internal fun GitHubReleaseInfo.isMajorRelease(): Boolean =
    body.lineSequence().any { it.trim() == "### Крупное обновление ReMesh" }

internal fun releaseVersionParts(version: String): List<Int>? {
    val tag = version.trim()
    if (!versionPattern.matches(tag)) return null
    val parts = tag.removePrefix("v").removePrefix("V").split('.').mapNotNull(String::toIntOrNull)
    return parts.takeIf { it.size == tag.count { char -> char == '.' } + 1 }
}

internal fun isNewerRelease(candidate: String, installed: String): Boolean {
    val newer = releaseVersionParts(candidate) ?: return false
    val older = releaseVersionParts(installed) ?: return false
    for (index in 0 until maxOf(newer.size, older.size)) {
        val difference = newer.getOrElse(index) { 0 }.compareTo(older.getOrElse(index) { 0 })
        if (difference != 0) return difference > 0
    }
    return false
}

internal fun bundledReleaseNotes(markdown: String, installed: String): List<GitHubReleaseInfo> {
    val sections = sectionPattern.findAll(markdown).toList()
    val hasExactVersion = sections.any { it.groupValues[1] == installed }
    return sections.mapIndexedNotNull { section, match ->
        val version = match.groupValues[1]
        val parts = releaseVersionParts(version) ?: return@mapIndexedNotNull null
        val legacyBase = parts.first() < 3 && parts.size == 3
        val tag = if (legacyBase) {
            if ((hasExactVersion && installed != version) || installed.split('.').take(3).joinToString(".") != version) {
                return@mapIndexedNotNull null
            }
            "v$installed"
        } else {
            "v$version"
        }
        val end = sections.getOrNull(section + 1)?.range?.first ?: markdown.length
        GitHubReleaseInfo(
            tagName = tag,
            name = "ReMesh ${tag.removePrefix("v")}",
            body = markdown.substring(match.range.last + 1, end).trim(),
            htmlUrl = if (!legacyBase || tag.count { it == '.' } == 3) "${GitHubUpdateManager.RELEASES_URL}/tag/$tag" else "",
            apkDownloadUrl = null
        )
    }
}

internal fun visibleReleaseNotes(markdown: String): List<String> = markdown.lineSequence()
    .map(String::trim)
    .filter { line -> line.isNotEmpty() && !line.startsWith("**Full Changelog**:") && !line.startsWith("Full Changelog:") }
    .map { line ->
        val text = markdownLink.replace(line) { it.groupValues[1] }
            .trimStart('#', ' ')
            .replace("**", "")
            .replace("`", "")
        if (text.startsWith("- ") || text.startsWith("* ")) "• ${text.drop(2)}" else text
    }
    .filter { it.isNotBlank() && !it.startsWith("https://github.com/sodaperec0-dot/GptRep/compare/") }
    .toList()

internal fun mergeReleaseNotes(
    published: List<GitHubReleaseInfo>,
    bundled: List<GitHubReleaseInfo>
): List<GitHubReleaseInfo> {
    val bundledByTag = bundled.associateBy { it.tagName }
    val publishedTags = published.mapTo(mutableSetOf()) { it.tagName }
    return published.map { release ->
        if (visibleReleaseNotes(release.body).isEmpty()) {
            release.copy(body = bundledByTag[release.tagName]?.body.orEmpty())
        } else release
    } + bundled.filter { it.tagName !in publishedTags }
}

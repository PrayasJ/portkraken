package io.github.prayasj.portkraken.core.catalog

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * A port's release notes, read from its GitHub releases. The catalog marks the releases that
 * have some with [Release.notes]; the app only asks when someone opens a version's notes.
 */
@Serializable
data class PortNotes(
    val port: String,
    /** Fork repository -> release tag -> its notes. */
    val forks: Map<String, Map<String, ReleaseNote>> = emptyMap(),
) {
    /** [tag]'s notes in [repo]; the repository is compared ignoring case, as GitHub does. */
    fun of(repo: String, tag: String): ReleaseNote? =
        (forks[repo] ?: forks.entries.firstOrNull { it.key.equals(repo, ignoreCase = true) }?.value)?.get(tag)

    companion object {
        private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

        fun parse(text: String): PortNotes = json.decodeFromString(serializer(), text)

        /** The notes of [repo] from GitHub's list of its releases (`GET /repos/<repo>/releases`). */
        fun fromGitHub(port: String, repo: String, releases: String): PortNotes {
            val notes = json.decodeFromString(ListSerializer(GitHubRelease.serializer()), releases)
                .mapNotNull { release ->
                    val body = clean(release.body.orEmpty())
                    if (body.isEmpty()) return@mapNotNull null
                    release.tag to ReleaseNote(body.take(MAX_BODY), truncated = body.length > MAX_BODY)
                }
            return PortNotes(port, mapOf(repo to notes.toMap()))
        }

        /** GitHub bodies mix HTML into Markdown: the tags go and images become links. */
        private fun clean(body: String): String = body.replace("\r\n", "\n")
            .replace(comment, "")
            .replace(lineBreak, "\n")
            .replace(htmlTag, "")
            .replace(image) { "[${it.groupValues[1].ifBlank { "image" }}](${it.groupValues[2]})" }
            .trim()

        private const val MAX_BODY = 8000
        private val comment = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL)
        private val lineBreak = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)
        private val htmlTag = Regex(
            "</?(?:a|b|p|i|em|strong|div|span|img|details|summary|sub|sup|ul|ol|li|h[1-6]|table|thead|tbody|tr|td|th|center|picture|source|kbd|hr)(?:\\s[^<>]*)?/?>",
            RegexOption.IGNORE_CASE,
        )
        private val image = Regex("""!\[([^\]]*)]\(([^)\s]+)[^)]*\)""")
    }
}

@Serializable
private data class GitHubRelease(
    @SerialName("tag_name") val tag: String,
    val body: String? = null,
)

@Serializable
data class ReleaseNote(
    /** Markdown without HTML, images as links. */
    val body: String,
    /** Long notes are cut; the rest is on the release page. */
    val truncated: Boolean = false,
)

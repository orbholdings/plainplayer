package app.tubehaus.ui

/** Keep the provider's original container; never label WebM or M4A as MP3. */
internal fun downloadExport(title: String, extension: String, audioOnly: Boolean): Pair<String, String> {
    val stem = title.map { c -> if (c.isISOControl() || c in "\\/:*?\"<>|") '_' else c }
        .joinToString("").trim().trim('.').trim().take(100).ifEmpty { "PlainPlayer download" }
    val ext = extension.lowercase()
    val mime = when (ext) {
        "m4a" -> "audio/mp4"
        "mp4" -> if (audioOnly) "audio/mp4" else "video/mp4"
        "webm" -> if (audioOnly) "audio/webm" else "video/webm"
        else -> "application/octet-stream"
    }
    return (stem + "." + ext.takeIf { it in setOf("m4a", "mp4", "webm") }.orEmpty().ifEmpty { "bin" }) to mime
}

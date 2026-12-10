package io.github.ruffleess.kittu.download

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import io.github.ruffleess.kittu.data.FolderLayout
import io.github.ruffleess.kittu.data.Prefs
import java.io.File
import java.io.IOException
import java.io.InputStream

data class TrackInfo(
    val title: String,
    val artists: List<String>,
    val album: String,
    val albumArtist: String,
    val year: String?,
    val track: Int?,
)

object Storage {
    private val illegal = Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]")

    fun clean(name: String): String =
        name.replace(illegal, "_").trim().trimEnd('.').take(120).ifEmpty { "Unknown" }

    fun path(info: TrackInfo, extension: String, layout: FolderLayout): Pair<List<String>, String> {
        val artist = clean(info.albumArtist)
        val number = info.track?.let { "%02d - ".format(it) }.orEmpty()
        val title = clean(info.title)
        val trackArtist = clean(info.artists.firstOrNull() ?: info.albumArtist)
        return when (layout) {
            FolderLayout.ArtistAlbum -> listOf(artist, clean(info.album)) to "$number$title.$extension"
            FolderLayout.ArtistAlbumYear -> listOf(artist, clean(info.album + (info.year?.let { " ($it)" } ?: ""))) to "$number$title.$extension"
            FolderLayout.ArtistTrack -> listOf(artist) to "$trackArtist - $title.$extension"
            FolderLayout.Flat -> emptyList<String>() to "$trackArtist - $title.$extension"
        }
    }

    fun defaultRoot(context: Context): File =
        File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: File(context.filesDir, "music"), "Kittu")

    fun describe(context: Context, tree: String?): String {
        if (tree == null) return defaultRoot(context).absolutePath
        val uri = Uri.parse(tree)
        val id = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull() ?: return tree
        val volume = id.substringBefore(':')
        val path = id.substringAfter(':', "")
        val root = if (volume == "primary") "Internal storage" else volume
        return if (path.isEmpty()) root else "$root/$path"
    }

    fun write(context: Context, dirs: List<String>, name: String, source: InputStream, overwrite: Boolean = true): String? {
        val tree = Prefs.state.value.downloadDir
        return if (tree == null) {
            val folder = dirs.fold(defaultRoot(context)) { parent, dir -> File(parent, dir) }
            folder.mkdirs()
            val file = File(folder, name)
            if (!overwrite && file.exists()) return null
            file.outputStream().use { source.copyTo(it) }
            Uri.fromFile(file).toString()
        } else {
            val root = DocumentFile.fromTreeUri(context, Uri.parse(tree)) ?: throw IOException("Download folder is not available")
            val folder = dirs.fold(root) { parent, dir ->
                parent.findFile(dir)?.takeIf { it.isDirectory } ?: parent.createDirectory(dir) ?: throw IOException("Cannot create $dir")
            }
            val existing = folder.findFile(name)
            if (existing != null) {
                if (!overwrite) return null
                existing.delete()
            }
            val file = folder.createFile("application/octet-stream", name) ?: throw IOException("Cannot create $name")
            context.contentResolver.openOutputStream(file.uri)?.use { source.copyTo(it) } ?: throw IOException("Cannot write $name")
            file.uri.toString()
        }
    }

    fun delete(context: Context, uri: String) {
        val parsed = Uri.parse(uri)
        when (parsed.scheme) {
            "file" -> parsed.path?.let { File(it).delete() }
            else -> runCatching { DocumentFile.fromSingleUri(context, parsed)?.delete() }
        }
    }

    fun exists(context: Context, uri: String): Boolean {
        val parsed = Uri.parse(uri)
        return when (parsed.scheme) {
            "file" -> parsed.path?.let { File(it).exists() } == true
            else -> runCatching { DocumentFile.fromSingleUri(context, parsed)?.exists() == true }.getOrDefault(false)
        }
    }
}

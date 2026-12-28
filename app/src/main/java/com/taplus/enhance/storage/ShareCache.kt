package com.taplus.enhance.storage

import android.content.Context
import android.net.Uri
import com.taplus.enhance.config.Config
import java.io.File
import java.io.OutputStream

/** Local staging always runs under the portal UID. Only an explicit copy/share needs a grant. */
internal object ShareCache {
    val bridge = Uri.parse("content://io.github.peacegm365.TaplusEnhance.share-cache")
    private val extensionPattern = Regex("[a-zA-Z0-9]{1,12}")
    private val cacheName = Regex("Taplus_[0-9]+[.][a-zA-Z0-9]{1,12}")
    private fun directory(ctx: Context): File {
        check(ctx.packageName == Config.HOST)
        return File(ctx.cacheDir, "taplus-share")
    }

    fun file(ctx: Context, name: String): File {
        require(cacheName.matches(name))
        val dir = directory(ctx)
        val file = File(dir, name)
        require(file.canonicalFile == File(dir.canonicalFile, name))
        return file
    }

    fun localFile(ctx: Context, uri: Uri): File? {
        if (uri.scheme != "file" || !uri.authority.isNullOrEmpty()) return null
        val name = uri.lastPathSegment?.takeIf(cacheName::matches) ?: return null
        return file(ctx, name).takeIf { it.absolutePath == uri.path }
    }

    fun stage(ctx: Context, extension: String, write: (OutputStream) -> Unit): Uri =
        stageCapture(ctx, extension, null, write)

    fun stageCapture(ctx: Context, extension: String, name: String?, write: (OutputStream) -> Unit): Uri {
        require(extensionPattern.matches(extension))
        if (name != null) require(name.length in 1..255 && name.none { it == '/' || it == '\\' || it.isISOControl() })
        val dir = directory(ctx)
        check(dir.isDirectory || dir.mkdirs() || dir.isDirectory)
        val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
        dir.listFiles()?.forEach { if (cacheName.matches(it.name) && it.lastModified() < cutoff) it.delete() }
        val file = File.createTempFile("Taplus_", ".$extension", dir)
        try {
            file.outputStream().buffered().use(write)
            val uri = Uri.fromFile(file)
            return if (name == null) uri else uri.buildUpon().appendQueryParameter("displayName", name).build()
        } catch (error: Throwable) {
            file.delete()
            throw error
        }
    }

    fun discard(ctx: Context, uri: Uri) {
        localFile(ctx, uri)?.delete()
    }

    fun external(ctx: Context, uri: Uri): Uri {
        if (uri.scheme == "content") return uri
        val file = requireNotNull(localFile(ctx, uri))
        check(file.isFile && file.length() > 0)
        val publicUri = Uri.Builder().scheme("content").authority("io.github.peacegm365.TaplusEnhance.share")
            .appendPath("share").appendPath(file.name).encodedQuery(uri.encodedQuery).build()
        checkNotNull(ctx.contentResolver.call(bridge, "grant", publicUri.toString(), StorageAccess.handle(ctx)))
        return publicUri
    }

    fun sharedName(uri: Uri): String {
        val parts = uri.pathSegments
        require(uri.scheme == "content" && uri.authority == "io.github.peacegm365.TaplusEnhance.share" &&
            parts.size == 2 && parts[0] == "share" && cacheName.matches(parts[1]))
        return parts[1]
    }
}

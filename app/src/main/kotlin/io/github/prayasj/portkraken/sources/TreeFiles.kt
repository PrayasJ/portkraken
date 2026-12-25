package io.github.prayasj.portkraken.sources

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.IOException

/** Every file under [base] of a folder the player chose: path from [base], and size. */
internal fun filesUnder(context: Context, tree: Uri, base: String): List<Pair<String, Long>> {
    class Doc(val id: String, val name: String, val dir: Boolean, val size: Long)
    fun list(parent: String): List<Doc> {
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE)
        val cursor = context.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent), columns, null, null, null) ?: throw IOException("cannot list")
        return cursor.use { c ->
            buildList { while (c.moveToNext()) add(Doc(c.getString(0), c.getString(1).orEmpty(), c.getString(2) == Document.MIME_TYPE_DIR, if (c.isNull(3)) 0 else c.getLong(3))) }
        }
    }
    var root = DocumentsContract.getTreeDocumentId(tree)
    for (part in base.split('/').filter { it.isNotEmpty() }) root = list(root).firstOrNull { it.dir && it.name.equals(part, ignoreCase = true) }?.id ?: return emptyList()
    val out = mutableListOf<Pair<String, Long>>()
    fun walk(id: String, path: String): Unit = list(id).forEach { if (it.dir) walk(it.id, "$path${it.name}/") else out += path + it.name to it.size }
    walk(root, "")
    return out
}

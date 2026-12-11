package com.saldovault.app.integration

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract as Docs
import com.saldovault.app.data.VaultRepository
import com.saldovault.core.FramedBackup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID

/** Explicit Android document-tree grant, independent of this app's OAuth client. */
internal class AndroidBackupFolder(private val context:Context,private val repo:VaultRepository) {
    private val resolver=context.contentResolver
    private val prefs=context.getSharedPreferences("backup-document-folder",Context.MODE_PRIVATE)
    data class Copy(val id:String,val name:String)
    private data class Item(val id:String,val name:String,val mime:String)
    fun selected():Uri?=prefs.getString("uri",null)?.let(Uri::parse)?.takeIf { uri->resolver.persistedUriPermissions.any { it.uri==uri&&it.isReadPermission&&it.isWritePermission } }
    private fun document(tree:Uri,id:String)=Docs.buildDocumentUriUsingTree(tree,id)
    private fun query(uri:Uri):List<Item> {
        return requireNotNull(resolver.query(uri,arrayOf(Docs.Document.COLUMN_DOCUMENT_ID,Docs.Document.COLUMN_DISPLAY_NAME,Docs.Document.COLUMN_MIME_TYPE),null,null,null)).use { c->
            buildList { while(c.moveToNext()) { require(size<10000);add(Item(c.getString(0),c.getString(1),c.getString(2))) } }
        }
    }
    private fun children(tree:Uri,id:String)=query(Docs.buildChildDocumentsUriUsingTree(tree,id))
    private fun folder(tree:Uri):Item {
        val root=query(document(tree,Docs.getTreeDocumentId(tree))).single()
        require(root.mime==Docs.Document.MIME_TYPE_DIR)
        if(root.name==DriveFolder.name)return root
        return children(tree,root.id).firstOrNull { it.name==DriveFolder.name&&it.mime==Docs.Document.MIME_TYPE_DIR }
            ?:query(requireNotNull(Docs.createDocument(resolver,document(tree,root.id),Docs.Document.MIME_TYPE_DIR,DriveFolder.name))).single()
    }
    suspend fun connect(tree:Uri):String=withContext(Dispatchers.IO) {
        require(Docs.isTreeUri(tree))
        resolver.takePersistableUriPermission(tree,Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        val f=folder(tree)
        prefs.edit().putString("uri",tree.toString()).apply();f.name
    }
    suspend fun list():List<Copy> =withContext(Dispatchers.IO) {
        val tree=requireNotNull(selected());val f=folder(tree)
        children(tree,f.id).filter { it.name.startsWith("SaldoVault-")&&it.name.endsWith(".svbackup")&&it.mime!=Docs.Document.MIME_TYPE_DIR }.map { Copy(it.id,it.name) }.sortedByDescending { it.name }
    }
    suspend fun upload():String=withContext(Dispatchers.IO) {
        val tree=requireNotNull(selected());val f=folder(tree)
        val expected=repo.backupPrivacy()
        val archive=PortableBackup(context,repo).create(CharArray(0),expected.audio,accountProtected=true)
        try {
            repo.guardBackupPrivacy(expected);require(selected()==tree)
            val name="SaldoVault-${Instant.now().toString().replace(':','-')}-${UUID.randomUUID().toString().take(8)}.svbackup"
            val uri=requireNotNull(Docs.createDocument(resolver,document(tree,f.id),"application/octet-stream",name))
            val execution=kotlinx.coroutines.currentCoroutineContext()
            archive.inputStream().use { input->requireNotNull(resolver.openOutputStream(uri,"w")).use { out->
                val buffer=ByteArray(65536);try { while(true){execution.ensureActive();val n=input.read(buffer);if(n<0)break;out.write(buffer,0,n)} }finally { buffer.fill(0) }
            } }
            val digest=MessageDigest.getInstance("SHA-256")
            requireNotNull(resolver.openInputStream(uri)).use { input->val buffer=ByteArray(65536);var count=0L;try { while(true){execution.ensureActive();val n=input.read(buffer);if(n<0)break;count+=n;require(count<=archive.length());digest.update(buffer,0,n)};require(count==archive.length()) }finally { buffer.fill(0) } }
            require(digest.digest().joinToString(""){"%02x".format(it)}==DriveUploadCheckpoint.hash(archive)) { "Uploaded backup verification failed" }
            repo.guardBackupPrivacy(expected);repo.setting("folderBackupLastSuccess",Instant.now().toString())
            name
        }finally { archive.delete() }
    }
    suspend fun restore(copy:Copy,fingerprint:String)=withContext(Dispatchers.IO) {
        val tree=requireNotNull(selected())
        require(list().contains(copy)) { "The selected record changed. Review it again." }
        val expected=repo.backupPrivacy()
        val file=File.createTempFile("incoming-",".svbackup",context.cacheDir)
        try {
            val execution=kotlinx.coroutines.currentCoroutineContext()
            requireNotNull(resolver.openInputStream(document(tree,copy.id))).use { input->file.outputStream().use { out->
                val buffer=ByteArray(65536);var count=0L;try { while(true){execution.ensureActive();val n=input.read(buffer);if(n<0)break;count+=n;require(count<=FramedBackup.MAX_BYTES+4*1024*1024);out.write(buffer,0,n)} }finally {buffer.fill(0)}
            } }
            require(selected()==tree)
            PortableBackup(context,repo).restore(file,CharArray(0),fingerprint,expected,accountProtected=true)
        }finally { file.delete() }
    }
}

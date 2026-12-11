package com.saldovault.app

import android.graphics.Bitmap
import android.database.sqlite.SQLiteFullException
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.SupportSQLiteStatement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.saldovault.app.data.*
import com.saldovault.app.integration.*
import com.saldovault.app.speech.DiaryAudio
import com.saldovault.core.*
import kotlinx.coroutines.*
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class PortableFeaturesTest {
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    private val name="portable-${UUID.randomUUID()}.db"
    private lateinit var db:VaultDatabase
    private lateinit var repo:VaultRepository
    private val sessions=mutableListOf<String>()
    private val files=mutableListOf<File>()
    private val password="Synthetic recovery 1234"
    private val cancelAfterCommit=AtomicReference<Job?>()
    private val afterPostingDelete=AtomicReference<(() -> Unit)?>()
    @Before fun setup()=runBlocking {
        System.loadLibrary("sqlcipher")
        val factory=SupportOpenHelperFactory(ByteArray(32){42})
        db=Room.databaseBuilder(context,VaultDatabase::class.java,name).openHelperFactory { config->
            val helper=factory.create(config)
            fun wrapped(database:SupportSQLiteDatabase)=object:SupportSQLiteDatabase by database {
                override fun compileStatement(sql:String):SupportSQLiteStatement {
                    val statement=database.compileStatement(sql)
                    if(!sql.replace("`", "").trim().equals("DELETE FROM postings",ignoreCase=true))return statement
                    return object:SupportSQLiteStatement by statement {
                        override fun execute() {
                            statement.execute()
                            afterPostingDelete.getAndSet(null)?.invoke()
                        }
                        override fun executeUpdateDelete():Int {
                            val affected=statement.executeUpdateDelete()
                            afterPostingDelete.getAndSet(null)?.invoke()
                            return affected
                        }
                    }
                }
                override fun endTransaction() {
                    database.endTransaction()
                    if(!database.inTransaction())cancelAfterCommit.getAndSet(null)?.cancel()
                }
            }
            object:SupportSQLiteOpenHelper by helper {
                override val writableDatabase get()=wrapped(helper.writableDatabase)
                override val readableDatabase get()=wrapped(helper.readableDatabase)
            }
        }.build();repo=VaultRepository(db);repo.seed()
        repo.createAccount("Euro bank",Currency.EUR,AccountType.ASSET,100000,PaymentMethod.DEBIT,null,"euro")
    }
    @After fun cleanup(){db.close();context.deleteDatabase(name);files.forEach { it.delete() };sessions.forEach { File(context.noBackupFilesDir,"voice/$it").deleteRecursively() }}
    private suspend fun audio():Pair<String,ByteArray> {
        val id=UUID.randomUUID().toString();sessions+=id
        repo.dao.document(DocumentRow(id,"voice",JSONObject().put("status","ready").put("startedAt",System.currentTimeMillis()).put("transcript","دفعت 25 euro for coffee").toString()))
        val bytes=ByteArray(64000){(it%251).toByte()};val file=File(context.noBackupFilesDir,"voice/$id/00000000.pcm.aes");file.parentFile!!.mkdirs();file.writeBytes(DeviceSecrets(context).seal(bytes))
        repo.dao.document(DocumentRow("chunk:$id:0","voicechunk",JSONObject().put("session",id).put("sequence",0).put("path",file.absolutePath).put("status","done").put("transcript","دفعت 25 euro for coffee").toString()))
        return id to bytes
    }
    @Test fun accountProtectedBackupRestoresWithoutKeyAndPreservesAudio()=runBlocking {
        val (session,pcm)=audio()
        val archive=PortableBackup(context,repo).create(CharArray(0),true,accountProtected=true).also { files+=it }
        assertEquals(listOf<Byte>(80,75,3,4),archive.inputStream().use { it.readNBytes(4).toList() })
        val before=repo.snapshot().balance("euro")
        repo.createAccount("Temporary",Currency.EGP,AccountType.ASSET,500,null,null,"temporary")
        PortableBackup(context,repo).restore(archive,CharArray(0),accountProtected=true)
        assertEquals(before,repo.snapshot().balance("euro"))
        assertFalse(repo.snapshot().accounts.any { it.id=="temporary" })
        val chunk=repo.dao.document("chunk:$session:0")!!
        assertArrayEquals(pcm,com.saldovault.app.speech.DiaryAudio.read(context,chunk))
    }

    @Test fun generatedRecoveryKeyRestoresAcrossDifferentDatabaseKeys()=runBlocking {
        val key=BackupRecoveryKey.generate()
        val (session,pcm)=audio()
        val archive=PortableBackup(context,repo).create(key.toCharArray(),true).also { files+=it }
        val prefix=ByteArray(8)
        java.io.DataInputStream(archive.inputStream()).use { it.readFully(prefix) }
        assertEquals("SVBK0003",String(prefix,Charsets.US_ASCII))
        val secondName="generated-key-${UUID.randomUUID()}.db"
        val second=Room.databaseBuilder(context,VaultDatabase::class.java,secondName)
            .openHelperFactory(SupportOpenHelperFactory(ByteArray(32){79})).build()
        try {
            val destination=VaultRepository(second)
            destination.seed()
            destination.createAccount("Local cash",Currency.EGP,AccountType.ASSET,12500,null,null,"local")
            val before=destination.fingerprint()
            val backup=PortableBackup(context,destination)
            for(wrong in listOf(password,BackupRecoveryKey.generate())) {
                val secret=wrong.toCharArray()
                assertTrue(runCatching { backup.restore(archive,secret,expectedFingerprint=before) }.exceptionOrNull() is BackupUnlockFailure)
                assertTrue(secret.all { it=='\u0000' })
                assertEquals(before,destination.fingerprint())
            }
            val damaged=File.createTempFile("portable-",".svbackup",context.cacheDir).also { files+=it }
            val truncated=archive.readBytes().let { it.copyOf(it.size-1) }
            damaged.writeBytes(truncated)
            assertTrue(runCatching { backup.restore(damaged,key.toCharArray(),expectedFingerprint=before) }.isFailure)
            assertEquals(before,destination.fingerprint())
            val secret=key.toCharArray()
            backup.restore(archive,secret,expectedFingerprint=before)
            assertTrue(secret.all { it=='\u0000' })
            assertEquals(100000L,destination.snapshot().balance("euro"))
            assertEquals(repo.snapshot().entries,destination.snapshot().entries)
            val chunk=requireNotNull(destination.dao.document("chunk:$session:0"))
            assertArrayEquals(pcm,DiaryAudio.read(context,chunk))
        } finally { second.close(); context.deleteDatabase(secondName) }
    }
    @Test fun supportedPersonalImageFormatsCropStripMetadataAndRecoverWithFreshKey()=runBlocking {
        val marker="F14 private image metadata"
        val images=mutableListOf<DocumentRow>()
        for(format in listOf(Bitmap.CompressFormat.PNG,Bitmap.CompressFormat.JPEG,Bitmap.CompressFormat.WEBP)) {
            val bitmap=Bitmap.createBitmap(80,40,Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.RED)
            android.graphics.Canvas(bitmap).drawRect(20f,0f,60f,40f,android.graphics.Paint().apply { color=android.graphics.Color.BLUE })
            var input=ByteArrayOutputStream().also { check(bitmap.compress(format,100,it)) }.toByteArray();bitmap.recycle()
            if(format==Bitmap.CompressFormat.PNG) {
                val type="tEXt".toByteArray();val text="Comment\u0000$marker".toByteArray()
                val chunk=ByteArrayOutputStream().also { output->java.io.DataOutputStream(output).use { out->
                    out.writeInt(text.size);out.write(type);out.write(text)
                    out.writeInt(java.util.zip.CRC32().apply { update(type);update(text) }.value.toInt())
                } }.toByteArray()
                input=input.copyOfRange(0,input.size-12)+chunk+input.copyOfRange(input.size-12,input.size)
            }else if(format==Bitmap.CompressFormat.JPEG) {
                val text=marker.toByteArray()
                val comment=ByteArrayOutputStream().also { output->java.io.DataOutputStream(output).use { out->
                    out.writeShort(0xfffe);out.writeShort(text.size+2);out.write(text)
                } }.toByteArray()
                input=input.copyOfRange(0,2)+comment+input.copyOfRange(2,input.size)
            }else {
                fun chunk(type:String,body:ByteArray)=type.toByteArray()+java.nio.ByteBuffer.allocate(4).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(body.size).array()+body+if(body.size%2==1)byteArrayOf(0)else byteArrayOf()
                val extended=chunk("VP8X",byteArrayOf(4,0,0,0,79,0,0,39,0,0))
                if(String(input,12,4,Charsets.US_ASCII)=="VP8X")input[20]=(input[20].toInt() or 4).toByte()
                else input=input.copyOfRange(0,12)+extended+input.copyOfRange(12,input.size)
                input+=chunk("XMP ","<metadata>$marker</metadata>".toByteArray())
                java.nio.ByteBuffer.wrap(input,4,4).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(input.size-8)
            }
            val bounds=android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds=true }
            android.graphics.BitmapFactory.decodeByteArray(input,0,input.size,bounds)
            File(context.filesDir,"qa-f14-image-${format.name}.bin").writeBytes(input)
            assertTrue("Metadata fixture ${format.name}: ${bounds.outMimeType} ${bounds.outWidth}x${bounds.outHeight}",bounds.outWidth==80&&bounds.outHeight==40)
            assertTrue(String(input,Charsets.ISO_8859_1).contains(marker))
            val row=CategoryAssets.prepare(input);CategoryAssets.validate(row);images+=row
            val bytes=CategoryAssets.bytes(row);assertFalse(String(bytes,Charsets.ISO_8859_1).contains(marker))
            val decoded=requireNotNull(android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size))
            assertEquals(256,decoded.width);assertEquals(256,decoded.height)
            for(x in listOf(16,128,239)) {
                assertTrue("Center crop must exclude red source edges",android.graphics.Color.blue(decoded.getPixel(x,128))>240)
                assertTrue(android.graphics.Color.red(decoded.getPixel(x,128))<20)
            };decoded.recycle()
            repo.saveCategory(Category("format-${format.name}","Image ${format.name}","صورة ${format.name}",row.id,"#12AB34",emptyList()),row)
        }
        val unchanged=repo.fingerprint()
        for(input in listOf(ByteArray(CategoryAssets.MAX_INPUT+1),byteArrayOf(1,2,3))) {
            assertTrue(runCatching { CategoryAssets.prepare(input) }.isFailure);assertEquals(unchanged,repo.fingerprint())
        }
        val archive=PortableBackup(context,repo).create(password.toCharArray(),false).also { files+=it }
        val secondName="image-key-${UUID.randomUUID()}.db"
        val second=Room.databaseBuilder(context,VaultDatabase::class.java,secondName).openHelperFactory(SupportOpenHelperFactory(ByteArray(32){79})).build()
        try {
            val restored=VaultRepository(second);PortableBackup(context,restored).restore(archive,password.toCharArray())
            assertEquals(repo.snapshot().entries,restored.snapshot().entries)
            for(row in images)assertArrayEquals(CategoryAssets.bytes(row),CategoryAssets.bytes(requireNotNull(restored.dao.document(row.id))))
            assertEquals(3,restored.snapshot().categoryRows().count { it.id.startsWith("format-") })
            second.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").use { it.moveToFirst() }
            assertFalse(String(context.getDatabasePath(secondName).readBytes(),Charsets.ISO_8859_1).contains(images.first().payload.take(100)))
        }finally { second.close();context.deleteDatabase(secondName) }
    }
    @Test fun personalImageAndOriginalAudioSurvivePortableRestore()=runBlocking {
        val bitmap=Bitmap.createBitmap(40,80,Bitmap.Config.ARGB_8888);bitmap.eraseColor(android.graphics.Color.BLUE)
        val input=ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }.toByteArray();bitmap.recycle()
        val asset=CategoryAssets.prepare(input);CategoryAssets.validate(asset)
        repo.saveCategory(Category("personal","Personal","شخصي",asset.id,"#D9B76A",emptyList(),"food","Keep my icon"),asset)
        val (session,original)=audio();val archive=PortableBackup(context,repo).create(password.toCharArray(),true).also { files+=it }
        repo.postPayment("euro","food",500,EntryKind.EXPENSE,"After backup",java.time.Instant.now())
        val secret=password.toCharArray();PortableBackup(context,repo).restore(archive,secret)
        assertTrue(secret.all { it=='\u0000' });assertEquals(100000L,repo.snapshot().balance("euro"))
        val category=repo.snapshot().categoryRows().first { it.id=="personal" };assertEquals(asset.id,category.icon);assertEquals("food",category.parentId);assertEquals("Keep my icon",category.notes)
        val chunk=repo.snapshot().docs("voicechunk").single();assertArrayEquals(original,DiaryAudio.read(context,chunk));assertEquals(0L,JSONObject(chunk.payload).getLong("startSample"));assertEquals(32000,JSONObject(chunk.payload).getInt("newSamples"));assertEquals("restored",JSONObject(repo.dao.document(session)!!.payload).getString("status"))
        CategoryAssets.validate(repo.dao.document(asset.id)!!)
    }
    @Test fun rejectedPersonalCategoryDoesNotStoreItsDraftImage()=runBlocking {
        val asset=CategoryAssets.prepare(InstrumentationRegistry.getInstrumentation().context.assets.open("qa-category-blue.png").use { it.readBytes() })
        val category=Category("pending-personal","Pending personal","صورة معلقة",asset.id,"#D9B76A",emptyList())
        val before=repo.fingerprint()
        for((candidate,image)in listOf(category.copy(english="")to asset,category.copy(icon="lucide:wallet")to asset,category to asset.copy(payload="invalid"))) {
            assertTrue(runCatching { repo.saveCategory(candidate,image) }.isFailure)
            assertNull(repo.dao.document(asset.id));assertEquals(before,repo.fingerprint())
        }
    }
    @Test fun personalImageSavedStateIsEncryptedAndRejectsTampering() {
        val asset=CategoryAssets.prepare(InstrumentationRegistry.getInstrumentation().context.assets.open("qa-category-blue.png").use { it.readBytes() })
        val saver=categoryImageSaver(DeviceSecrets(context))
        val scope=object:androidx.compose.runtime.saveable.SaverScope { override fun canBeSaved(value:Any)=true }
        val saved=requireNotNull(with(saver){scope.save(asset)})
        val fields=(saved as List<*>).map { it as String }
        assertEquals(asset.id,fields[0]);assertFalse(fields[1].contains(asset.payload))
        val restored=requireNotNull(saver.restore(saved));assertEquals(asset.id,restored.id);assertEquals(asset.payload,restored.payload)
        val again=requireNotNull(with(saver){scope.save(asset)});assertNotEquals(saved,again)
        val damaged=android.util.Base64.decode(fields[1],android.util.Base64.NO_WRAP);damaged[damaged.lastIndex]=(damaged.last().toInt() xor 1).toByte()
        assertNull(saver.restore(listOf(fields[0],android.util.Base64.encodeToString(damaged,android.util.Base64.NO_WRAP))))
        assertNull(saver.restore(listOf("asset:wrong",fields[1])))
    }
    @Test fun damagedArchiveLeavesLedgerAndAudioUntouched()=runBlocking {
        val (session,original)=audio();val archive=PortableBackup(context,repo).create(password.toCharArray(),true).also { files+=it }
        java.io.RandomAccessFile(archive,"rw").use { it.setLength(it.length()-1) }
        assertTrue(runCatching { PortableBackup(context,repo).restore(archive,password.toCharArray()) }.isFailure)
        assertEquals(100000L,repo.snapshot().balance("euro"));assertArrayEquals(original,DiaryAudio.read(context,repo.snapshot().docs("voicechunk").single()));assertNotNull(repo.dao.document(session))
    }
    @Test fun cancellationAfterRestoreCommitPreservesCommittedOriginalAudio()=runBlocking {
        val (_,original)=audio();val archive=PortableBackup(context,repo).create(password.toCharArray(),true).also { files+=it }
        val oldChunk=repo.snapshot().docs("voicechunk").single()
        val secret=password.toCharArray()
        val attempt=async(Dispatchers.IO) {
            PortableBackup(context,repo,beforeCommit={cancelAfterCommit.set(currentCoroutineContext()[Job])}).restore(archive,secret)
        }
        try { attempt.await();fail("Expected cancellation at the real database commit") }catch(_:CancellationException){}
        assertTrue(secret.all { it=='\u0000' });assertNull("Commit hook must have fired",cancelAfterCommit.get())
        val restored=repo.snapshot().docs("voicechunk").single()
        assertNotEquals("Requires a committed restored chunk",oldChunk.payload,restored.payload)
        val path=JSONObject(restored.payload).getString("path")
        assertTrue("Committed original audio was deleted after cancellation",File(path).isFile)
        assertArrayEquals(original,DiaryAudio.read(context,restored))
    }

    @Test fun cancellationAfterReplacementStartsRollsBackLedgerAndAudio():Unit=runBlocking {
        interruptedReplacement(cancel=true)
    }

    @Test fun storageFullAfterReplacementStartsRollsBackLedgerAndAudio():Unit=runBlocking {
        interruptedReplacement(cancel=false)
    }

    @Test fun localRestoreRetainsPaymentsWrittenWhileTheFilePickerIsOpen():Unit=runBlocking {
        val archive=PortableBackup(context,repo).create(password.toCharArray(),false).also { files+=it }
        val reviewedFingerprint=repo.fingerprint()
        repo.postPayment("euro","food",650,EntryKind.EXPENSE,"A newer receipt",java.time.Instant.now(),"picker-open-payment")
        val newerFingerprint=repo.fingerprint()
        val secret=password.toCharArray()
        val error=runCatching { PortableBackup(context,repo).restore(archive,secret,expectedFingerprint=reviewedFingerprint) }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException&&error.message.orEmpty().startsWith("Your records changed"))
        assertEquals(newerFingerprint,repo.fingerprint())
        assertEquals(99350L,repo.snapshot().balance("euro"))
        assertTrue(secret.all { it=='\u0000' })
    }

    private suspend fun interruptedReplacement(cancel:Boolean)=coroutineScope {
        val (_,audioBytes)=audio()
        val archive=PortableBackup(context,repo).create(password.toCharArray(),true).also { files+=it }
        repo.postPayment("euro","food",640,EntryKind.EXPENSE,"Keep this newer entry",java.time.Instant.now(),"restore-concurrent-marker")
        val before=repo.fingerprint()
        val oldChunk=repo.snapshot().docs("voicechunk").single()
        fun folders()=context.noBackupFilesDir.walkTopDown().filter { it.isDirectory&&
            (it.name.startsWith("restore-")||it.name.startsWith("restored-restore-")) }.map { it.path }.toSet()
        val originalFolders=folders()
        val secret=password.toCharArray()
        val fired=CompletableDeferred<Unit>()
        val attempted=async {
            runCatching { PortableBackup(context,repo,beforeCommit={
                val caller=checkNotNull(currentCoroutineContext()[Job])
                afterPostingDelete.set {
                    fired.complete(Unit)
                    if(cancel)caller.cancel() else throw SQLiteFullException("Synthetic storage failure")
                }
            }).restore(archive,secret) }
        }
        val error=try { withTimeout(20000) { attempted.await() }.exceptionOrNull() }
        catch(timeout:TimeoutCancellationException) { throw timeout }
        catch(cancellation:CancellationException) { cancellation }
        assertTrue("The fault must occur after a real SQL delete",fired.isCompleted)
        if(cancel)assertTrue(error is CancellationException) else assertTrue(error is SQLiteFullException)
        assertTrue(secret.all { it=='\u0000' })
        assertEquals(before,repo.fingerprint())
        assertEquals(99360L,repo.snapshot().balance("euro"))
        assertEquals(oldChunk,repo.snapshot().docs("voicechunk").single())
        assertArrayEquals(audioBytes,DiaryAudio.read(context,oldChunk))
        assertEquals(originalFolders,folders())
    }
    @Test fun wrongSecretHasSafeFailureAndPreservesLedgerOriginalsAndSecretWiping()=runBlocking {
        val (session,original)=audio();val archive=PortableBackup(context,repo).create(password.toCharArray(),true).also { files+=it }
        val wrong="Synthetic incorrect phrase 2026".toCharArray()
        val failure=runCatching { PortableBackup(context,repo).restore(archive,wrong) }.exceptionOrNull()
        assertTrue("Expected a safe backup authentication failure, got $failure",failure is BackupUnlockFailure)
        assertTrue(wrong.all { it=='\u0000' })
        assertEquals(100000L,repo.snapshot().balance("euro"))
        assertArrayEquals(original,DiaryAudio.read(context,repo.snapshot().docs("voicechunk").single()))
        assertNotNull(repo.dao.document(session))
    }
    @Test fun transcriptOnlyArchiveDoesNotClaimOriginalAudio()=runBlocking {
        val (session,_)=audio();val archive=PortableBackup(context,repo).create(password.toCharArray(),false).also { files+=it }
        PortableBackup(context,repo).restore(archive,password.toCharArray())
        assertTrue(repo.snapshot().docs("voicechunk").isEmpty());assertFalse(JSONObject(repo.dao.document(session)!!.payload).getBoolean("audioIncluded"));assertEquals("دفعت 25 euro for coffee",JSONObject(repo.dao.document(session)!!.payload).getString("transcript"))
    }
    @Test fun csvCommitIsAtomicIdempotentAndRequiresSeparatePaymentAcknowledgement()=runBlocking {
        val text=TransactionCsv.template()+"2026-10-20,EXPENSE,25,EUR,euro,food,Coffee\n"
        val service=CsvImport(repo);assertEquals(1,service.commit(text,false));assertEquals(0,service.commit(text,false));assertEquals(97500L,repo.snapshot().balance("euro"))
        val changed=text.replace("Coffee","Another coffee")
        assertTrue(runCatching { service.commit(changed,false) }.isFailure);assertEquals(97500L,repo.snapshot().balance("euro"))
        assertEquals(1,service.commit(changed,true));assertEquals(95000L,repo.snapshot().balance("euro"))
        val invalid=text+"2026-10-20,EXPENSE,10,USD,euro,food,Bad currency\n"
        assertTrue(runCatching { service.commit(invalid,true) }.isFailure);assertEquals(95000L,repo.snapshot().balance("euro"))
    }
    @Test fun csvRechecksTheReviewedAccountMappingBeforeWriting():Unit=runBlocking {
        val importer=CsvImport(repo)
        val input=TransactionCsv.template()+"2026-10-20,EXPENSE,25,EUR,Euro bank,food,Coffee\n"
        val review=importer.preview(input)
        assertTrue(review.issues.isEmpty())
        repo.renameAccount("euro","Original euro bank")
        repo.createAccount("Euro bank",Currency.EUR,AccountType.ASSET,3000,null,null,"different-euro")
        val before=repo.fingerprint()
        val error=runCatching { importer.commit(input,true,review) }.exceptionOrNull()
        assertEquals("The import preview changed. Reopen the file and review it again.",error?.message)
        assertEquals(before,repo.fingerprint())
    }

    @Test fun csvDuplicateInsideTheBatchRejectsEveryRow():Unit=runBlocking {
        val importer=CsvImport(repo)
        val input=TransactionCsv.template()+"2026-10-20,EXPENSE,25,EUR,euro,food,First\n"+
            "2026-10-21,EXPENSE,25,EUR,euro,food,Second\n"
        val before=repo.fingerprint()
        val failure=runCatching { importer.commit(input,false) }.exceptionOrNull()
        assertTrue(failure?.message.orEmpty().startsWith("Row 3 resembles an existing payment"))
        assertEquals(before,repo.fingerprint())
        assertEquals(2,importer.commit(input,true))
        assertEquals(95000L,repo.snapshot().balance("euro"))
    }

    @Test fun tenThousandCsvRowsKeepExactBalanceAndImportOnlyOnce():Unit=runBlocking {
        val importer=CsvImport(repo)
        val input=buildString {
            append(TransactionCsv.template())
            for(i in 1..TransactionCsv.MAX_ROWS)append("2026-10-20,INCOME,$i,EUR,euro,,Batch row $i\n")
        }
        val before=android.os.SystemClock.elapsedRealtime()
        val preview=importer.preview(input)
        val parsed=android.os.SystemClock.elapsedRealtime()
        assertTrue(preview.issues.isEmpty())
        assertEquals(TransactionCsv.MAX_ROWS,importer.commit(input,false,preview))
        val committed=android.os.SystemClock.elapsedRealtime()
        assertEquals(0,importer.commit(input,false,preview))
        val after=repo.snapshot()
        assertEquals(10001,after.entries.size)
        assertEquals(5_000_600_000L,after.balance("euro"))
        InstrumentationRegistry.getInstrumentation().sendStatus(2,android.os.Bundle().apply {
            putString("stream","CSV_SCALE rows=10000 previewMs=${parsed-before} commitMs=${committed-parsed}\n")
        })
    }
    private suspend fun cloudRestoreGuard(stage:String,legacy:Boolean=false) {
        val permission="qa09-restore-"+UUID.randomUUID();val account=DriveUploadCheckpoint.account(permission)
        repo.dao.document(DocumentRow("device:driveAccount","device",JSONObject().put("account",account).put("revision",UUID.randomUUID().toString()).toString()))
        val privacy=repo.backupPrivacy()
        val fingerprint=repo.fingerprint()
        val archive=if(legacy)File.createTempFile("qa09-legacy-",".svbackup",context.cacheDir).apply { writeBytes(DriveBackup(repo).encrypted(password.toCharArray())) }else PortableBackup(context,repo).create(password.toCharArray(),false)
        files+=archive;repo.postPayment("euro","food",500,EntryKind.EXPENSE,"Before cloud restore",java.time.Instant.now(),"before-cloud-restore")
        if(stage=="review")repo.dao.document(DocumentRow("device:driveAccount","device",JSONObject().put("account","b".repeat(64)).put("revision",UUID.randomUUID().toString()).toString()))
        val binding=repo.dao.document("device:driveAccount");var downloads=0;var identities=0
        val stream=object:DriveStreamTransport {
            override fun request(url:String,method:String,token:String?,headers:Map<String,String>,length:Long,write:((java.io.OutputStream)->Unit)?,read:((java.io.InputStream)->Unit)?):SafeHttp.Response {
                assertEquals("GET",method);downloads++;archive.inputStream().use { requireNotNull(read).invoke(it) }
                if(stage=="write")runBlocking { repo.postPayment("euro","transport",700,EntryKind.EXPENSE,"During cloud download",java.time.Instant.now(),"during-cloud-download") }
                return SafeHttp.Response(200,emptyMap(),ByteArray(0))
            }
        }
        val json=DriveJsonTransport { _,method,_,_->assertEquals("GET",method);identities++;if(stage=="identity")runBlocking { repo.postPayment("euro","transport",700,EntryKind.EXPENSE,"During identity lookup",java.time.Instant.now(),"during-cloud-identity") };JSONObject().put("user",JSONObject().put("permissionId",permission)).toString().toByteArray() }
        val secret=password.toCharArray();val reviewed=ReviewedDriveCopy(DriveCopy("qa09_cloud","Synthetic.svbackup","2026-10-24T00:00:00Z",true),privacy)
        val error=runCatching { DriveFiles(context,repo,stream,json).restore("synthetic-token",reviewed,secret,expectedFingerprint=fingerprint.takeIf { stage=="confirm" }) }.exceptionOrNull()
        assertTrue(secret.all { it=='\u0000' })
        if(stage=="review") { assertTrue("Stale reviewed account must reject restore: $error",error is DriveAccountChanged);assertEquals(0,downloads) }
        else { assertTrue("Download-time ledger write must reject restore: $error",error is IllegalArgumentException&&error.message.orEmpty().contains("records changed"));assertEquals(if(stage=="confirm")0 else 1,downloads) }
        assertEquals(if(stage in setOf("review","confirm"))0 else 1,identities)
        assertEquals(if(stage in setOf("write","identity"))98800L else 99500L,repo.snapshot().balance("euro"));assertEquals(binding,repo.dao.document("device:driveAccount"))
    }
    @Test fun staleReviewedAccountCannotDownloadOrReplaceLocalRecords()=runBlocking { cloudRestoreGuard("review") }
    @Test fun ledgerWriteDuringCloudDownloadSurvivesFramedRestore()=runBlocking { cloudRestoreGuard("write") }
    @Test fun ledgerWriteDuringCloudDownloadSurvivesLegacyRestore()=runBlocking { cloudRestoreGuard("write",true) }
    @Test fun ledgerChangedAfterCopyConfirmationMakesNoDriveRequest()=runBlocking { cloudRestoreGuard("confirm") }
    @Test fun ledgerWriteDuringIdentityLookupIsNeverOverwritten()=runBlocking { cloudRestoreGuard("identity") }
    private suspend fun cancelledCloudDownload(duringRead:Boolean)=coroutineScope {
        val directory=File(context.cacheDir,"clean01-${UUID.randomUUID()}").apply { check(mkdir()) }
        val isolated=object:android.content.ContextWrapper(context) { override fun getCacheDir()=directory }
        val unrelated=File(directory,"keep.unknown").apply { writeText("Synthetic unrelated file") }
        val permission="clean01-${UUID.randomUUID()}"
        repo.dao.document(DocumentRow("device:driveAccount","device",JSONObject().put("account",DriveUploadCheckpoint.account(permission)).put("revision",UUID.randomUUID().toString()).toString()))
        val privacy=repo.backupPrivacy();val fingerprint=repo.fingerprint();val binding=repo.dao.document("device:driveAccount")
        val archive=PortableBackup(context,repo).create(password.toCharArray(),false).also { files+=it }
        val bytes=archive.readBytes();val owner=AtomicReference<Job?>();var reads=0
        val stream=object:DriveStreamTransport {
            override fun request(url:String,method:String,token:String?,headers:Map<String,String>,length:Long,write:((java.io.OutputStream)->Unit)?,read:((java.io.InputStream)->Unit)?):SafeHttp.Response {
                assertEquals("GET",method)
                val input=object:java.io.ByteArrayInputStream(bytes) {
                    override fun read(buffer:ByteArray,offset:Int,length:Int):Int {
                        reads++;val count=super.read(buffer,offset,if(duringRead)minOf(length,8)else length)
                        if(duringRead&&count>0)requireNotNull(owner.get()).cancel()
                        return count
                    }
                }
                input.use { requireNotNull(read).invoke(it) }
                if(!duringRead)requireNotNull(owner.get()).cancel()
                return SafeHttp.Response(200,emptyMap(),ByteArray(0))
            }
        }
        val json=DriveJsonTransport { _,_,_,_->JSONObject().put("user",JSONObject().put("permissionId",permission)).toString().toByteArray() }
        val secret=password.toCharArray()
        val attempt=async(Dispatchers.Default) {
            owner.set(currentCoroutineContext()[Job])
            DriveFiles(isolated,repo,stream,json).restore("synthetic-token",ReviewedDriveCopy(DriveCopy("clean01_copy","Synthetic.svbackup","2026-10-24T00:00:00Z",true),privacy),secret)
        }
        try {
            try { attempt.await();fail("Expected download cancellation") }catch(_:CancellationException){}
            assertTrue(secret.all { it=='\u0000' });assertEquals(fingerprint,repo.fingerprint());assertEquals(binding,repo.dao.document("device:driveAccount"))
            assertEquals("Cancelled download left encrypted staging",setOf(unrelated.name),directory.listFiles()!!.map { it.name }.toSet())
            assertEquals("Synthetic unrelated file",unrelated.readText())
            if(duringRead)assertEquals("Cancelled stream kept consuming bytes",1,reads)
        }finally { withContext(NonCancellable){attempt.cancelAndJoin()};directory.deleteRecursively();bytes.fill(0) }
    }
    @Test fun cancelledCloudDownloadDeletesItsOwnPartialFile()=runBlocking { cancelledCloudDownload(true) }
    @Test fun cancelledCloudDownloadDeletesItsFileBeforeCallerCanOwnIt()=runBlocking { cancelledCloudDownload(false) }
    private suspend fun recoveredStaging(block:suspend (android.content.Context,File)->Unit) {
        val directory=File(context.noBackupFilesDir,"clean01-${UUID.randomUUID()}").apply { check(mkdir()) }
        val isolated=object:android.content.ContextWrapper(context) {
            override fun getNoBackupFilesDir()=directory
            override fun getCacheDir()=File(directory,"cache").apply { check(isDirectory||mkdir()) }
        }
        try { block(isolated,directory) }finally { directory.deleteRecursively() }
    }
    @Test fun abandonedRestoreWorkingDirectoryIsRecovered()=runBlocking { recoveredStaging { isolated,directory->
        val root=File(directory,"restore-${UUID.randomUUID()}").apply { check(mkdir()) }
        File(root,"${UUID.randomUUID()}.aes").writeBytes(DeviceSecrets(context).seal(ByteArray(64000){7}))
        val fingerprint=repo.fingerprint()
        PortableBackup(isolated,repo).recoverStaging()
        assertEquals(fingerprint,repo.fingerprint())
        assertFalse("Abandoned restore working directory remains",root.exists())
    } }
    @Test fun abandonedCacheRecoveryPreservesFilesCreatedAfterItsSnapshot()=runBlocking { recoveredStaging { isolated,_->
        val source=PortableBackup(context,repo).create(password.toCharArray(),false).also { files+=it };val current=source.readBytes()
        val legacy=DriveBackup(repo).encrypted(password.toCharArray());val targets=mutableListOf<File>();val cache=isolated.cacheDir
        for(prefix in listOf("portable-","incoming-","drive-"))for(bytes in listOf(current,legacy))targets+=File.createTempFile(prefix,".svbackup",cache).apply { writeBytes(bytes) }
        val snapshot=cache.listFiles()!!.associateWith { android.system.Os.lstat(it.path) };val before=repo.fingerprint()
        val later=File.createTempFile("portable-",".svbackup",cache).apply { writeBytes(current) }
        PortableBackup(isolated,repo).recoverStaging(snapshot)
        assertTrue("Recognized abandoned cache files remain",targets.none { it.exists() })
        assertArrayEquals(current,later.readBytes());assertEquals(before,repo.fingerprint())
    } }
    @Test fun cacheRecoveryPreservesUnknownFormatsLinksAndExternalFiles()=runBlocking { recoveredStaging { isolated,directory->
        val source=PortableBackup(context,repo).create(password.toCharArray(),false).also { files+=it };val bytes=source.readBytes();val cache=isolated.cacheDir
        val unknown=File(cache,"portable-123.svbackup").apply { writeBytes("SVBK0003".toByteArray()+ByteArray(120)) }
        val framed=File(cache,"incoming-123.svbackup").apply { writeBytes("SVBK0002".toByteArray()+ByteArray(48)) }
        val legacy=File(cache,"drive-123.svbackup").apply { writeBytes("SVBK0001".toByteArray()+ByteArray(43)) }
        val named=File(cache,"user-copy.svbackup").apply { writeBytes(bytes) }
        val outside=File(directory,"portable-456.svbackup").apply { writeBytes(bytes) }
        val pending=File(directory,"drive-upload/pending.svbackup").apply { parentFile!!.mkdir();writeBytes(bytes) }
        val secret=File(directory,"backup-secret.v1").apply { writeBytes(byteArrayOf(7,8,9)) }
        val link=File(cache,"portable-789.svbackup");java.nio.file.Files.createSymbolicLink(link.toPath(),outside.toPath())
        val folder=File(cache,"drive-789.svbackup").apply { check(mkdir()) }
        val protected=listOf(unknown,framed,legacy,named,outside,pending,secret,link).associateWith { it.readBytes() }
        val snapshot=(cache.listFiles()!!.toList()+listOf(outside,pending,secret)).associateWith { android.system.Os.lstat(it.path) };val before=repo.fingerprint()
        PortableBackup(isolated,repo).recoverStaging(snapshot)
        protected.forEach { (file,original)->assertArrayEquals(file.name,original,file.readBytes()) }
        assertTrue(folder.isDirectory);assertTrue(java.nio.file.Files.isSymbolicLink(link.toPath()));assertEquals(before,repo.fingerprint())
    } }
    @Test fun cacheRecoveryPreservesReplacedAndModifiedPaths()=runBlocking { recoveredStaging { isolated,directory->
        val source=PortableBackup(context,repo).create(password.toCharArray(),false).also { files+=it };val bytes=source.readBytes();val cache=isolated.cacheDir
        val replaced=File.createTempFile("portable-",".svbackup",cache).apply { writeBytes(bytes) }
        val modified=File.createTempFile("incoming-",".svbackup",cache).apply { writeBytes(bytes) }
        val abandoned=File.createTempFile("drive-",".svbackup",cache).apply { writeBytes(bytes) }
        val snapshot=cache.listFiles()!!.associateWith { android.system.Os.lstat(it.path) };val before=repo.fingerprint()
        val moved=File(directory,"original.unknown");check(replaced.renameTo(moved));replaced.writeBytes(bytes)
        assertNotEquals(snapshot.getValue(replaced).st_ino,android.system.Os.lstat(replaced.path).st_ino)
        modified.appendBytes(byteArrayOf(7))
        PortableBackup(isolated,repo).recoverStaging(snapshot)
        assertArrayEquals(bytes,replaced.readBytes());assertArrayEquals(bytes,moved.readBytes());assertArrayEquals(bytes+byteArrayOf(7),modified.readBytes())
        assertFalse("Unchanged abandoned file must still be recovered",abandoned.exists());assertEquals(before,repo.fingerprint())
    } }
    @Test fun uncommittedRestoredOriginalsAreRecovered()=runBlocking { recoveredStaging { isolated,directory->
        val session=UUID.randomUUID().toString()
        val folder=File(directory,"voice/$session/restored-restore-${UUID.randomUUID()}").apply { check(mkdirs()) }
        File(folder,"0.pcm.aes").writeBytes(DeviceSecrets(context).seal(ByteArray(64000){9}))
        val fingerprint=repo.fingerprint()
        PortableBackup(isolated,repo).recoverStaging()
        assertEquals(fingerprint,repo.fingerprint())
        assertFalse("Uncommitted restored originals remain",folder.exists())
    } }
    @Test fun committedRestoredOriginalsSurviveStagingRecovery()=runBlocking { recoveredStaging { isolated,directory->
        val session=UUID.randomUUID().toString()
        val folder=File(directory,"voice/$session/restored-restore-${UUID.randomUUID()}").apply { check(mkdirs()) }
        val original=ByteArray(64000){(it%251).toByte()}
        val file=File(folder,"0.pcm.aes").apply { writeBytes(DeviceSecrets(context).seal(original)) }
        val chunk=DocumentRow("chunk:$session:0","voicechunk",JSONObject().put("session",session).put("sequence",0).put("path",file.absolutePath).put("status","done").toString())
        repo.dao.document(chunk);val fingerprint=repo.fingerprint()
        PortableBackup(isolated,repo).recoverStaging()
        assertEquals(fingerprint,repo.fingerprint());assertArrayEquals(original,DiaryAudio.read(isolated,chunk))
    } }
    @Test fun unknownAndLinkedRestoreFilesSurviveStagingRecovery()=runBlocking { recoveredStaging { isolated,directory->
        val unknown=File(directory,"restore-${UUID.randomUUID()}").apply { check(mkdir()) }
        val bytes="Synthetic unknown format".toByteArray()
        val file=File(unknown,"${UUID.randomUUID()}.aes").apply { writeBytes(bytes) }
        val outside=File(directory,"keep.aes").apply { writeBytes(DeviceSecrets(context).seal(ByteArray(64000){3})) }
        val linked=File(directory,"restore-${UUID.randomUUID()}").apply { check(mkdir()) }
        java.nio.file.Files.createSymbolicLink(File(linked,"${UUID.randomUUID()}.aes").toPath(),outside.toPath())
        val pending=File(directory,"drive-upload/pending.svbackup").apply { parentFile!!.mkdirs();writeBytes(bytes) }
        val secret=File(directory,"backup-secret.v1").apply { writeBytes(bytes) }
        PortableBackup(isolated,repo).recoverStaging()
        assertArrayEquals(bytes,file.readBytes());assertTrue(linked.exists());assertTrue(outside.isFile)
        assertArrayEquals(bytes,pending.readBytes());assertArrayEquals(bytes,secret.readBytes())
    } }
    @Test fun recoveryWaitsForActiveRestoreAndPreservesItsCommit()=runBlocking {
        val (_,original)=audio();val archive=PortableBackup(context,repo).create(password.toCharArray(),true).also { files+=it }
        recoveredStaging { isolated,_->
            val entered=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>()
            val restore=async(Dispatchers.IO) { PortableBackup(isolated,repo,beforeCommit={entered.complete(Unit);release.await()}).restore(archive,password.toCharArray()) }
            var recovery:Deferred<Unit>?=null
            try {
                withTimeout(10000){entered.await()}
                recovery=async(Dispatchers.IO) { PortableBackup(isolated,repo).recoverStaging() }
                assertNull("Recovery must wait for the active restore audio lock",withTimeoutOrNull(250){recovery.await();true})
                release.complete(Unit);restore.await();recovery.await()
                assertArrayEquals(original,DiaryAudio.read(isolated,repo.snapshot().docs("voicechunk").single()))
            }finally { withContext(NonCancellable) { release.complete(Unit);restore.cancelAndJoin();recovery?.cancelAndJoin() } }
        }
    }
    @Test fun successfulCloudRestoreDisconnectsImportedConsentInBothFormatsAndLanguages()=runBlocking {
        for(legacy in listOf(false,true))for(ar in listOf(false,true)) {
            val permission="qa09-accepted-"+UUID.randomUUID();val account=DriveUploadCheckpoint.account(permission)
            repo.dao.document(DocumentRow("device:driveAccount","device",JSONObject().put("account",account).put("revision",UUID.randomUUID().toString()).toString()))
            repo.setting("language",if(ar)"ar"else"en");for(key in listOf("driveConnected","backupEnabled","appLock"))repo.setting(key,"true")
            val privacy=repo.backupPrivacy();val balance=repo.snapshot().balance("euro")
            val archive=if(legacy)File.createTempFile("qa09-accepted-",".svbackup",context.cacheDir).apply { writeBytes(DriveBackup(repo).encrypted(password.toCharArray())) }else PortableBackup(context,repo).create(password.toCharArray(),false)
            files+=archive;repo.postPayment("euro","food",500,EntryKind.EXPENSE,"After accepted backup",java.time.Instant.now())
            var downloads=0;var identities=0
            val stream=object:DriveStreamTransport {
                override fun request(url:String,method:String,token:String?,headers:Map<String,String>,length:Long,write:((java.io.OutputStream)->Unit)?,read:((java.io.InputStream)->Unit)?):SafeHttp.Response {
                    assertEquals("GET",method);downloads++;archive.inputStream().use { requireNotNull(read).invoke(it) };return SafeHttp.Response(200,emptyMap(),ByteArray(0))
                }
            }
            val json=DriveJsonTransport { _,method,_,_->assertEquals("GET",method);identities++;JSONObject().put("user",JSONObject().put("permissionId",permission)).toString().toByteArray() }
            val secret=password.toCharArray();DriveFiles(context,repo,stream,json).restore("synthetic-token",ReviewedDriveCopy(DriveCopy("qa09_accepted","Accepted.svbackup","2026-10-24T00:00:00Z",true),privacy),secret)
            assertEquals(1,downloads);assertEquals(1,identities);assertTrue(secret.all { it=='\u0000' });assertEquals(balance,repo.snapshot().balance("euro"));assertNull(repo.dao.document("device:driveAccount"));assertNotEquals(privacy.epoch,repo.restoreEpoch())
            val settings=repo.metadata(listOf("setting"));for(key in listOf("driveConnected","backupEnabled","appLock"))assertEquals("false",settings.setting(key,""))
            assertTrue(settings.setting("backupLastError","").startsWith(if(ar)"تمت الاستعادة."else"Restore complete."))
        }
    }
    @Test fun accountChangeAfterFramedValidationIsGuardedInsideRestoreCommit()=runBlocking {
        repo.dao.document(DocumentRow("device:driveAccount","device",JSONObject().put("account","a".repeat(64)).put("revision",UUID.randomUUID().toString()).toString()));val privacy=repo.backupPrivacy()
        val archive=PortableBackup(context,repo).create(password.toCharArray(),false).also { files+=it };repo.postPayment("euro","food",500,EntryKind.EXPENSE,"Before validation",java.time.Instant.now())
        val changed=DocumentRow("device:driveAccount","device",JSONObject().put("account","b".repeat(64)).put("revision",UUID.randomUUID().toString()).toString())
        val restore=PortableBackup(context,repo) { repo.dao.document(changed) };val secret=password.toCharArray();val error=runCatching { restore.restore(archive,secret,privacy=privacy) }.exceptionOrNull()
        assertTrue("Commit guard must keep the later account change outside its transaction: $error",error is DriveAccountChanged);assertEquals(changed,repo.dao.document("device:driveAccount"));assertEquals(99500L,repo.snapshot().balance("euro"));assertTrue(secret.all { it=='\u0000' })
    }
    private suspend fun staleRestoreContext(legacy:Boolean) {
        repo.dao.document(DocumentRow("device:driveAccount","device",JSONObject().put("account","a".repeat(64)).put("revision",UUID.randomUUID().toString()).toString()))
        val privacy=repo.backupPrivacy()
        val archive=if(legacy)File.createTempFile("qa09-legacy-",".svbackup",context.cacheDir).apply { writeBytes(DriveBackup(repo).encrypted(password.toCharArray())) }else PortableBackup(context,repo).create(password.toCharArray(),false)
        files+=archive;repo.postPayment("euro","food",500,EntryKind.EXPENSE,"Preserve newer wallet",java.time.Instant.now())
        repo.dao.document(DocumentRow("device:driveAccount","device",JSONObject().put("account","b".repeat(64)).put("revision",UUID.randomUUID().toString()).toString()))
        val binding=repo.dao.document("device:driveAccount");val secret=password.toCharArray()
        val error=runCatching { PortableBackup(context,repo).restore(archive,secret,privacy=privacy) }.exceptionOrNull()
        assertTrue("Restore commit must reject its stale account: $error",error is DriveAccountChanged);assertEquals(99500L,repo.snapshot().balance("euro"));assertEquals(binding,repo.dao.document("device:driveAccount"));assertTrue(secret.all { it=='\u0000' })
    }
    @Test fun staleAccountCannotCommitAFramedRestore()=runBlocking { staleRestoreContext(false) }
    @Test fun staleAccountCannotCommitALegacyRestore()=runBlocking { staleRestoreContext(true) }
    @Test fun alreadyCancelledRestoreWipesItsSecretBeforeFileAccess()=runBlocking {
        val secret=password.toCharArray();val absent=File(context.cacheDir,"qa09-absent-"+UUID.randomUUID())
        launch(start=CoroutineStart.UNDISPATCHED) { currentCoroutineContext()[Job]!!.cancel();try { PortableBackup(context,repo).restore(absent,secret);fail("Cancelled restore succeeded") }catch(expected:CancellationException){} }.join()
        assertTrue("Cancelled restore retained its secret",secret.all { it=='\u0000' });assertFalse(absent.exists())
    }
    @Test fun alreadyCancelledArchiveCreationWipesItsSecret()=runBlocking {
        val secret=password.toCharArray();val fingerprint=repo.fingerprint()
        launch(start=CoroutineStart.UNDISPATCHED) {
            currentCoroutineContext()[Job]!!.cancel()
            try { PortableBackup(context,repo).create(secret,false).also { files+=it };fail("Cancelled creation succeeded") }catch(_:CancellationException){}
        }.join()
        assertEquals(fingerprint,repo.fingerprint())
        assertTrue("Cancelled archive creation retained its secret",secret.all { it=='\u0000' })
    }
    @Test fun cancelledArchiveReturnDeletesItsFileBeforeCallerCanOwnIt()=runBlocking {
        val directory=File(context.cacheDir,"clean01-create-${UUID.randomUUID()}").apply { check(mkdir()) }
        val isolated=object:android.content.ContextWrapper(context) { override fun getCacheDir()=directory }
        val unrelated=File(directory,"keep.unknown").apply { writeText("Synthetic unrelated file") }
        val fingerprint=repo.fingerprint();val secret=password.toCharArray();val returned=CompletableDeferred<Unit>()
        val returning=object:CoroutineDispatcher() {
            override fun dispatch(context:kotlin.coroutines.CoroutineContext,block:Runnable) {
                context[Job]!!.cancel();returned.complete(Unit);Dispatchers.Default.dispatch(context,block)
            }
        }
        val attempt=async(returning,start=CoroutineStart.UNDISPATCHED) {
            PortableBackup(isolated,repo).create(secret,false).also { files+=it }
            fail("Cancelled return handed its file to the caller")
        }
        try {
            try { withTimeout(10000){attempt.await()};fail("Expected return cancellation") }
            catch(timeout:TimeoutCancellationException){throw timeout}catch(_:CancellationException){}
            assertTrue("Return dispatcher must have delivered cancellation",returned.isCompleted)
            assertTrue(secret.all { it=='\u0000' });assertEquals(fingerprint,repo.fingerprint())
            assertEquals("Cancelled creation left encrypted staging",setOf(unrelated.name),directory.listFiles()!!.map { it.name }.toSet())
            assertEquals("Synthetic unrelated file",unrelated.readText())
        }finally { withContext(NonCancellable){attempt.cancelAndJoin()};directory.deleteRecursively() }
    }
    @Test fun newerLedgerWriteDuringValidatedRestoreIsNeverLost()=runBlocking {
        val archive=PortableBackup(context,repo).create(password.toCharArray(),false).also { files+=it }
        repo.postPayment("euro","food",500,EntryKind.EXPENSE,"Before restore",java.time.Instant.now(),"before-restore")
        val restore=PortableBackup(context,repo) { repo.postPayment("euro","transport",700,EntryKind.EXPENSE,"Arrived during restore",java.time.Instant.now(),"during-restore") }
        val result=runCatching { restore.restore(archive,password.toCharArray()) }
        assertTrue(result.isFailure);assertTrue(result.exceptionOrNull()!!.message.orEmpty().contains("records changed"))
        val s=repo.snapshot();assertEquals(98800L,s.balance("euro"));assertTrue(s.entries.any { it.idempotencyKey=="before-restore" });assertTrue(s.entries.any { it.idempotencyKey=="during-restore" })
    }

}

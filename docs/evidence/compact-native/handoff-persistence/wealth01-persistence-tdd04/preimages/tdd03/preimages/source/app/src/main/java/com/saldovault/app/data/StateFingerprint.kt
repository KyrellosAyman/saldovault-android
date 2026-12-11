package com.saldovault.app.data

import androidx.room.withTransaction
import com.saldovault.core.Posting
import java.nio.ByteBuffer
import java.security.MessageDigest

/** Optimistic restore guard: detect any ledger/configuration mutation during archive verification. */
suspend fun VaultRepository.fingerprint():String=db.withTransaction {
    val digest=MessageDigest.getInstance("SHA-256")
    fun field(value:String) {
        val bytes=value.toByteArray(Charsets.UTF_8)
        digest.update(ByteBuffer.allocate(4).putInt(bytes.size).array());digest.update(bytes);bytes.fill(0)
    }
    dao.accounts().sortedBy { it.id }.forEach { a->field("account");field(a.id);field(a.name);field(a.currency);field(a.type);field(a.archived.toString()) }
    dao.entries().map { it.domain() }.sortedBy { it.id }.forEach { e->
        field("entry");field(JsonCodec.entry(e.copy(postings=e.postings.sortedWith(compareBy<Posting>{it.accountId}.thenBy { it.signedMinor }.thenBy { it.currency.name }.thenBy { it.categoryId.orEmpty() }))).toString())
    }
    dao.documents().sortedBy { it.id }.forEach { d->field("document");field(d.id);field(d.kind);field(d.payload);field(d.updatedAt.toString()) }
    digest.digest().joinToString(""){"%02x".format(it)}
}

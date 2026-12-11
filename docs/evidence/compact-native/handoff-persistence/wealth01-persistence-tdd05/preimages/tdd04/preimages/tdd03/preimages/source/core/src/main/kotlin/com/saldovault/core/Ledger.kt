package com.saldovault.core

import java.time.Instant
import java.util.UUID
import java.math.BigInteger

enum class AccountType { ASSET, LIABILITY, INCOME, EXPENSE, EQUITY, CLEARING }
data class Account(val id: String, val name: String, val currency: Currency, val type: AccountType, val archived: Boolean = false)
data class Posting(val accountId: String, val signedMinor: Long, val currency: Currency, val categoryId: String? = null)
enum class EntryKind { EXPENSE, INCOME, TRANSFER, REFUND, OPENING, ADJUSTMENT, REVERSAL, INSTALLMENT }
data class JournalEntry(
    val id: String, val idempotencyKey: String, val kind: EntryKind, val occurredAt: Instant,
    val note: String, val postings: List<Posting>, val fxSnapshotId: String? = null,
    val evidenceId: String? = null, val reversesId: String? = null
) {
    fun validate(accounts: Map<String, Account>) {
        require(id.isNotBlank() && idempotencyKey.isNotBlank() && postings.size >= 2)
        require(postings.any { it.signedMinor != 0L })
        val totals = mutableMapOf<Currency, BigInteger>()
        for(p in postings) {
            val a = requireNotNull(accounts[p.accountId]) { "Unknown account" }
            require(a.currency == p.currency) { "Posting currency does not match native account" }
            require(!a.archived || kind == EntryKind.REVERSAL) { "Archived account" }
            totals[p.currency] = (totals[p.currency] ?: BigInteger.ZERO) + BigInteger.valueOf(p.signedMinor)
        }
        require(totals.values.all { it.signum() == 0 }) { "Journal does not balance per currency" }
    }
    fun reversal(key: String, at: Instant) = copy(
        id = UUID.randomUUID().toString(), idempotencyKey = key, occurredAt = at,
        kind = EntryKind.REVERSAL, postings = postings.map { it.copy(signedMinor = Math.negateExact(it.signedMinor)) }, reversesId = id
    )
}

object Ledger {
    fun isManagedAccountId(id:String)=id.startsWith("managed:")
    fun isFundingAccount(account:Account)=account.type in userTypes&&!account.archived&&!isManagedAccountId(account.id)
    fun installment(id:String,key:String,from:Account,principalAccount:Account,chargesAccount:Account,principal:Long,charges:Long,at:Instant,note:String,fx:String?,evidence:String?=null):JournalEntry {
        require(isFundingAccount(from)&&principal>=0&&charges>=0&&Math.addExact(principal,charges)>0)
        require(principalAccount.id!=from.id&&principalAccount.type in setOf(AccountType.EXPENSE,AccountType.LIABILITY)&&chargesAccount.type==AccountType.EXPENSE)
        require(listOf(principalAccount,chargesAccount).all { it.currency==from.currency&&!it.archived })
        val p=mutableListOf(Posting(from.id,Math.negateExact(Math.addExact(principal,charges)),from.currency))
        if(principal>0)p+=Posting(principalAccount.id,principal,from.currency,principalAccount.id.takeIf { principalAccount.type==AccountType.EXPENSE })
        if(charges>0)p+=Posting(chargesAccount.id,charges,from.currency,chargesAccount.id)
        return JournalEntry(id,key,EntryKind.INSTALLMENT,at,note,p,fx,evidence)
    }
    fun splitPayment(id:String,key:String,account:Account,parts:List<Pair<Account,Money>>,at:Instant,note:String, snapshotId:String?=null):JournalEntry {
        require(isFundingAccount(account) && parts.isNotEmpty())
        require(parts.all { (category,amount)->category.type==AccountType.EXPENSE&&!category.archived&&category.currency==account.currency&&amount.currency==account.currency&&amount.minor>0 })
        val total=parts.fold(0L){n,p->Math.addExact(n,p.second.minor)}
        return JournalEntry(id,key,EntryKind.EXPENSE,at,note,listOf(Posting(account.id,Math.negateExact(total),account.currency))+parts.map { (c,m)->Posting(c.id,m.minor,m.currency,c.id) },snapshotId)
    }
    fun reconcile(id:String,key:String,account:Account,equity:Account,recorded:Long,actual:Money,at:Instant,note:String):JournalEntry? {
        require(isFundingAccount(account) && equity.type==AccountType.EQUITY && actual.currency==account.currency && equity.currency==account.currency)
        val difference=Math.subtractExact(actual.minor,recorded)
        if(difference==0L)return null
        return JournalEntry(id,key,EntryKind.ADJUSTMENT,at,note,listOf(Posting(account.id,difference,account.currency),Posting(equity.id,Math.negateExact(difference),account.currency)))
    }
    fun payment(id: String, key: String, account: Account, categoryAccount: Account, amount: Money,
                kind: EntryKind, note: String, at: Instant, snapshotId: String? = null, evidenceId: String? = null): JournalEntry {
        require(amount.minor > 0 && amount.currency == account.currency && amount.currency == categoryAccount.currency)
        require(isFundingAccount(account))
        require(kind in setOf(EntryKind.EXPENSE, EntryKind.INCOME, EntryKind.REFUND, EntryKind.OPENING))
        require(when(kind) { EntryKind.EXPENSE, EntryKind.REFUND -> categoryAccount.type == AccountType.EXPENSE
            EntryKind.INCOME -> categoryAccount.type == AccountType.INCOME
            else -> categoryAccount.type == AccountType.EQUITY })
        val direction = if(kind == EntryKind.EXPENSE) -1 else 1
        return JournalEntry(id, key, kind, at, note, listOf(
            Posting(account.id, amount.minor * direction, amount.currency),
            Posting(categoryAccount.id, amount.minor * -direction, amount.currency, categoryAccount.id)
        ), snapshotId, evidenceId)
    }
    fun transfer(id: String, key: String, from: Account, to: Account, debit: Money, credit: Money,
                 at: Instant, note: String, fee: Money? = null, feeAccount: Account? = null, snapshotId:String?=null): JournalEntry {
        require(from.id != to.id && isFundingAccount(from) && isFundingAccount(to))
        require(debit.currency == from.currency && credit.currency == to.currency && debit.minor > 0 && credit.minor > 0)
        val p = mutableListOf(Posting(from.id, -debit.minor, debit.currency), Posting(to.id, credit.minor, credit.currency))
        if(debit.currency == credit.currency) require(debit.minor == credit.minor)
        else { p += Posting(clearingId(debit.currency), debit.minor, debit.currency); p += Posting(clearingId(credit.currency), -credit.minor, credit.currency) }
        if(fee != null && fee.minor != 0L) {
            require(fee.minor > 0 && fee.currency == from.currency && feeAccount?.type == AccountType.EXPENSE && feeAccount.currency == fee.currency)
            p += Posting(from.id, -fee.minor, fee.currency); p += Posting(feeAccount.id, fee.minor, fee.currency, feeAccount.id)
        }
        return JournalEntry(id,key,EntryKind.TRANSFER,at,note,p,snapshotId)
    }
    fun balance(accountId: String, entries: List<JournalEntry>): Long = entries.asSequence().flatMap { it.postings.asSequence() }
        .filter { it.accountId == accountId }.sumOf { BigInteger.valueOf(it.signedMinor) }.let {
            if(it.bitLength()>63)throw ArithmeticException("Balance exceeds supported integer range")
            it.toLong()
        }
    fun clearingId(currency: Currency) = "system:fx:$currency"
    val userTypes = setOf(AccountType.ASSET, AccountType.LIABILITY)
}

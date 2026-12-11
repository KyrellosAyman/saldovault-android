package com.saldovault.core

import org.junit.Assert.*
import org.junit.Test

class SecurityCaptureTest {
    private val categories=listOf(Category("food","Food","الطعام","food","#D9B76A",listOf("dinner","coffee","مطعم","قهوة")),Category("transport","Transport","مواصلات","car","#8DB7F2",listOf("taxi","uber","تاكسي")))
    private val accounts=listOf(Account("cash","Cash",Currency.EGP,AccountType.ASSET),Account("bank","Bank",Currency.EGP,AccountType.ASSET),Account("card","Card",Currency.EGP,AccountType.LIABILITY))
    private val instruments=listOf(Instrument("cash",PaymentMethod.CASH),Instrument("bank",PaymentMethod.DEBIT,"4821"),Instrument("card",PaymentMethod.CREDIT,"9216"))
    @Test fun encryptedBackupRoundTrip() { val p="correct horse recovery secret".toCharArray();val bytes="بيانات مالية private ledger".toByteArray();val encrypted=BackupCrypto.encrypt(bytes,p);assertFalse(String(encrypted).contains("private ledger"));assertArrayEquals(bytes,BackupCrypto.decrypt(encrypted,p)) }
    @Test fun backupEncryptionIsRandomized() { val p="correct horse recovery secret".toCharArray();assertFalse(BackupCrypto.encrypt(byteArrayOf(1),p).contentEquals(BackupCrypto.encrypt(byteArrayOf(1),p))) }
    @Test(expected=javax.crypto.AEADBadTagException::class) fun wrongSecretRejected() { BackupCrypto.decrypt(BackupCrypto.encrypt(byteArrayOf(1),"valid long recovery secret".toCharArray()),"wrong long recovery secret".toCharArray()) }
    @Test(expected=javax.crypto.AEADBadTagException::class) fun tamperingRejected() { val p="valid long recovery secret".toCharArray();val b=BackupCrypto.encrypt(byteArrayOf(1),p);b[b.lastIndex]=(b.last().toInt() xor 1).toByte();BackupCrypto.decrypt(b,p) }
    @Test(expected=IllegalArgumentException::class) fun malformedBackupRejected() { BackupCrypto.decrypt(ByteArray(80),"valid long recovery secret".toCharArray()) }
    @Test fun aliasesWorkAcrossArabicEnglish() { assertEquals("food",CategoryResolver.resolve("قهوة في الصباح",categories).categoryId);assertEquals("transport",CategoryResolver.resolve("Uber to work",categories).categoryId) }
    @Test fun unknownMeaningIsNotInvented() { assertNull(CategoryResolver.resolve("something unusual",categories).categoryId) }
    @Test fun correctionsLearnLocally() { assertEquals("food",CategoryResolver.resolve("At my favorite place",categories,mapOf("at my favorite place" to "food")).categoryId) }
    @Test fun aliasDoesNotMatchInsideAnotherWord() { assertNull(CategoryResolver.resolve("superb investment",categories).categoryId) }
    @Test fun clearDebitMessageUsesMappedAccount() { val c=FinancialParser.parse("I paid 250 EGP dinner debit card ending 4821",accounts,instruments,categories).single();assertEquals(25000L,c.amount!!.minor);assertEquals("bank",c.accountId);assertEquals("food",c.categoryId);assertTrue(c.canAutoPost(true,true,false)) }
    @Test fun currentBalanceIsNotAnExpense() { val c=FinancialParser.parse("I paid EGP 250 dinner debit card ending 4821. Available balance EGP 5000",accounts,instruments,categories);assertTrue(c.any { it.amount?.minor==25000L });assertFalse(c.any { it.canAutoPost(true,true,false)&&it.amount?.minor==500000L }) }
    @Test fun debitAndCreditRemainDistinct() { val c=FinancialParser.parse("I paid 250 جنيه dinner credit card",accounts,instruments,categories).single();assertEquals("card",c.accountId);assertEquals(PaymentMethod.CREDIT,c.method) }
    @Test fun futureOrNegativeStatementsNeverAutoPost() { val c=FinancialParser.parse("I paid 250 EGP dinner cash tomorrow",accounts,instruments,categories).single();assertFalse(c.canAutoPost(true,true,false)) }
    @Test fun untrustedOrDuplicateNeverAutoPost() { val c=FinancialParser.parse("I paid 250 EGP dinner cash",accounts,instruments,categories).single();assertFalse(c.canAutoPost(false,true,false));assertFalse(c.canAutoPost(true,false,false));assertFalse(c.canAutoPost(true,true,true)) }
    @Test fun arabicDigitsAndMixedWords() { val c=FinancialParser.parse("دفعت ٢٥٠ جنيه dinner credit card",accounts,instruments,categories).single();assertEquals(25000L,c.amount!!.minor);assertEquals("card",c.accountId) }
    @Test fun twoExplicitExpensesProduceTwoCandidates() { val c=FinancialParser.parse("I paid 250 EGP dinner credit card; I paid 70 EGP taxi debit",accounts,instruments,categories);assertEquals(2,c.size);assertEquals(setOf(25000L,7000L),c.map { it.amount?.minor }.toSet()) }
}

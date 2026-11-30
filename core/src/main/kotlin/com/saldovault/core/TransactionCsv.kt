package com.saldovault.core

import java.time.LocalDate

data class ImportTransaction(val row:Int,val date:LocalDate,val kind:EntryKind,val amount:Money,val accountId:String,val categoryId:String?,val note:String,val key:String)
data class ImportIssue(val row:Int,val message:String)
data class ImportPreview(val transactions:List<ImportTransaction>,val issues:List<ImportIssue>)

/** Explicit columns avoid guessing bank debit signs, currencies or account identity. No mutation. */
object TransactionCsv {
    val columns=listOf("date","type","amount","currency","account","category","note")
    const val MAX_ROWS=10000
    fun template()=columns.joinToString(",")+"\r\n"
    fun parse(text:String,accounts:List<Account>,categories:List<Category>,today:LocalDate):ImportPreview {
        require(text.length<=8*1024*1024) { "CSV exceeds 8 MB" }
        val rows=read(text.removePrefix("\uFEFF"));require(rows.isNotEmpty()&&rows[0].map { it.trim().lowercase() }==columns) { "Use columns: "+columns.joinToString(", ") }
        val result=mutableListOf<ImportTransaction>();val issues=mutableListOf<ImportIssue>()
        val eligible=accounts.filter(Ledger::isFundingAccount)
        val accountsById=eligible.indices.groupBy { eligible[it].id }
        val accountsByName=eligible.indices.groupBy { CategoryResolver.normalize(eligible[it].name) }
        val categoriesById=categories.indices.groupBy { categories[it].id }
        val categoriesByName=categories.indices.flatMap { i->listOf(categories[i].english,categories[i].arabic)
            .map(CategoryResolver::normalize).distinct().map { it to i } }.groupBy({ it.first },{ it.second })
        val file=FinancialParser.fingerprint(text.removePrefix("\uFEFF").replace("\r\n","\n"))
        rows.drop(1).forEachIndexed { i,values->
            if(values.all { it.isBlank() })return@forEachIndexed
            val row=i+2
            try {
                require(values.size==columns.size) { "Expected seven columns" }
                val date=LocalDate.parse(Digits.normalize(values[0].trim()));require(date<=today) { "Future date needs a recurring plan" }
                val kind=EntryKind.valueOf(values[1].trim().uppercase());require(kind in setOf(EntryKind.EXPENSE,EntryKind.INCOME,EntryKind.REFUND)) { "Type must be EXPENSE, INCOME or REFUND" }
                val currency=Currency.valueOf(values[3].trim().uppercase());val rawAmount=Digits.normalize(values[2].trim());val normalizedAmount=if(rawAmount.matches(Regex("[+]?\\d{1,3}(?:,\\d{3})+(?:\\.\\d{1,2})?")))rawAmount.replace(",","")else rawAmount;val amount=Money.parse(normalizedAmount,currency);require(amount.minor>0) { "Amount must be positive" }
                val account=(accountsById[values[4].trim()].orEmpty()+accountsByName[CategoryResolver.normalize(values[4])].orEmpty())
                    .distinct().singleOrNull()?.let(eligible::get)
                require(account!=null&&account.currency==currency) { "Account must match one active account in this currency" }
                val category=if(kind==EntryKind.INCOME)null else (categoriesById[values[5].trim()].orEmpty()+categoriesByName[CategoryResolver.normalize(values[5])].orEmpty())
                    .distinct().singleOrNull()?.let(categories::get)
                require(kind==EntryKind.INCOME||category!=null) { "Category must match one existing category" }
                require(kind!=EntryKind.EXPENSE||category?.archivedAt==null) { "Choose an active category" }
                require(values[6].length<=2000) { "Note exceeds 2,000 characters" }
                result+=ImportTransaction(row,date,kind,amount,account.id,category?.id,values[6],"csv:$file:$row")
            }catch(e:Exception) { issues+=ImportIssue(row,e.message?:"Invalid transaction") }
        }
        return ImportPreview(result,issues)
    }
    /** RFC 4180 quoted separators, escaped quotes, embedded newlines and CRLF. */
    private fun read(text:String):List<List<String>> {
        val result=mutableListOf<List<String>>();var row=mutableListOf<String>();val field=StringBuilder();var quoted=false;var closed=false;var i=0
        fun endField(){row+=field.toString();field.setLength(0);closed=false}
        fun endRow(){endField();result+=row;row=mutableListOf();require(result.size<=MAX_ROWS+1) { "CSV exceeds 10,000 rows" }}
        while(i<text.length) {
            val c=text[i]
            if(quoted) {
                if(c=='"') { if(i+1<text.length&&text[i+1]=='"'){field.append('"');i++}else{quoted=false;closed=true} }
                else field.append(c)
            }else when(c) {
                '"'->{require(field.isEmpty()&&!closed) { "Unexpected quote in CSV" };quoted=true}
                ','->endField()
                '\n'->endRow()
                '\r'->{require(i+1<text.length&&text[i+1]=='\n') { "Use LF or CRLF line endings" };i++;endRow()}
                else->{require(!closed) { "Unexpected text after a quoted field" };field.append(c)}
            }
            i++
        }
        require(!quoted) { "Unclosed quoted CSV field" }
        if(field.isNotEmpty()||row.isNotEmpty()||closed)endRow()
        return result
    }
}

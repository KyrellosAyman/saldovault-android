@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.saldovault.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.saldovault.app.data.*
import com.saldovault.app.data.ManualAssets
import com.saldovault.core.*
import java.math.BigInteger
import java.math.BigDecimal
import java.math.RoundingMode
import com.saldovault.core.ManualAssets as AssetLedger
import java.util.UUID
import org.json.JSONObject
import com.saldovault.app.integration.CardStatements

@Composable internal fun groupLabel(group:AccountGroup):String {
    val original=AccountOrganization.defaultGroups.firstOrNull { it.id==group.id }
    if(original?.name!=group.name)return group.name
    return when(group.id) {
        "cash"->tr("Cash","النقدية"); "bank"->tr("Bank accounts","الحسابات البنكية"); "credit"->tr("Credit cards","بطاقات الائتمان")
        "debit"->tr("Debit cards","بطاقات الخصم"); "savings"->tr("Savings","المدخرات"); "prepaid"->tr("Prepaid","مسبقة الدفع")
        "investments"->tr("Investments","الاستثمارات"); "gold"->tr("Gold","الذهب"); "overdraft"->tr("Overdrafts","السحب على المكشوف")
        "loan"->tr("Loans","القروض"); "insurance"->tr("Insurance","التأمين"); else->tr("Other","أخرى")
    }
}

@Composable internal fun AccountGroupPicker(s:VaultState,model:VaultModel,account:AccountRow) {
    val organization=remember(s.documents,s.accounts) { AccountOrganizationStore.read(s) }
    Choice(tr("Account group","مجموعة الحساب"),organization.assignments[account.id].orEmpty(),
        listOf("" to tr("Automatic","تلقائي"))+organization.groups.filterNot { it.archived }.map { it.id to groupLabel(it) }) { selected ->
        model.execute { AccountOrganizationStore.update(model.repo) { it.assign(account.id,selected.ifBlank { null }) } }
    }
}

@Composable internal fun AccountGroupsPage(s:VaultState,model:VaultModel,archived:Boolean) {
    val organization=remember(s.documents,s.accounts) { AccountOrganizationStore.read(s) }
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    val busy=LocalBusy.current
    val all=organization.groups.filter { it.archived==archived }
    if(!archived)Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        Caption(tr("Organize your accounts without changing their balances.","رتّب حساباتك دون تغيير أرصدتها."))
    }
    if(!archived)Button(onClick={editId="new"},enabled=!busy,modifier=Modifier.fillMaxWidth().testTag("group-add")){Icon(Icons.Default.Add,null);Spacer(Modifier.width(8.dp));Text(tr("New group","مجموعة جديدة"))}
    if(all.isEmpty())Notice(tr("No archived groups.","لا توجد مجموعات مؤرشفة."))
    all.forEach { group ->
        val assigned=s.userAccounts().count { AccountOrganizationStore.groupFor(s,it,organization)==group.id }
        SurfaceCard(Modifier.testTag("account-group-${group.id}")) {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(groupLabel(group),style=MaterialTheme.typography.titleMedium);Caption(tr("Accounts: ","الحسابات: ")+assigned) }
                TextButton(enabled=!busy,onClick={editId=group.id}){Text(tr("Edit","تعديل"))}
            }
            FlowRow(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                if(!archived) {
                    val index=organization.groups.indexOf(group)
                    TextButton(enabled=!busy&&index>0,onClick={model.execute { AccountOrganizationStore.update(model.repo){ it.move(group.id,-1) } }}){Text(tr("↑ Move up","↑ لأعلى"))}
                    TextButton(enabled=!busy&&index<organization.groups.lastIndex,onClick={model.execute { AccountOrganizationStore.update(model.repo){ it.move(group.id,1) } }}){Text(tr("↓ Move down","↓ لأسفل"))}
                    if(group.id !in AccountOrganization.protectedIds)TextButton(enabled=!busy&&assigned==0,onClick={model.execute { AccountOrganizationStore.update(model.repo){ it.archive(group.id,true) } }}){Text(tr("Archive","أرشفة"))}
                } else TextButton(enabled=!busy,onClick={model.execute { AccountOrganizationStore.update(model.repo){ it.archive(group.id,false) } }}){Text(tr("Restore","استعادة"))}
            }
        }
    }
    editId?.let { id ->
        val selected=organization.groups.firstOrNull { it.id==id }
        var name by rememberSaveable(id) { mutableStateOf(selected?.name.orEmpty()) }
        val newId=rememberSaveable(id){ "group-${UUID.randomUUID()}" }
        val duplicate=organization.groups.any { it.id!=id&&it.name.equals(name.trim(),ignoreCase=true) }
        Editor(if(selected==null)tr("New account group","مجموعة حساب جديدة")else tr("Rename group","تغيير اسم المجموعة"),{editId=null},{
            if(name.isNotBlank()&&name.trim().length<=80&&!duplicate)model.execute(onSuccess={editId=null}) { AccountOrganizationStore.update(model.repo) { old ->
                old.copy(groups=if(selected==null)old.groups+AccountGroup(newId,name.trim())else old.groups.map { if(it.id==id)it.copy(name=name.trim())else it })
            } }
        }) { Field(tr("Group name","اسم المجموعة"),name,{name=it},error=if(duplicate)tr("This name already exists","هذا الاسم موجود بالفعل")else if(name.trim().length !in 1..80)tr("Enter a name (1–80 characters)","أدخل اسماً من ١ إلى ٨٠ حرفاً")else null) }
    }
}

@Composable internal fun ManageAccountsPage(s:VaultState,archived:Boolean,onAdd:()->Unit,onAccount:(String)->Unit) {
    val organization=remember(s.documents,s.accounts) { AccountOrganizationStore.read(s) }
    val rows=s.userAccounts().filter { it.archived==archived }
    if(!archived)Button(onClick=onAdd,modifier=Modifier.fillMaxWidth()){Icon(Icons.Default.Add,null);Spacer(Modifier.width(8.dp));Text(tr("Add account","إضافة حساب"))}
    if(rows.isEmpty())Notice(if(archived)tr("No archived accounts. Archived balances and history are retained.","لا توجد حسابات مؤرشفة. يتم الاحتفاظ بالأرصدة والسجل.")else tr("No active accounts.","لا توجد حسابات نشطة."))
    organization.groups.filterNot { it.archived }.forEach { group ->
        val accounts=rows.filter { AccountOrganizationStore.groupFor(s,it,organization)==group.id }
        if(accounts.isNotEmpty()) {
            SectionLabel(groupLabel(group))
            accounts.forEach { a->MenuRow(accountDisplayName(s,a.id,LocalArabic.current),value=a.currency,modifier=Modifier.testTag("manage-account-${a.id}")){onAccount(a.id)} }
        }
    }
}

@Composable internal fun IncomeCategoriesPage(s:VaultState,model:VaultModel) {
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    val categories=remember(s.documents){ IncomeCategories.read(s) }
    MenuRow(tr("Uncategorized income","دخل غير مصنف"),value=tr("Default","افتراضي")) { model.report("Existing and imported uncategorized income remains here.","يبقى الدخل غير المصنف السابق والمستورد هنا.") }
    Button(onClick={editId="new"},modifier=Modifier.fillMaxWidth().testTag("income-category-add")){Icon(Icons.Default.Add,null);Spacer(Modifier.width(8.dp));Text(tr("New income category","فئة دخل جديدة"))}
    categories.forEach { c ->
        SurfaceCard {
            MenuRow(c.name,value=if(c.archived)tr("Archived","مؤرشفة")else null){editId=c.id}
            TextButton(enabled=!LocalBusy.current,onClick={model.execute { IncomeCategories.save(model.repo,c.id,c.name,!c.archived) }}){Text(if(c.archived)tr("Restore","استعادة")else tr("Archive","أرشفة"))}
        }
    }
    editId?.let { id ->
        val old=categories.firstOrNull { it.id==id }; val key=rememberSaveable(id){old?.id?:"income-category-${UUID.randomUUID()}"}
        var name by rememberSaveable(id){mutableStateOf(old?.name.orEmpty())}
        val invalid=name.trim().length !in 1..80||categories.any { it.id!=id&&it.name.equals(name.trim(),true) }
        Editor(tr("Income category","فئة الدخل"),{editId=null},{if(!invalid)model.execute(onSuccess={editId=null}){IncomeCategories.save(model.repo,key,name,old?.archived?:false)}}) { Field(tr("Name","الاسم"),name,{name=it},error=if(invalid)tr("Enter a unique name (1–80 characters)","أدخل اسماً فريداً من ١ إلى ٨٠ حرفاً")else null) }
    }
}

@Composable internal fun AccountBalanceSummary(s:VaultState,main:Currency,wealth:WealthBreakdown) {
    SurfaceCard {
        Caption(tr("Net worth · current rates","صافي الثروة · الأسعار الحالية"))
        Text(displayMoney(wealth.net.total.minor,main),style=MaterialTheme.typography.headlineMedium,modifier=Modifier.fillMaxWidth().testTag("accounts-total"))
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) { Caption(tr("Assets","الأصول"));Text(displayMoney(wealth.assets.total.minor,main),style=MaterialTheme.typography.titleMedium,color=incomeColor(s),modifier=Modifier.testTag("accounts-assets")) }
            Column(Modifier.weight(1f)) { Caption(tr("Liabilities","الالتزامات"));Text(displayMoney(BigInteger.valueOf(wealth.liabilities.total.minor).negate(),main),style=MaterialTheme.typography.titleMedium,color=expenseColor(s),modifier=Modifier.testTag("accounts-liabilities")) }
        }
        val extra=s.setting("secondaryCurrency","").takeIf { it.isNotEmpty()&&it!=main.name }?.let(Currency::valueOf)
        if(extra!=null) {
            val secondary=s.currentValuation(extra)
            Caption((if(secondary.complete)"≈ "else tr("Partial · ","جزئي · "))+displayMoney(secondary.total.minor,extra))
        }
        if(!wealth.net.complete)Text(tr("Partial total · missing rates: ","إجمالي جزئي · أسعار غير متاحة: ")+wealth.net.missingCurrencies.joinToString(" · "),color=MaterialTheme.colorScheme.error,modifier=Modifier.testTag("accounts-rates-missing"))
    }
}

@Composable internal fun incomeColor(s:VaultState)=if(s.setting("flowColors","standard")=="neutral")MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.secondary
@Composable internal fun expenseColor(s:VaultState)=if(s.setting("flowColors","standard")=="neutral")MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error

@Composable internal fun GroupedAccountRows(s:VaultState,main:Currency,onAccount:(String)->Unit) {
    val organization=remember(s.documents,s.accounts){AccountOrganizationStore.read(s)}
    val grouped=remember(s,organization){s.userAccounts().groupBy { AccountOrganizationStore.groupFor(s,it,organization) }}
    organization.groups.filterNot { it.archived }.forEach { group ->
        val accounts=grouped[group.id].orEmpty();if(accounts.isEmpty())return@forEach
        val valuation=remember(s,accounts,main){Valuator.total(accounts.map { Money(s.balance(it.id),Currency.valueOf(it.currency)) },main,s.latestFx())}
        Surface(shape=RoundedCornerShape(14.dp),color=MaterialTheme.colorScheme.surface) {
            Column {
                Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text(groupLabel(group),style=MaterialTheme.typography.titleMedium,modifier=Modifier.weight(1f))
                    Column(horizontalAlignment=Alignment.End,modifier=Modifier.weight(1f)) {
                        Text(displayMoney(valuation.total.minor,main),style=MaterialTheme.typography.titleMedium,color=if(valuation.total.minor<0)expenseColor(s)else incomeColor(s),textAlign=TextAlign.End)
                        if(!valuation.complete)Caption(tr("Partial","جزئي"))
                    }
                }
                if(group.id=="gold"&&!LocalAmountsHidden.current)GoldQuantitySummary(s,accounts,main)
                accounts.forEach { a ->
                    HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant.copy(alpha=.5f))
                    Row(Modifier.fillMaxWidth().heightIn(min=56.dp).clickable(role=Role.Button){onAccount(a.id)}.padding(horizontal=12.dp,vertical=10.dp).testTag("account-row-${a.id}"),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(accountDisplayName(s,a.id,LocalArabic.current),style=MaterialTheme.typography.bodyMedium,fontWeight=FontWeight.SemiBold)
                            if(a.archived)Caption(tr("Archived","مؤرشف"))
                            if(a.type=="LIABILITY")Caption(tr("Liability","التزام"))
                        }
                        Column(Modifier.weight(1f),horizontalAlignment=Alignment.End) {
                            val balance=s.balance(a.id)
                            Text(displayMoney(balance,Currency.valueOf(a.currency)),style=MaterialTheme.typography.titleSmall,color=if(balance<0)expenseColor(s)else incomeColor(s),textAlign=TextAlign.End)
                            if(a.currency!=main.name)s.latestFx()?.let { Caption("≈ "+displayMoney(it.convert(Money(balance,Currency.valueOf(a.currency)),main).minor,main)) }
                            if(group.id=="credit"&&a.type=="LIABILITY") {
                                val latest=s.docs("statement").map { JSONObject(it.payload) }.filter { it.getString("account")==a.id }.maxByOrNull { it.getString("date") }
                                if(latest==null)Caption(tr("No statement","لا يوجد كشف"))else Caption(tr("Latest statement due: ","متبقي آخر كشف: ")+displayMoney(Math.subtractExact(latest.getLong("total"),CardStatements.paid(s,latest)),Currency.valueOf(a.currency)))
                            }
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight,null,modifier=Modifier.size(18.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable private fun GoldQuantitySummary(s:VaultState,accounts:List<AccountRow>,main:Currency) {
    val gold=remember(s.documents,accounts) {
        val ids=accounts.map { it.id }.toSet()
        val histories=s.docs("manualAssetEvent").map(ManualAssets::event).groupBy { it.assetId }
        s.docs("manualAsset").map(ManualAssets::header).filter { it.kind==ManualAssetKind.GOLD&&AssetLedger.account(it).id in ids }.mapNotNull { header ->
            val state=histories[header.id]?.let { AssetLedger.replay(header,it) }?:return@mapNotNull null
            if(state.disposed)return@mapNotNull null
            val label=header.unitLabel?.trim()?.lowercase().orEmpty()
            val quantity=header.units?.let { runCatching { BigDecimal(Digits.normalize(it)) }.getOrNull() }
            val grams=if(label in listOf("g","gram","grams","جرام","غرام","جم","غ"))quantity else if(label in listOf("oz","ounce","ounces","troy oz","أونصة","اونصة"))quantity?.multiply(BigDecimal("31.1034768")) else null
            if(grams!=null&&grams.signum()>0)grams to Money(state.valueMinor,header.currency) else null
        }
    }
    if(gold.isEmpty())return
    val grams=gold.fold(BigDecimal.ZERO){total,item->total+item.first}
    val valuation=Valuator.total(gold.map { it.second },main,s.latestFx())
    Column(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=4.dp)) {
        Caption(tr("Recorded weight: ","الوزن المسجل: ")+grams.setScale(3,RoundingMode.HALF_EVEN).stripTrailingZeros().toPlainString()+" g")
        if(valuation.complete)Caption(tr("Average recorded estimate / g: ","متوسط التقدير المسجل / جرام: ")+BigDecimal.valueOf(valuation.total.minor,2).divide(grams,2,RoundingMode.HALF_EVEN).toPlainString()+" "+main.name)
        Caption(tr("Based only on holdings with gram or troy-ounce quantities; not a live gold quote.","يشمل فقط الأصول ذات الكميات بالجرام أو الأونصة؛ ليس سعر الذهب اللحظي."))
    }
}

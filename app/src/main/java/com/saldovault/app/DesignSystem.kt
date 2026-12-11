package com.saldovault.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable internal fun compactTypography(arabic:Boolean):Typography {
    val font=remember(arabic) { if(arabic)FontFamily(Font(R.font.noto_arabic_400),Font(R.font.noto_arabic_500,FontWeight.Medium),Font(R.font.noto_arabic_600,FontWeight.SemiBold),Font(R.font.noto_arabic_700,FontWeight.Bold))else FontFamily(Font(R.font.manrope_400),Font(R.font.manrope_500,FontWeight.Medium),Font(R.font.manrope_600,FontWeight.SemiBold),Font(R.font.manrope_700,FontWeight.Bold)) }
    fun style(size:Int,line:Int,weight:FontWeight=FontWeight.Normal)=TextStyle(fontFamily=font,fontSize=size.sp,lineHeight=line.sp,fontWeight=weight,textDirection=TextDirection.Content)
    return Typography(displayLarge=style(32,40,FontWeight.Bold),displayMedium=style(28,36,FontWeight.Bold),displaySmall=style(24,32,FontWeight.Bold),headlineLarge=style(24,32,FontWeight.Bold),headlineMedium=style(22,30,FontWeight.Bold),headlineSmall=style(20,28,FontWeight.SemiBold),titleLarge=style(18,26,FontWeight.Bold),titleMedium=style(15,23,FontWeight.SemiBold),titleSmall=style(14,22,FontWeight.SemiBold),bodyLarge=style(14,22),bodyMedium=style(13,20),bodySmall=style(12,18),labelLarge=style(13,21,FontWeight.SemiBold),labelMedium=style(12,20,FontWeight.Medium),labelSmall=style(11,18,FontWeight.Medium))
}

@Composable internal fun SectionLabel(text:String) { Text(text,style=MaterialTheme.typography.titleSmall,color=MaterialTheme.colorScheme.primary,modifier=Modifier.padding(start=4.dp,top=10.dp,bottom=2.dp).semantics { heading() }) }
@Composable internal fun SettingToggle(title:String,subtitle:String?=null,checked:Boolean,onChange:(Boolean)->Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min=56.dp).toggleable(value=checked,role=Role.Switch,onValueChange=onChange).padding(vertical=4.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)){Text(title);if(subtitle!=null)Caption(subtitle)}
        Switch(checked=checked,onCheckedChange=null)
    }
}
@Composable internal fun MenuRow(label:String,modifier:Modifier=Modifier,icon:Int?=null,value:String?=null,onClick:()->Unit) {
    var focused by remember { mutableStateOf(false) }
    Surface(shape=RoundedCornerShape(14.dp),color=MaterialTheme.colorScheme.surface,border=if(focused)BorderStroke(2.dp,MaterialTheme.colorScheme.onSurface)else null,modifier=modifier.fillMaxWidth().onFocusChanged { focused=it.isFocused }.clickable(role=Role.Button,onClick=onClick)) {
        Row(Modifier.heightIn(min=52.dp).padding(horizontal=12.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            if(icon!=null)Surface(shape=RoundedCornerShape(10.dp),color=MaterialTheme.colorScheme.primaryContainer) {
                Icon(painterResource(icon),contentDescription=null,tint=MaterialTheme.colorScheme.onPrimaryContainer,modifier=Modifier.padding(7.dp).size(19.dp))
            }
            Text(label,modifier=Modifier.weight(1f))
            if(value!=null)Text(value,style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
            // Bidi mirrors this neutral glyph in RTL.
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight,null,tint=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.size(20.dp))
        }
    }
}
@Composable internal fun HelpDetails(title:String=tr("Details","التفاصيل"),content:@Composable ColumnScope.()->Unit) {
    var open by remember { mutableStateOf(false) }
    TextButton(onClick={open=!open},contentPadding=PaddingValues(horizontal=4.dp)){Text(if(open)tr("Hide details","إخفاء التفاصيل")else title)}
    if(open)Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp),content=content)
}
@Composable internal fun MorePage(returnTo:String?,open:(String)->Unit) {
    val focus=remember { FocusRequester() }
    val view=remember { BringIntoViewRequester() }
    fun restore(key:String)=if(key==returnTo)Modifier.focusRequester(focus).focusProperties { canFocus=true }.bringIntoViewRequester(view)else Modifier
    LaunchedEffect(Unit) { if(returnTo!=null){view.bringIntoView();focus.requestFocus()} }
    SectionLabel(tr("Capture","الإدخال"))
    MenuRow(tr("Voice diary","اليومية الصوتية"),icon=R.drawable.lc_smartphone,modifier=restore("voice")){open("voice")}
    MenuRow(tr("Review inbox","مراجعة المعاملات"),icon=R.drawable.lc_receipt,modifier=restore("review")){open("review")}
    MenuRow(tr("Read-only bank messages","رسائل البنك للقراءة فقط"),icon=R.drawable.lc_credit_card,modifier=restore("rules")){open("rules")}
    SectionLabel(tr("Plan & organize","التخطيط والتنظيم"))
    listOf(Triple("bills",tr("Recurring expenses","المصروفات المتكررة"),R.drawable.lc_receipt),Triple("categories",tr("Categories & icons","الفئات والأيقونات"),R.drawable.lc_shopping_cart),Triple("budgets",tr("Budgets","الميزانيات"),R.drawable.lc_wallet),Triple("goals",tr("Savings goals","أهداف الادخار"),R.drawable.lc_piggy_bank)).forEach { (route,label,icon)->MenuRow(label,icon=icon,modifier=restore(route)){open(route)} }
    SectionLabel(tr("Manage","الإدارة"))
    MenuRow(tr("Holdings","الأصول"),icon=R.drawable.lc_wallet,modifier=restore("wealth")){open("wealth")}
    MenuRow(tr("Reimbursements","المبالغ المستحقة"),icon=R.drawable.lc_receipt,modifier=restore("reimbursements")){open("reimbursements")}
    MenuRow(tr("Currencies & rates","العملات وأسعار الصرف"),icon=R.drawable.lc_coins,modifier=restore("rates")){open("rates")}
    MenuRow(tr("Backup & restore","النسخ والاستعادة"),icon=R.drawable.lc_shield_check,modifier=restore("backup")){open("backup")}
    MenuRow(tr("Corrections & history","التصحيح والتاريخ"),icon=R.drawable.lc_receipt,modifier=restore("audit")){open("audit")}
    MenuRow(tr("Settings","الإعدادات"),icon=R.drawable.lc_wrench,modifier=restore("settings")){open("settings")}
}
@Composable internal fun WalletNavigation(route:String,open:(String)->Unit) {
    val labels=listOf(tr("Home","الرئيسية"),tr("Statistics","الإحصائيات"),tr("Accounts","الحسابات"),tr("More","المزيد"))
    val icons=listOf(R.drawable.lc_receipt,R.drawable.lc_chart_no_axes_combined,R.drawable.lc_wallet,R.drawable.lc_receipt)
    val measurer=rememberTextMeasurer()
    val minimumLabelWidth=with(LocalDensity.current) {
        (labels.maxOf { measurer.measure(it,MaterialTheme.typography.labelSmall,softWrap=false).size.width }+2).toDp()
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns=if(maxWidth/4>=minimumLabelWidth)4 else 2
        NavigationBar(containerColor=MaterialTheme.colorScheme.surface,tonalElevation=0.dp) {
            Column {
                (0..3).toList().chunked(columns).forEach { row->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { i->
                            val key=listOf("home","stats","accounts","more")[i]
                            NavigationBarItem(selected=route==key||(key=="more"&&route !in listOf("home","stats","accounts")),onClick={open(key)},modifier=Modifier.testTag("nav-$key"),colors=NavigationBarItemDefaults.colors(selectedIconColor=MaterialTheme.colorScheme.onPrimary,indicatorColor=MaterialTheme.colorScheme.primary,selectedTextColor=MaterialTheme.colorScheme.primary),icon={if(i==0)Icon(Icons.Default.Home,null,modifier=Modifier.size(21.dp).testTag("nav-icon-$key"))else if(i==3)Icon(Icons.Default.Menu,null,modifier=Modifier.size(21.dp).testTag("nav-icon-$key"))else Icon(painterResource(icons[i]),null,modifier=Modifier.size(21.dp).testTag("nav-icon-$key"))},label={Text(labels[i],style=MaterialTheme.typography.labelSmall,textAlign=TextAlign.Center,modifier=Modifier.fillMaxWidth().testTag("nav-label-$key"))})
                        }
                    }
                }
            }
        }
    }
}

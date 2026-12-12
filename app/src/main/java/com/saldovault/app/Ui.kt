package com.saldovault.app

import android.content.Intent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.saldovault.app.data.*
import com.saldovault.app.integration.*
import com.saldovault.core.*
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val LocalBusy=staticCompositionLocalOf { false }
internal val LocalArabic=staticCompositionLocalOf { false }
@Composable fun tr(en:String,ar:String)=if(LocalArabic.current)ar else en
// Isolate the complete native amount so signs/currency stay LTR inside Arabic paragraphs.
internal fun money(minor:Long,c:Currency,signed:Boolean=false)="\u2066${if(signed&&minor>0)"+"else""}${com.saldovault.core.MoneyDisplay.grouped(minor)} ${c.name}\u2069"
internal fun money(minor:java.math.BigInteger,c:Currency)="\u2066${com.saldovault.core.MoneyDisplay.grouped(minor)} ${c.name}\u2069"
internal fun displayDateTime(at:Instant,zone:ZoneId,arabic:Boolean):String =
    DateTimeFormatter.ofLocalizedDateTime(java.time.format.FormatStyle.MEDIUM,java.time.format.FormatStyle.SHORT)
        .withLocale(java.util.Locale.forLanguageTag(if(arabic)"ar"else"en")).withZone(zone).format(at)
internal fun VaultState.userAccounts()=accounts.filter { it.type in listOf("ASSET","LIABILITY") }
internal fun categoryName(c:Category,ar:Boolean)=if(ar)c.arabic else c.english

// Disabled actions retain readable labels without changing their enabled state.
@Composable internal fun readableButtonColors()=ButtonDefaults.buttonColors(disabledContainerColor=MaterialTheme.colorScheme.surfaceContainerHighest,disabledContentColor=MaterialTheme.colorScheme.onSurfaceVariant)
@Composable internal fun readableOutlinedButtonColors()=ButtonDefaults.outlinedButtonColors(disabledContentColor=MaterialTheme.colorScheme.onSurfaceVariant)
@Composable internal fun readableTextButtonColors()=ButtonDefaults.textButtonColors(disabledContentColor=MaterialTheme.colorScheme.onSurfaceVariant)

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun VaultUi(activity:MainActivity,model:VaultModel=viewModel(),initialDark:Boolean=isSystemInDarkTheme()) {
    val loadedState by model.state.collectAsStateWithLifecycle()
    if(loadedState==null) {
        SideEffect { activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE) }
        MaterialTheme(colorScheme=vaultColorScheme(initialDark)) {
            Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background) {
                Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) { CircularProgressIndicator(Modifier.size(32.dp).testTag("vault-loading")) }
            }
        }
        return
    }
    val state=requireNotNull(loadedState);val message by model.message.collectAsStateWithLifecycle();val busy by model.busy.collectAsStateWithLifecycle()
    val ar=state.setting("language","en")=="ar"
    val dark=AppearanceMode.fromStored(state.setting("theme","system")).isDark(isSystemInDarkTheme())
    val amountsHidden=state.setting("hideAmounts","false")=="true"
    val privacyScreen=state.setting("privacyScreen","true")=="true"
    SideEffect {
        if(privacyScreen||amountsHidden)activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        else activity.window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
    }
    LaunchedEffect(dark) {
        val darkBar=0xFF111916.toInt()
        val lightBar=0xFFF5F7F5.toInt()
        val style=if(dark)SystemBarStyle.dark(darkBar)else SystemBarStyle.light(lightBar,darkBar)
        activity.enableEdgeToEdge(statusBarStyle=style,navigationBarStyle=style)
    }
    val colors=vaultColorScheme(dark)
    var path by rememberSaveable { mutableStateOf(if(state.setting("startScreen","home")=="home") listOf("home") else listOf("home","transactions")) }
    val route=path.last()
    fun open(page:String) { path=visitPage(path,page) }
    fun back() { path=previousPage(path) }
    var editor by rememberSaveable { mutableStateOf<String?>(null) };var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var reviewEvidence by rememberSaveable { mutableStateOf<String?>(null) }
    val pages=rememberSaveableStateHolder()
    var moreReturn by rememberSaveable { mutableStateOf<String?>(null) }
    androidx.activity.compose.BackHandler(enabled=route!="home") { back() }
    val scrolls=rememberSaveableStateHolder()
    val canPay=remember(state.accounts){accountOptions(state).isNotEmpty()}
    val newWallet=state.userAccounts().isEmpty()
    fun addEntry() { editor=if(canPay)"entry" else "account" }
    CompositionLocalProvider(LocalBusy provides busy,LocalArabic provides ar,LocalAmountsHidden provides amountsHidden,LocalLayoutDirection provides if(ar)LayoutDirection.Rtl else LayoutDirection.Ltr) {
        val typography=compactTypography(ar)
        MaterialTheme(colorScheme=colors,typography=typography,shapes=vaultShapes) {
            val pageTitle=if(route=="home")"SaldoVault"else when(route){"transactions"->tr("Transactions","المعاملات");"stats"->tr("Statistics","الإحصائيات");"accounts"->tr("Accounts","الحسابات");"more"->tr("More","المزيد");"bills"->tr("Recurring expenses","المصروفات المتكررة");"categories"->tr("Categories","الفئات");"review"->tr("Review inbox","مراجعة المعاملات");"voice"->tr("Voice diary","اليومية الصوتية");"backup"->tr("Backup & restore","النسخ والاستعادة");"settings"->tr("Settings","الإعدادات");"updates"->tr("App updates","تحديثات التطبيق");"accountGroups"->tr("Account groups","مجموعات الحسابات");"archivedGroups"->tr("Archived groups","المجموعات المؤرشفة");"manageAccounts"->tr("Manage accounts","إدارة الحسابات");"archivedAccounts"->tr("Archived accounts","الحسابات المؤرشفة");"incomeCategories"->tr("Income categories","فئات الدخل");"rates"->tr("Currencies & rates","العملات وأسعار الصرف");"rules"->tr("Message rules","قواعد الرسائل");"audit"->tr("Corrections & history","التصحيح والتاريخ");"budgets"->tr("Budgets","الميزانيات");"wealth"->tr("Holdings","الأصول");"reimbursements"->tr("Reimbursements","المبالغ المستحقة");else->tr("Savings goals","أهداف الادخار")}
            val openAccount: (String) -> Unit = {
                when {
                    Reimbursements.ownsAccount(it) -> open("reimbursements")
                    Ledger.isManagedAccountId(it) -> open("wealth")
                    else -> { selectedId = it; editor = "accountDetail" }
                }
            }
            SideEffect { activity.title=pageTitle }
            val snackbar=remember { SnackbarHostState() }
            LaunchedEffect(message,amountsHidden){message?.let { snackbar.showSnackbar(if(amountsHidden){if(ar)"أظهر المبالغ لمراجعة تفاصيل الرسالة."else"Show amounts to review message details."}else it,actionLabel=if(ar)"إغلاق"else"Dismiss",duration=SnackbarDuration.Long);model.clearMessage() }}
            LaunchedEffect(route){model.clearMessage();if("review" !in path)reviewEvidence=null}
            LaunchedEffect(dark,ar){activity.updateUiAppearance(dark,ar)}
            // Keep the inset read in a stable call position when an editor opens or closes.
            val configuration=LocalConfiguration.current;val imeBottom=WindowInsets.ime.getBottom(LocalDensity.current)
            val shortIme=editor==null&&(configuration.screenHeightDp<480||route=="categories"&&configuration.orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE)&&imeBottom>0
            Scaffold(modifier=Modifier.imePadding(),containerColor=colors.background,
                snackbarHost={SnackbarHost(snackbar)},
                topBar={if(!shortIme) WalletHeader(route,pageTitle,newWallet,amountsHidden,::back,::open) { hidden ->
                    if(hidden) activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
                    model.setting("hideAmounts",hidden.toString())
                }},
                bottomBar={if(!shortIme && imeBottom==0 && route!="review")WalletNavigation(path.first()){moreReturn=null;open(it)}}
            ) { padding ->
                scrolls.SaveableStateProvider(route) {
                val pageScroll=rememberScrollState()
                Box(Modifier.padding(padding).fillMaxSize(),contentAlignment=Alignment.TopCenter) {
                Column(Modifier.widthIn(max=720.dp).fillMaxSize().then(if(route=="categories")Modifier else Modifier.verticalScroll(pageScroll)).padding(horizontal=16.dp,vertical=if(shortIme){if(route=="categories")0.dp else 4.dp}else 12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
                    if(route=="home")com.saldovault.app.update.UpdateBanner(activity) { open("updates") }
                    if(newWallet&&route in listOf("home","accounts")) {
                        BalancePanel {
                            Title(tr("Your first account","حسابك الأول"))
                            Text(tr("Start with cash, a bank account or a card. Your records stay on this device.","ابدأ بالنقدية أو بحساب بنكي أو بطاقة. تظل سجلاتك على هذا الجهاز."))
                            Spacer(Modifier.height(4.dp))
                            FilledTonalButton(onClick={editor="account"},modifier=Modifier.fillMaxWidth().heightIn(min=50.dp)) {
                                Text(tr("Create account","إنشاء حساب"))
                            }
                        }
                    }
                    if(newWallet && route=="home" && state.docs("candidate").isNotEmpty()) {
                        MenuRow(tr("Review drafts","مراجعة المسودات"),icon=R.drawable.lc_receipt,value=state.docs("candidate").size.toString()){open("review")}
                    }
                    pages.SaveableStateProvider(route) { if(amountsHidden&&route !in listOf("home","accounts","more","settings","updates","categories","rates","voice","backup","accountGroups","archivedGroups","manageAccounts","archivedAccounts","incomeCategories"))AmountPrivacyNotice({model.setting("hideAmounts","false")})else when(route) {
                        "more"->MorePage(moreReturn) { moreReturn=it;open(it) }
                        "home"->if(!newWallet) HomeDashboard(state,onVoice={open("voice")},onAdd={addEntry()},canPay=canPay,onReview={open("review")},onRecords={open("transactions")},onAccounts={open("accounts")},onAccount=openAccount,onEntry={selectedId=it;editor="detail"})
                        "transactions"->TransactionPage(state,{addEntry()},{editor="capture"},{open("voice")},{open("review")}){selectedId=it;editor="detail"}
                        "stats"->ReportsPage(state,activity){selectedId=it;editor="detail"}
                        "accounts"->if(!newWallet){AccountsPage(state,{editor="account"},{open("rates")},{editor="transfer"},openAccount,{open("manageAccounts")});val paymentAccountAvailable=accountOptions(state).isNotEmpty();FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){TextButton(enabled=paymentAccountAvailable,onClick={editor="reconcile"}){Text(tr("Reconcile a statement","مطابقة كشف حساب"))};TextButton(enabled=paymentAccountAvailable,onClick={editor="split"}){Text(tr("Split purchase","تقسيم مصروف"))}}}
                        "wealth"->ManualHoldings(state,model)
                        "reimbursements"->ReimbursementPage(state,model){selectedId=it;editor="detail"}
                        "rates"->RatesPage(state,model)
                        "updates"->com.saldovault.app.update.UpdateSettings(activity)
                        "settings"->SettingsPage(state,model,activity,openBackup={open("backup")},open={open(it)})
                        "accountGroups","archivedGroups"->AccountGroupsPage(state,model,route=="archivedGroups")
                        "manageAccounts","archivedAccounts"->ManageAccountsPage(state,route=="archivedAccounts",{editor="account"},openAccount)
                        "incomeCategories"->IncomeCategoriesPage(state,model)
                        "categories"->CategoriesPage(state,model){selectedId=it;editor="category"}
                        "audit"->AuditPage(state,model)
                        "review"->ReviewPage(state,model,reviewEvidence,pageScroll)
                        "bills"->BillsPage(state,model,{selectedId=null;editor="recurring"},{selectedId=it;editor="settle"},{selectedId=it;editor="recurring"})
                        "budgets","goals"->PlansPage(state,model,route,{selectedId=null;editor=route},{selectedId=it;editor=route},{selectedId=it;editor="detail"})
                        "rules"->RulesPage(state,model,activity)
                        "backup"->BackupPage(state,model,activity)
                        "voice"->VoicePage(state,model,activity){reviewEvidence=it;open("review")}
                    } }
                    if(route in listOf("home","transactions","stats","accounts","rates","budgets","goals")&&state.fxSnapshots().any { it.provider=="ExchangeRate-API" }) {
                        val uri=androidx.compose.ui.platform.LocalUriHandler.current
                        TextButton(onClick={uri.openUri("https://www.exchangerate-api.com")}){Text("Rates By Exchange Rate API",fontSize=12.sp)}
                    }
                    if(route!="categories")Spacer(Modifier.height(8.dp))
                }
                }
                }
            }
            FirstRunSetup(activity,state.setting("language","en")){model.setting("language",it)}
            if(amountsHidden&&editor!=null)AmountPrivacyDialog({model.setting("hideAmounts","false")},{editor=null})else when(editor) {
                "account"->AccountEditor(state,model){editor=null}
                "accountDetail"->selectedId?.let { AccountDetails(state,model,it){editor=null} }
                "entry"->EntryEditor(state,model){editor=null}
                "detail"->selectedId?.let { EntryDetails(state,model,it,{editor=null},{editor="correct"}) }
                "correct"->state.entries.firstOrNull { it.id==selectedId }?.let { e->if(e.kind==EntryKind.EXPENSE&&e.postings.count { p->state.accounts.any { it.id==p.accountId&&it.type=="EXPENSE" } }>1)SplitEditor(state,model,e){editor=null}else EntryEditor(state,model,e){editor=null} }
                "split"->SplitEditor(state,model){editor=null}
                "reconcile"->ReconcileEditor(state,model){editor=null}
                "transfer"->TransferEditor(state,model){editor=null}
                "capture"->CaptureEditor(model,onSaved={editor=null;open("review")}){editor=null}
                "category"->CategoryEditor(state,model,selectedId){editor=null}
                "recurring"->RecurringEditor(state,model,selectedId){editor=null}
                "settle"->selectedId?.let { SettleEditor(state,model,it){editor=null} }
                "budgets","goals"->PlanEditor(state,model,editor!!,selectedId){editor=null}
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun WalletHeader(
    route:String, pageTitle:String, newWallet:Boolean, amountsHidden:Boolean,
    back:()->Unit, open:(String)->Unit, setHidden:(Boolean)->Unit
) {
    val scale=LocalDensity.current.fontScale
    val width=LocalConfiguration.current.screenWidthDp
    TopAppBar(
        expandedHeight=if(scale>1.3f) 76.dp else 56.dp,
        navigationIcon={
            if(route !in walletTabs) IconButton(onClick=back) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack,tr("Back","رجوع"))
            }
        },
        title={
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp)) {
                if(route=="home" && scale<1.4f && width>=360) {
                    Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_vault),null,
                        Modifier.size(30.dp).clip(vaultShapes.extraSmall),tint=Color.Unspecified)
                }
                Text(pageTitle,style=MaterialTheme.typography.titleLarge,maxLines=2,
                    overflow=TextOverflow.Ellipsis,modifier=Modifier.semantics { heading() })
            }
        },
        colors=TopAppBarDefaults.topAppBarColors(containerColor=MaterialTheme.colorScheme.background),
        actions={
            if(route in listOf("home","accounts") && !newWallet) {
                IconToggleButton(checked=amountsHidden,onCheckedChange=setHidden) {
                    Icon(androidx.compose.ui.res.painterResource(if(amountsHidden)R.drawable.ic_amount_hidden else R.drawable.ic_amount_visibility),
                        if(amountsHidden)tr("Show amounts","إظهار المبالغ")else tr("Hide amounts","إخفاء المبالغ"),
                        modifier=Modifier.size(24.dp))
                }
            }
            if(route=="home" && !newWallet && scale<1.5f && width>=350) IconButton(onClick={open("transactions")}) {
                Icon(androidx.compose.ui.res.painterResource(R.drawable.lc_receipt),tr("Transactions","المعاملات"),modifier=Modifier.size(22.dp))
            }
            if(route!="settings" && route!="more")IconButton(onClick={open("settings")}) {
                Icon(Icons.Default.Settings,tr("Settings","الإعدادات"),modifier=Modifier.size(21.dp))
            }
        }
    )
}

@Composable internal fun Title(text:String)=Text(text,style=MaterialTheme.typography.titleLarge,modifier=Modifier.semantics { heading() })
@Composable internal fun Caption(text:String)=Text(text,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
@Composable internal fun Notice(text:String)=Surface(Modifier.fillMaxWidth(),shape=vaultShapes.medium,color=MaterialTheme.colorScheme.tertiaryContainer) {
    Text(text,Modifier.padding(14.dp),style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onTertiaryContainer)
}
@Composable internal fun SurfaceCard(modifier:Modifier=Modifier,content:@Composable ColumnScope.()->Unit)=Card(shape=vaultShapes.large,border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant.copy(alpha=.30f)),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface),modifier=modifier.fillMaxWidth()){Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp),content=content)}
@Composable internal fun Field(label:String,value:String,onChange:(String)->Unit,numeric:Boolean=false,password:Boolean=false,lines:Int=1,error:String?=null,leftToRight:Boolean=false,visualTransformation:VisualTransformation=VisualTransformation.None,minLines:Int=lines,trailing:@Composable (() -> Unit)?=null, prominent:Boolean=false) {
    val keyboard=LocalSoftwareKeyboardController.current
    val errorTarget=remember { BringIntoViewRequester() }
    val fieldTarget=remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    val imeBottom=WindowInsets.ime.getBottom(LocalDensity.current)
    LaunchedEffect(focused,imeBottom,value,error) { if(focused&&imeBottom>0&&error==null){withFrameNanos { };fieldTarget.bringIntoView()} }
    LaunchedEffect(error) { if(error!=null){withFrameNanos { };errorTarget.bringIntoView()} }
    OutlinedTextField(value=value,onValueChange=onChange,label={Text(label)},trailingIcon=trailing,singleLine=lines==1,minLines=if(imeBottom>0)1 else minLines,
        maxLines=if(imeBottom>0&&lines>1){if(LocalConfiguration.current.screenHeightDp<480)1 else 2}else Int.MAX_VALUE,
        modifier=Modifier.fillMaxWidth().bringIntoViewRequester(fieldTarget).onFocusChanged { focused=it.isFocused }.semantics { if(error!=null)this.error(error) },textStyle=if(prominent)MaterialTheme.typography.headlineSmall.copy(textDirection=androidx.compose.ui.text.style.TextDirection.Ltr)else if(leftToRight||numeric)MaterialTheme.typography.bodyLarge.copy(textDirection=androidx.compose.ui.text.style.TextDirection.Ltr)else MaterialTheme.typography.bodyLarge,shape=vaultShapes.medium,isError=error!=null,supportingText=if(error!=null)({Text(error,modifier=Modifier.bringIntoViewRequester(errorTarget).semantics { liveRegion=LiveRegionMode.Polite })})else null,
        keyboardOptions=KeyboardOptions(
            keyboardType=when { password->KeyboardType.Password;numeric->KeyboardType.Decimal;else->KeyboardType.Text },
            autoCorrectEnabled=if(password)false else null,
            imeAction=if(lines==1)ImeAction.Done else ImeAction.Default),
        keyboardActions=KeyboardActions(onDone={keyboard?.hide()}),
        visualTransformation=if(password)PasswordVisualTransformation()else visualTransformation,
        colors=OutlinedTextFieldDefaults.colors(unfocusedContainerColor=MaterialTheme.colorScheme.surface,focusedContainerColor=MaterialTheme.colorScheme.surface,focusedTextColor=MaterialTheme.colorScheme.onSurface,unfocusedTextColor=MaterialTheme.colorScheme.onSurface,focusedLabelColor=MaterialTheme.colorScheme.primary,unfocusedLabelColor=MaterialTheme.colorScheme.onSurfaceVariant,cursorColor=MaterialTheme.colorScheme.primary))
}

@Composable internal fun DialogHeading(text:String,style:androidx.compose.ui.text.TextStyle=LocalTextStyle.current,windowTitle:String=text) {
    val window=(LocalView.current.parent as DialogWindowProvider).window
    SideEffect { window.setTitle(windowTitle) }
    Text(text,style=style,modifier=Modifier.semantics { heading() })
}
// Keep IME input intact: rewriting Arabic digits restarts Gboard's numeric layout.
private val dateVisualTransformation=VisualTransformation { text->TransformedText(AnnotatedString(Digits.normalize(text.text)),OffsetMapping.Identity) }
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun DateField(label:String,value:String,onChange:(String)->Unit,error:String?=null) {
    var calendar by rememberSaveable { mutableStateOf(false) }
    val keyboard=LocalSoftwareKeyboardController.current
    Field(label,value,onChange,leftToRight=true,error=error,visualTransformation=dateVisualTransformation,trailing={
        IconButton(onClick={keyboard?.hide();calendar=true}) {
            Icon(Icons.Default.DateRange,tr("Choose date","اختيار التاريخ")+" · "+label)
        }
    })
    if(calendar) {
        val picker=rememberDatePickerState(initialSelectedDateMillis=pickerMillis(value))
        DatePickerDialog(onDismissRequest={calendar=false},confirmButton={
            TextButton(enabled=picker.selectedDateMillis!=null,onClick={
                picker.selectedDateMillis?.let { onChange(pickerDay(it)) }
                calendar=false
            }) { Text(tr("Apply","تطبيق")) }
        },dismissButton={TextButton(onClick={calendar=false}){Text(tr("Cancel","إلغاء"))}}) {
            DatePicker(state=picker,showModeToggle=false,title=null,headline=null)
        }
    }
}

@Composable internal fun Choice(label:String,value:String,options:List<Pair<String,String>>,onChange:(String)->Unit) {
    val focus=remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val keyboard=LocalSoftwareKeyboardController.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    val displayValue=options.firstOrNull { it.first==value }?.second?:tr("Choose","اختر")
    Surface(shape=vaultShapes.medium,color=MaterialTheme.colorScheme.surface,border=if(focused)BorderStroke(2.dp,MaterialTheme.colorScheme.primary)else BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant.copy(alpha=.36f)),modifier=Modifier.fillMaxWidth().onFocusChanged { focused=it.isFocused }.focusRequester(focus).focusProperties { canFocus=true }.clickable(role=Role.Button) { keyboard?.hide();focus.requestFocus();expanded=true }.clearAndSetSemantics {
        contentDescription=label;stateDescription=displayValue
        this[SemanticsProperties.Text]=listOf(AnnotatedString(label),AnnotatedString(displayValue))
    }) {
        FlowRow(Modifier.fillMaxWidth().heightIn(min=48.dp).padding(horizontal=12.dp,vertical=12.dp),horizontalArrangement=Arrangement.SpaceBetween,verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Text(label,style=MaterialTheme.typography.bodyMedium,modifier=Modifier.padding(end=12.dp).width(IntrinsicSize.Max))
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Text(displayValue,style=MaterialTheme.typography.titleSmall,color=MaterialTheme.colorScheme.primary,modifier=Modifier.weight(1f,fill=false).width(IntrinsicSize.Max),textAlign=TextAlign.End)
                Icon(Icons.Default.ArrowDropDown,null,tint=MaterialTheme.colorScheme.primary,modifier=Modifier.size(20.dp))
            }
        }
    }
    // Native window titles preserve reader history across nested windows; a second pane title can lose that history.
    if(expanded) {
        var query by remember { mutableStateOf("") }
        val choices=remember(options,query){ matchingChoices(options,query) }
        VaultDialog(onDismissRequest={expanded=false},title={DialogHeading(label)},text={
            if(options.size>10) Field(tr("Search","بحث"),query,{query=it})
            if(choices.isEmpty()) Caption(if(options.isEmpty())tr("No options available","لا توجد اختيارات متاحة") else tr("No matches","لا توجد نتائج"))
            key(query) {
                androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max=360.dp).selectableGroup()) {
                    items(choices.size) { i ->
                        val (id,name)=choices[i]
                        Row(Modifier.fillMaxWidth().heightIn(min=50.dp).selectable(selected=id==value,role=Role.RadioButton,
                            onClick={onChange(id);expanded=false}).padding(vertical=8.dp),verticalAlignment=Alignment.CenterVertically,
                            horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                            RadioButton(selected=id==value,onClick=null)
                            Text(name,color=MaterialTheme.colorScheme.onSurface,modifier=Modifier.weight(1f))
                        }
                    }
                }
            }
        },confirmButton={TextButton(onClick={expanded=false}){Text(tr("Close","إغلاق"))}})
    }
}
@Composable internal fun Editor(title:String,onClose:()->Unit,onSave:()->Unit,error:String?=null,scrollTitle:Boolean=false,content:@Composable ColumnScope.()->Unit) {
    val scroll=rememberScrollState()
    var saveFocused by remember { mutableStateOf(false) }
    var cancelFocused by remember { mutableStateOf(false) }
    LaunchedEffect(error) { if(error!=null)scroll.scrollTo(0) }
    VaultDialog(onDismissRequest=onClose,scrollTitle=scrollTitle,scroll=scroll,title={
        Column { DialogHeading(title,MaterialTheme.typography.headlineSmall);error?.let { Text(it,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall,modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite }) } }
    },text={Column(verticalArrangement=Arrangement.spacedBy(12.dp),content=content)},dismissButton={
        TextButton(modifier=Modifier.onFocusChanged { cancelFocused=it.isFocused },border=if(cancelFocused)BorderStroke(2.dp,MaterialTheme.colorScheme.onSurface)else null,colors=ButtonDefaults.textButtonColors(contentColor=MaterialTheme.colorScheme.onSurface),onClick=onClose){Text(tr("Cancel","إلغاء"))}
    },confirmButton={Button(modifier=Modifier.onFocusChanged { saveFocused=it.isFocused },border=if(saveFocused)BorderStroke(2.dp,MaterialTheme.colorScheme.onPrimary)else null,colors=readableButtonColors(),enabled=!LocalBusy.current,onClick=onSave){Text(if(LocalBusy.current)tr("Working…","جارٍ العمل…")else tr("Save","حفظ"))}})
}

@OptIn(ExperimentalMaterial3Api::class,ExperimentalLayoutApi::class)
@Composable internal fun VaultDialog(onDismissRequest:()->Unit,title:@Composable ()->Unit,text:@Composable ()->Unit,confirmButton:@Composable ()->Unit,dismissButton:@Composable ()->Unit={},scrollTitle:Boolean=false,scroll:ScrollState=rememberScrollState(),securePolicy:androidx.compose.ui.window.SecureFlagPolicy=androidx.compose.ui.window.SecureFlagPolicy.Inherit) {
    val heading:@Composable ()->Unit={ProvideTextStyle(MaterialTheme.typography.headlineSmall) { CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface){title()} }}
    val configuration=LocalConfiguration.current
    val dialogWidth=(configuration.screenWidthDp.dp-24.dp).coerceAtMost(760.dp)
    val wideShort=configuration.screenHeightDp<480&&configuration.screenWidthDp>=600
    BasicAlertDialog(properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false,securePolicy=securePolicy),modifier=Modifier.safeDrawingPadding().widthIn(min=if(wideShort)dialogWidth else 0.dp,max=dialogWidth).semantics { paneTitle="" },onDismissRequest=onDismissRequest) {
        BoxWithConstraints {
            // Dialog-local inset constraints depend on its centered size; do not feed them back into its layout mode.
            val compact=configuration.screenHeightDp<480||WindowInsets.isImeVisible
            val scrollHeading=scrollTitle||compact
            val sideActions=compact&&maxWidth>600.dp
            Surface(shape=vaultShapes.extraLarge,color=MaterialTheme.colorScheme.surface) {
                // Keep the editable subtree stable while the actions move beside it.
                Layout(modifier=Modifier.padding(horizontal=if(compact)12.dp else 18.dp,vertical=if(compact)6.dp else 20.dp),content={
                    Box { if(!scrollHeading)heading() }
                    ProvideTextStyle(MaterialTheme.typography.bodyMedium) {
                        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
                            Column(Modifier.verticalScroll(scroll),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                                if(scrollHeading)heading()
                                text()
                            }
                        }
                    }
                    FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp,Alignment.End)) {
                        dismissButton()
                        confirmButton()
                    }
                }) { children,limits->
                    val loose=limits.copy(minWidth=0,minHeight=0)
                    val actions=children[2].measure(loose.copy(maxWidth=if(sideActions)limits.maxWidth/2 else limits.maxWidth))
                    val gap=(if(compact)4.dp else 16.dp).roundToPx()
                    val bodyWidth=if(sideActions)(limits.maxWidth-actions.width-gap).coerceAtLeast(0) else limits.maxWidth
                    val titleBudget=if(sideActions)0 else (limits.maxHeight-actions.height-gap-16.dp.roundToPx()).coerceAtLeast(0)
                    val titleBox=children[0].measure(loose.copy(maxWidth=bodyWidth,maxHeight=titleBudget))
                    val titleGap=if(titleBox.height>0)16.dp.roundToPx() else 0
                    val bodyHeight=if(sideActions)limits.maxHeight else (limits.maxHeight-titleBox.height-titleGap-actions.height-gap).coerceAtLeast(0)
                    val body=children[1].measure(loose.copy(maxWidth=bodyWidth,maxHeight=bodyHeight))
                    val height=if(sideActions)maxOf(body.height,actions.height) else titleBox.height+titleGap+body.height+gap+actions.height
                    val finalHeight=height.coerceIn(limits.minHeight,limits.maxHeight)
                    layout(limits.maxWidth,finalHeight) {
                        titleBox.placeRelative(0,0)
                        body.placeRelative(0,titleBox.height+titleGap)
                        actions.placeRelative(limits.maxWidth-actions.width,if(sideActions)(finalHeight-actions.height)/2 else finalHeight-actions.height)
                    }
                }
            }
        }
    }
}

internal fun accountOptions(s:VaultState)=s.userAccounts().filter { Ledger.isFundingAccount(it.domain()) }.map { it.id to "${it.name} · ${it.currency}" }
@Composable internal fun categoryOptions(s:VaultState,includeArchived:Boolean=false)=s.categoryRows().filter { includeArchived||it.archivedAt==null }.map { it.id to categoryName(it,LocalArabic.current) }

@Composable internal fun AccountsPage(s:VaultState,onAdd:()->Unit,onRates:()->Unit,onTransfer:()->Unit,onAccount:(String)->Unit = {},onManage:(()->Unit)? = null) {
    val main=Currency.valueOf(s.setting("currency","EGP"))
    val wealth=remember(s,main){wealthBreakdown(s.userAccounts().map { Money(s.wealthBalance(it.id),Currency.valueOf(it.currency)) },main,s.latestFx())}
    val canTransfer=accountOptions(s).size>=2
    AccountBalanceSummary(s,main,wealth)
    s.latestFx()?.let { q->
        Text(tr("Rate date: ","تاريخ السعر: ")+displayDateTime(q.effectiveAt,s.homeZone(),LocalArabic.current),style=MaterialTheme.typography.bodySmall,modifier=Modifier.testTag("accounts-rate-date"))
        if(q.staleAt(Instant.now()))Text(tr("Rates are out of date","أسعار الصرف قديمة"),style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.error,modifier=Modifier.testTag("accounts-rates-stale"))
    }
    FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        Button(onClick=onAdd){Text(tr("Add account","إضافة حساب"))}
        OutlinedButton(onClick=onTransfer,enabled=canTransfer,colors=readableOutlinedButtonColors()){Text(tr("Transfer between accounts","تحويل بين الحسابات"))}
    }
    if(!canTransfer)Caption(tr("Add two payment accounts to transfer money.","أضف حسابي دفع لإتاحة التحويل."))
    GroupedAccountRows(s,main,onAccount)
    onManage?.let { MenuRow(tr("Manage accounts","إدارة الحسابات"),icon=R.drawable.lc_wrench,onClick=it) }
    MenuRow(tr("Rates","أسعار الصرف"),icon=R.drawable.lc_coins,onClick=onRates)
    if(s.userAccounts().any { it.archived })Caption(tr("Net worth includes archived balances.","يشمل صافي الثروة الأرصدة المؤرشفة."))
}

internal fun report(s:VaultState,entries:List<JournalEntry>,type:String,target:Currency):Pair<Long,Boolean> {
    val result=FinancialReports.total(s.accounts.map { it.domain() },entries,s.fxSnapshots(),AccountType.valueOf(type),target,zone=s.homeZone())
    return result.amount.minor to result.complete
}

private data class RecordsResult(
    val entries:List<JournalEntry>,val income:Long,val expense:Long,val net:Long,val complete:Boolean,
    val groupTotals:Map<LocalDate,CashFlowTotals>,val markedDays:Set<Int>,val priorNet:Pair<Long,Boolean>?
)

@Composable internal fun TransactionPage(s:VaultState,onAdd:()->Unit,onCapture:()->Unit,onVoice:()->Unit,onReview:()->Unit,onEntry:(String)->Unit = {}) {
    var monthText by rememberSaveable { mutableStateOf(if(s.setting("startScreen","home")=="calendar")YearMonth.now(s.homeZone()).toString()else LedgerPeriods.monthFor(LocalDate.now(s.homeZone()),s.monthStart()).toString()) }
    val month=YearMonth.parse(monthText)
    var period by rememberSaveable { mutableStateOf(if(s.setting("startScreen","home")=="calendar")"calendar"else"daily") };var search by rememberSaveable { mutableStateOf("") };var day by rememberSaveable { mutableIntStateOf(LocalDate.now(s.homeZone()).dayOfMonth) }
    var account by rememberSaveable { mutableStateOf("") };var tag by rememberSaveable { mutableStateOf("") }
    var from by rememberSaveable { mutableStateOf("") };var through by rememberSaveable { mutableStateOf("") };var filtersExpanded by rememberSaveable { mutableStateOf(false) }
    var visible by rememberSaveable(monthText,period,day,search,account,tag,from,through) { mutableIntStateOf(50) }
    LaunchedEffect(month){day=minOf(day,month.lengthOfMonth())}
    val selectedDay=minOf(day,month.lengthOfMonth());val zone=s.homeZone();val ar=LocalArabic.current
    val main=Currency.valueOf(s.setting("currency","EGP"));val startDay=if(period=="calendar")1 else s.monthStart()
    val bounds=LedgerPeriods.bounds(month,startDay);val firstWeekday=s.weekStart()
    val scope=runCatching { RecordsSelection.scope(month,from,through,account,startDay) }.getOrNull()
    val dateFilter=month.atDay(selectedDay).takeIf { period=="calendar" }
    val request=remember(s,month,scope,tag,search,dateFilter,ar,period,startDay,firstWeekday) { Any() }
    val calculated by produceState<Pair<Any,Result<RecordsResult>>?>(null,request) {
        if(scope!=null)value=request to withContext(Dispatchers.Default) {
            runCatching {
                val selectEntries=RecordsSelection.select(s.entries,s::tags,month,zone,scope,tag,search,null,
                    displayNote={entry->entryDisplayNote(entry,ar)+" "+entryCategoryLabel(s,entry,ar)+" "+entry.postings.joinToString(" "){accountDisplayName(s,it.accountId,ar)}},startDay=startDay)
                val sorted=selectEntries.sortedWith(compareByDescending<JournalEntry> { it.occurredAt }.thenBy { it.id })
                val all=sorted.filter { dateFilter==null||it.occurredAt.atZone(zone).toLocalDate()==dateFilter }
                val income=report(s,all,"INCOME",main)
                val expense=report(s,all,"EXPENSE",main)
                val groups=all.groupBy { entry->val date=entry.occurredAt.atZone(zone).toLocalDate();if(period=="weekly")LedgerPeriods.weekStart(date,firstWeekday)else date }
                val totals=groups.mapValues { (_,rows)->
                    val i=report(s,rows,"INCOME",main);val e=report(s,rows,"EXPENSE",main)
                    CashFlowTotals(ReportTotal(Money(i.first,main),i.second),ReportTotal(Money(e.first,main),e.second))
                }
                val prior=if(s.enabled("carryOver")&&account.isBlank()&&tag.isBlank()&&search.isBlank()&&from.isBlank()&&through.isBlank()) {
                    val before=s.entries.filter { it.occurredAt.atZone(zone).toLocalDate()<(if(period=="calendar")month.atDay(selectedDay)else bounds.start) }
                    val i=report(s,before,"INCOME",main);val e=report(s,before,"EXPENSE",main)
                    Math.subtractExact(i.first,e.first) to (i.second&&e.second)
                }else null
                val visible=all.filter { s.enabled("showTransfers",true)||it.kind!=EntryKind.TRANSFER }
                RecordsResult(visible,income.first,expense.first,Math.subtractExact(income.first,expense.first),income.second&&expense.second,totals,sorted.map { it.occurredAt.atZone(zone).dayOfMonth }.toSet(),prior)
            }
        }
    }
    val result=calculated?.takeIf { it.first===request }?.second
    val records=result?.getOrNull()
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        IconButton(onClick={monthText=month.minusMonths(1).toString()}) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft,tr("Previous month","الشهر السابق")) }
        Text(month.format(DateTimeFormatter.ofPattern("LLLL yyyy",java.util.Locale.forLanguageTag(if(LocalArabic.current)"ar"else"en"))),style=MaterialTheme.typography.titleLarge,textAlign=TextAlign.Center,modifier=Modifier.weight(1f).testTag("records-month").semantics { heading() })
        IconButton(onClick={monthText=month.plusMonths(1).toString()}) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight,tr("Next month","الشهر التالي")) }
    }
    val periods=listOf("daily" to tr("Daily","يومي"),"calendar" to tr("Calendar","تقويم"),"weekly" to tr("Weekly","أسبوعي"),"monthly" to tr("Monthly","شهري"),"total" to tr("Total","الإجمالي"))
    val textMeasurer=rememberTextMeasurer()
    val minimumPeriodWidth=with(LocalDensity.current) {
        (periods.maxOf { textMeasurer.measure(it.second,MaterialTheme.typography.labelMedium,softWrap=false).size.width }+2).toDp()
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
    val columns=minOf(if(LocalDensity.current.fontScale>1.2f)3 else 5,(maxWidth/minimumPeriodWidth).toInt().coerceAtLeast(1))
    FlowRow(Modifier.fillMaxWidth().clip(vaultShapes.medium).background(MaterialTheme.colorScheme.surface).selectableGroup(),maxItemsInEachRow=columns) {
        periods.forEach { (p,label)->
            Column(Modifier.weight(1f).background(if(period==p)MaterialTheme.colorScheme.primaryContainer else Color.Transparent).selectable(selected=period==p,role=Role.Tab,onClick={period=p}).testTag("records-period-$p"),horizontalAlignment=Alignment.CenterHorizontally) {
                Box(Modifier.heightIn(min=48.dp).fillMaxWidth(),contentAlignment=Alignment.Center) { Text(label,style=MaterialTheme.typography.labelMedium,textAlign=TextAlign.Center,color=if(period==p)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) }
                HorizontalDivider(Modifier.padding(horizontal=8.dp),thickness=2.dp,color=if(period==p)MaterialTheme.colorScheme.primary else Color.Transparent)
            }
        }
    }
    }
    FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        Button(onClick=onAdd){Icon(Icons.Default.Add,null);Spacer(Modifier.width(6.dp));Text(tr("Add transaction","إضافة معاملة"))}
        OutlinedButton(onClick=onVoice){Text(tr("Speak","تحدث"))}
        TextButton(onClick=onCapture){Text(tr("Quick entry","إدخال سريع"))}
        TextButton(onClick=onReview){Text(tr("Review inbox","مراجعة المعاملات")+" · "+s.docs("candidate").size)}
    }
    if(records!=null)SurfaceCard {
        ValueLine(tr("Income","الدخل"),displayMoney(records.income,main),color=incomeColor(s),valueModifier=Modifier.testTag("records-amount-0"))
        ValueLine(tr("Expenses","المصروفات"),displayMoney(records.expense,main),color=expenseColor(s),valueModifier=Modifier.testTag("records-amount-1"))
        HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant.copy(alpha=.45f))
        ValueLine(tr("Net change","صافي التغير"),displayMoney(records.net,main),valueModifier=Modifier.testTag("records-amount-2"),emphasized=true)
        Caption(tr("Transaction-date rates","أسعار تاريخ المعاملة"))
    }
    records?.priorNet?.let { prior ->
        SurfaceCard {
            Caption(tr("Prior cumulative net flow · excluding opening balances","صافي التدفق التراكمي السابق · دون الأرصدة الافتتاحية"))
            Text(displayMoney(prior.first,main),style=MaterialTheme.typography.titleMedium)
            if(!prior.second)Caption(tr("Partial · historical rate missing","جزئي · سعر تاريخي مفقود"))
        }
    }
    if(records?.complete==false)Notice(tr("Some historical conversions are unresolved. Native transactions are preserved.","بعض التحويلات التاريخية غير متاحة. المعاملات الأصلية محفوظة."))
    if(!LocalAmountsHidden.current) {
      Field(tr("Search entries","البحث في المعاملات"),search,{search=it})
      FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
      TextButton(onClick={filtersExpanded=!filtersExpanded},enabled=scope!=null,modifier=Modifier.testTag("records-filters")){Text(if(filtersExpanded||scope==null)tr("Hide filters","إخفاء الفلاتر")else tr("Filters","الفلاتر"))}
      if(listOf(search,account,tag,from,through).any { it.isNotEmpty() }) {
          TextButton(modifier=Modifier.testTag("records-reset"),onClick={
              search="";account="";tag="";from="";through="";filtersExpanded=false
          }) { Text(tr("Clear filters","مسح الفلاتر")) }
      }
      }
      if(filtersExpanded||scope==null) {
        DateField(tr("From · YYYY-MM-DD","من · سنة-شهر-يوم"),from,{from=it})
        Box(Modifier.testTag("records-through-field")) {
            DateField(tr("Through · YYYY-MM-DD","حتى · سنة-شهر-يوم"),through,{through=it},error=if(scope==null)tr("Use valid dates, with From on or before Through.","استخدم تواريخ صحيحة، بحيث تكون البداية قبل النهاية أو مساوية لها.")else null)
        }
        Caption(tr("Blank dates use the selected month's bounds.","التواريخ الفارغة تستخدم بداية الشهر المحدد ونهايته."))
        Choice(tr("Account","الحساب"),account,listOf("" to tr("All accounts","كل الحسابات"))+s.userAccounts().map { it.id to (it.name+" · "+it.currency) }){account=it}
        val tags by produceState(emptyList<String>(),s.entries,s.documents) {
            value=withContext(Dispatchers.Default) { s.entries.flatMap { s.tags(it.id) }.distinctBy(EntryTags::key).sorted() }
        }
        Choice(tr("Tag","الوسم"),tag,listOf("" to tr("All tags","كل الوسوم"))+tags.map { it to it }){tag=it}
      }
    }
    if(scope!=null) {
        val fromDay=maxOf(scope.from,bounds.start,if(period=="calendar")month.atDay(selectedDay)else bounds.start)
        val throughDay=minOf(scope.through,bounds.endInclusive,if(period=="calendar")month.atDay(selectedDay)else bounds.endInclusive)
        Text((if(fromDay<=throughDay)"$fromDay · $throughDay"else tr("No dates overlap this view","لا توجد تواريخ متقاطعة مع هذا العرض")+"\n${scope.from} · ${scope.through}")+" · ${zone.id} · $main",style=MaterialTheme.typography.bodySmall.copy(textDirection=androidx.compose.ui.text.style.TextDirection.Ltr),modifier=Modifier.testTag("records-scope"))
        val active=listOfNotNull(s.userAccounts().firstOrNull { it.id==account }?.let { it.name+" · "+it.currency },tag.takeIf { it.isNotBlank() }?.let { if(LocalAmountsHidden.current)tr("Tag filter applied","فلتر وسم مطبق")else "#$it" },search.takeIf { it.isNotBlank() }?.let { if(LocalAmountsHidden.current)tr("Search filter applied","فلتر بحث مطبق")else it })
        if(active.isNotEmpty())Text(active.joinToString(" · "),style=MaterialTheme.typography.bodySmall,modifier=Modifier.testTag("records-active-filters"))
    }else Box(Modifier.testTag("records-date-error")){Notice(tr("Enter valid YYYY-MM-DD dates; From must not be after Through.","أدخل تواريخ صحيحة بصيغة سنة-شهر-يوم؛ يجب ألا تكون البداية بعد النهاية."))}
    if(period=="total")SurfaceCard {
        Caption(tr("Current net worth · all accounts · all dates · current rates","صافي الثروة الحالي · كل الحسابات · جميع التواريخ · الأسعار الحالية"))
        val value=s.currentValuation(main);Text(displayMoney(value.total.minor,main),fontSize=24.sp,modifier=Modifier.testTag("records-current-valuation"))
        if(!value.complete)Text(tr("Incomplete · exchange rates unavailable","غير مكتمل · أسعار الصرف غير متاحة"),color=MaterialTheme.colorScheme.error)
        s.latestFx()?.let { Caption(it.provider+" · "+it.effectiveAt.toString()) }
    }
    if(scope==null)return
    if(period=="calendar") {
        val locale=java.util.Locale.forLanguageTag(if(LocalArabic.current)"ar"else"en")
        val weekdayStyle=if(LocalArabic.current||LocalDensity.current.fontScale>1.6f)java.time.format.TextStyle.NARROW else java.time.format.TextStyle.SHORT
        BoxWithConstraints(Modifier.fillMaxWidth()) {
        val calendarWidth=maxOf(maxWidth,336.dp)
        Column(Modifier.horizontalScroll(rememberScrollState())) {
        Column(Modifier.width(calendarWidth)) {
        Row(Modifier.fillMaxWidth().padding(vertical=4.dp)) {
            LedgerPeriods.weekdays(firstWeekday).forEach { weekday->Text(weekday.getDisplayName(weekdayStyle,locale),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,textAlign=TextAlign.Center,modifier=Modifier.weight(1f).testTag("records-weekday-${weekday.value}").semantics { contentDescription=weekday.getDisplayName(java.time.format.TextStyle.FULL,locale) }) }
        }
        LedgerPeriods.calendar(month,firstWeekday).map { week->week.map { it?.dayOfMonth?:0 } }.forEach { week->Row(Modifier.fillMaxWidth()) {
            week.forEach { n->
                if(n==0)Spacer(Modifier.weight(1f))
                else TextButton(onClick={day=n},shape=RoundedCornerShape(8.dp),contentPadding=PaddingValues(0.dp),colors=ButtonDefaults.textButtonColors(containerColor=if(n==selectedDay)MaterialTheme.colorScheme.primaryContainer else Color.Transparent,contentColor=if(n==selectedDay)MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface),modifier=Modifier.weight(1f).heightIn(min=48.dp).testTag("records-day-$n").semantics {
                    selected=n==selectedDay
                    contentDescription=month.atDay(n).format(DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.FULL).withLocale(locale))
                }) { Column(horizontalAlignment=Alignment.CenterHorizontally) { Text(n.toString(),fontWeight=if(n==selectedDay)FontWeight.Bold else FontWeight.Normal);if(records?.markedDays?.contains(n)==true)Text("•",style=MaterialTheme.typography.labelSmall) } }
            }
            repeat(7-week.size){Spacer(Modifier.weight(1f))}
        } }
        }
        }
        }
    }
    if(records==null) {
        if(result==null)Caption(tr("Loading entries…","جارٍ تحميل المعاملات…"))
        else Notice(tr("This range could not be calculated. Choose a shorter date range.","تعذر حساب هذه الفترة. اختر فترة أقصر."))
        return
    }
    val shown=records.entries
    if(shown.isEmpty()) EmptyPanel(R.drawable.lc_receipt,if(listOf(search,account,tag,from,through).any { it.isNotBlank() })tr("No matching transactions.","لا توجد معاملات مطابقة.")else tr("No entries for this period.","لا توجد معاملات لهذه الفترة."))
    else {
        if(period=="monthly")StatisticsPage(s,shown)
        val rows=shown.take(visible)
        if(period in listOf("daily","weekly")) {
            val groups=rows.groupBy { it.occurredAt.atZone(zone).toLocalDate().let { date->if(period=="weekly")LedgerPeriods.weekStart(date,firstWeekday)else date } }
            groups.forEach { (date,entries)->
                val dateLabel=date.format(DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM).withLocale(java.util.Locale.forLanguageTag(if(ar)"ar"else"en")))
                Surface(shape=RoundedCornerShape(10.dp),color=MaterialTheme.colorScheme.surfaceContainerLow) {
                    Column(Modifier.fillMaxWidth().padding(10.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                        Text((if(period=="weekly")tr("Week of ","أسبوع ")else"")+dateLabel,style=MaterialTheme.typography.titleMedium,modifier=Modifier.testTag("records-date-$date"))
                        records.groupTotals[date]?.let { totals ->
                            FlowRow(horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                                Text(tr("Income ","الدخل ")+displayMoney(totals.income.amount.minor,main),color=incomeColor(s),style=MaterialTheme.typography.bodySmall)
                                Text(tr("Expenses ","المصروفات ")+displayMoney(totals.expense.amount.minor,main),color=expenseColor(s),style=MaterialTheme.typography.bodySmall)
                            }
                            if(!totals.income.complete||!totals.expense.complete)Caption(tr("Partial · missing rate","جزئي · سعر مفقود"))
                        }
                    }
                }
                entries.forEach { entry->EntryCard(s,entry){onEntry(entry.id)} }
            }
        }else rows.forEach { entry->EntryCard(s,entry){onEntry(entry.id)} }
        if(shown.size>visible)OutlinedButton(onClick={visible+=50}){Text(tr("Show 50 more","عرض ٥٠ أخرى"))}
    }
}
@Composable internal fun EntryCard(s:VaultState,e:JournalEntry,onSelect:(()->Unit)?=null) {
    val accounts = remember(s) { s.userAccounts().associateBy { it.id } }
    val category = remember(s, e) { s.categoryRows().firstOrNull { c ->
        e.postings.any { it.accountId.startsWith("${c.id}:") }
    } }
    val postings = remember(e, accounts) { e.postings.filter { it.accountId in accounts } }
    val colors = MaterialTheme.colorScheme
    val longest=if(LocalAmountsHidden.current)0 else postings.maxOfOrNull { money(it.signedMinor,it.currency,true).length }?:0
    val stack=LocalDensity.current.fontScale>1.2f || longest>16 || LocalConfiguration.current.screenWidthDp<360
    Surface(shape=vaultShapes.medium,color=colors.surface,
        modifier=Modifier.fillMaxWidth().testTag("entry-${e.id}").then(
            if(onSelect!=null)Modifier.heightIn(min=56.dp).clickable(role=Role.Button,onClick=onSelect)else Modifier)) {
        Row(Modifier.padding(horizontal=12.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            if(category!=null) Surface(shape=vaultShapes.small,color=colors.surfaceContainerLow) {
                CategoryIcon(category,s,modifier=Modifier.padding(6.dp))
            } else VaultGlyph(when(e.kind) {
                EntryKind.INCOME -> R.drawable.lc_banknote
                EntryKind.TRANSFER -> R.drawable.lc_landmark
                EntryKind.OPENING -> R.drawable.lc_wallet
                else -> R.drawable.lc_receipt
            })
            @Composable fun Identity(modifier:Modifier) {
            Column(modifier,verticalArrangement=Arrangement.spacedBy(3.dp)) {
                Text(category?.let { categoryName(it, LocalArabic.current) } ?: entryCategoryLabel(s,e,LocalArabic.current),
                    style=MaterialTheme.typography.titleSmall,maxLines=2,overflow=TextOverflow.Ellipsis)
                category?.parentId?.let { parent->s.categoryRows().firstOrNull { it.id==parent }?.let { Caption(tr("Within: ","ضمن: ")+categoryName(it,LocalArabic.current)) } }
                Text(postings.mapNotNull { accounts[it.accountId]?.name }.distinct().joinToString(if(e.kind==EntryKind.TRANSFER)" → "else" · "),
                    style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant,maxLines=2,overflow=TextOverflow.Ellipsis)
                val note = if (LocalAmountsHidden.current) tr("Details hidden","التفاصيل مخفية") else if(s.enabled("showDescription",true))entryDisplayNote(e,LocalArabic.current)else ""
                if(note.isNotBlank())Text(note,style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant,maxLines=1,overflow=TextOverflow.Ellipsis)
            }
            }
            @Composable fun Amounts() {
            Column(horizontalAlignment=Alignment.End,verticalArrangement=Arrangement.spacedBy(3.dp)) {
                postings.forEach { p ->
                    Text(displayMoney(p.signedMinor,p.currency,signed=true),
                        style=MaterialTheme.typography.titleSmall,fontWeight=FontWeight.SemiBold,
                        color=when { LocalAmountsHidden.current->colors.onSurface;p.signedMinor<0->expenseColor(s);p.signedMinor>0->incomeColor(s);else->colors.onSurface })
                }
                Text("\u2066${e.occurredAt.atZone(s.homeZone()).toLocalDate()}\u2069",style=MaterialTheme.typography.labelSmall,color=colors.onSurfaceVariant)
            }
            }
            if(stack) Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                Identity(Modifier.fillMaxWidth())
                Amounts()
            } else {
                Identity(Modifier.weight(1f))
                Amounts()
            }
        }
    }
}
@Composable internal fun StatisticsPage(s:VaultState,entries:List<JournalEntry> = s.entries) {
    val main=Currency.valueOf(s.setting("currency","EGP"));val ar=LocalArabic.current
    val data=s.categoryRows().map { c->val accounts=s.accounts.filter { it.id=="${c.id}:${it.currency}" }.map { it.id }.toSet();val filtered=entries.map { it.copy(postings=it.postings.filter { p->p.accountId in accounts }) };c to report(s,filtered,"EXPENSE",main).first }.filter { it.second!=0L }.sortedByDescending { it.second }
    Title(tr("Spending by category","المصروفات حسب الفئة"))
    if(data.isEmpty())Caption(tr("Your categories appear after your first expense.","تظهر الفئات بعد أول مصروف."))
    if(!report(s,entries,"EXPENSE",main).second)Notice(tr("Some historical conversions are missing; this report is incomplete.","بعض التحويلات التاريخية غير متاحة؛ التقرير غير مكتمل."))
    val sum=data.filter { it.second>0 }.fold(0L) { n,p->Math.addExact(n,p.second) }
    val chartSurface=MaterialTheme.colorScheme.background.toArgb()
    if(sum>0)Canvas(Modifier.fillMaxWidth().height(190.dp).testTag("category-chart-monthly")){val stroke=minOf(36f,size.width,size.height);var start=-90f;val diameter=minOf(size.width,size.height)-stroke;val offset=androidx.compose.ui.geometry.Offset((size.width-diameter)/2,(size.height-diameter)/2);data.filter { it.second>0 }.forEach { (c,n)->val sweep=n.toFloat()/sum*360;drawArc(Color(ChartColors.visible(android.graphics.Color.parseColor(c.accent),chartSurface)),start,sweep,false,topLeft=offset,size=androidx.compose.ui.geometry.Size(diameter,diameter),style=androidx.compose.ui.graphics.drawscope.Stroke(stroke));start+=sweep} }
    data.forEach { (c,n)->SurfaceCard{Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Row(Modifier.weight(1f),horizontalArrangement=Arrangement.spacedBy(8.dp)){CategoryIcon(c,s);Text(categoryName(c,ar),modifier=Modifier.weight(1f))};Text(displayMoney(n,main))};LinearProgressIndicator(progress={if(sum>0)(n.toFloat()/sum).coerceIn(0f,1f)else 0f},modifier=Modifier.fillMaxWidth());if(n>0&&sum>0)Caption("${BigDecimal.valueOf(n).multiply(BigDecimal(100)).divide(BigDecimal.valueOf(sum),1,RoundingMode.HALF_EVEN)}%")else Caption(tr("Net refund · excluded from positive spending chart","صافي استرداد · خارج رسم المصروفات الموجبة")) } }
}

@Composable internal fun RatesPage(s:VaultState,model:VaultModel) {
    Choice(tr("Main currency","العملة الرئيسية"),s.setting("currency","EGP"),Currency.entries.map { it.name to it.name }){model.setting("currency",it)}
    val q=s.latestFx();val main=Currency.valueOf(s.setting("currency","EGP"))
    if(q==null)Notice(tr("No rate snapshot yet. Native balances are available; combined foreign totals remain incomplete.","لا توجد أسعار صرف بعد. الأرصدة الأصلية متاحة والإجمالي بعملات أخرى غير مكتمل."))
    else SurfaceCard {
        Currency.entries.filter { it!=main }.forEach { c->
            val rate=q.perUsd.getValue(main).divide(q.perUsd.getValue(c),8,RoundingMode.HALF_EVEN)
            val value=if(rate.signum()==0)"< 0.00000001"else"≈ "+rate.stripTrailingZeros().toPlainString()
            ValueLine("\u20661 $c\u2069","\u2066$value $main\u2069")
        }
        Text(tr("Rate date: ","تاريخ السعر: ")+displayDateTime(q.effectiveAt,s.homeZone(),LocalArabic.current),style=MaterialTheme.typography.bodySmall,modifier=Modifier.testTag("accounts-rate-date"))
        Caption(tr("Checked: ","آخر تحقق: ")+displayDateTime(q.fetchedAt,s.homeZone(),LocalArabic.current))
        if(q.staleAt(Instant.now()))Text(tr("Stale cached rates","أسعار محفوظة قديمة"),color=MaterialTheme.colorScheme.error)
        Caption(q.provider)
        if(q.provider=="ExchangeRate-API")Caption("Rates By Exchange Rate API · exchangerate-api.com")
    }
    if(fxOffline())Notice(tr("Offline · saved rates remain available","غير متصل · الأسعار المحفوظة متاحة"))
    Button(onClick={model.execute(failureMessage={error,ar->fxRefreshFailureMessage(error,ar,s.homeZone())}) { refreshFx(model.repo) }},modifier=Modifier.heightIn(min=48.dp),enabled=!LocalBusy.current,colors=readableButtonColors()){Text(tr("Refresh rates","تحديث الأسعار"))};Caption(tr("Automatic daily reference rates. Your bank may use a different rate and fees.","أسعار مرجعية تُحدّث تلقائياً يومياً. قد يستخدم البنك سعراً ورسومًا مختلفة."))
}
@Composable private fun fxOffline():Boolean {
    val context=androidx.compose.ui.platform.LocalContext.current
    val manager=remember(context){context.getSystemService(android.net.ConnectivityManager::class.java)}
    var offline by remember(manager){mutableStateOf(manager.activeNetwork==null)}
    DisposableEffect(manager) {
        val callback=object:android.net.ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network:android.net.Network){offline=manager.activeNetwork==null}
            override fun onLost(network:android.net.Network){offline=manager.activeNetwork==null}
        }
        manager.registerDefaultNetworkCallback(callback)
        onDispose { manager.unregisterNetworkCallback(callback) }
    }
    return offline
}
@Composable internal fun SettingsPage(s:VaultState,model:VaultModel,activity:MainActivity,openBackup:()->Unit={},open:(String)->Unit={}) {
    MenuRow(tr("App updates","تحديثات التطبيق"),icon=R.drawable.lc_smartphone,value=BuildConfig.VERSION_NAME){open("updates")}
    MenuRow(tr("Google Drive sign-in & backups","تسجيل الدخول والنسخ على Google Drive"),icon=R.drawable.lc_shield_check,
        modifier=Modifier.testTag("settings-drive-backup"),onClick=openBackup)
    SectionLabel(tr("Preferences","التفضيلات"))
    Choice(tr("Language","اللغة"),s.setting("language","en"),listOf("en" to "English","ar" to "العربية")){model.setting("language",it)}
    Choice(tr("Appearance","المظهر"),s.setting("theme","system"),listOf("system" to tr("Follow phone","حسب الهاتف"),"light" to tr("Light","فاتح"),"dark" to tr("Dark","داكن"))){model.setting("theme",it)}
    Choice(tr("Main currency","العملة الرئيسية"),s.setting("currency","EGP"),Currency.entries.map { it.name to it.name }){model.setting("currency",it)}
    TimeZoneChoice(s.homeZone()){model.setting("homeTimezone",it)}
    SectionLabel(tr("Privacy","الخصوصية"))
    SurfaceCard {
        SettingToggle(tr("Hide amounts","إخفاء المبالغ"),tr("Masks balances and protects previews; show amounts to open financial details","يخفي الأرصدة ويحمي المعاينات؛ أظهر المبالغ لفتح التفاصيل المالية"),s.setting("hideAmounts","false")=="true"){if(it)activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);model.setting("hideAmounts",it.toString())}
        HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant.copy(alpha=0.3f))
        SettingToggle(tr("App lock","قفل التطبيق"),tr("Lock when leaving the app","قفل عند مغادرة التطبيق"),s.setting("appLock","false")=="true") { enabled->if(!enabled||activity.deviceHasLock()){val token=activity.beginAppLockPreference(enabled);model.execute(onSuccess={activity.finishAppLockPreference(token,true)},onFailure={activity.finishAppLockPreference(token,false)}){model.repo.setting("appLock",enabled.toString())}}else model.report(trDeviceMessage(s.setting("language","en")=="ar","Set a device PIN or biometric lock first.","فعّل رمز قفل الهاتف أو البصمة أولاً.")) }
        HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant.copy(alpha=0.3f))
        SettingToggle(tr("Hide screenshots","إخفاء لقطات الشاشة"),tr("Also hides the recent-app preview","ومعاينة التطبيقات الأخيرة"),s.setting("privacyScreen","true")=="true"){model.setting("privacyScreen",it.toString())}
    }
    LedgerSettings(s,model,open)
    SectionLabel(tr("Access","الأذونات"))
    PermissionSettings(activity)
    SectionLabel(tr("About","حول التطبيق"))
    LicensesButton()
    Caption("SaldoVault ${BuildConfig.VERSION_NAME} · ${BuildConfig.VERSION_CODE}")
}
internal fun trDeviceMessage(ar:Boolean,en:String,arabic:String)=if(ar)arabic else en

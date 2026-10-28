package com.saldovault.app

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.cancel
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.heading
import com.saldovault.app.data.*
import com.saldovault.core.*
import java.util.UUID

internal fun categoryTree(categories:List<Category>):List<Pair<Category,Int>> {
    val children=categories.groupBy { it.parentId };val ids=categories.map { it.id }.toHashSet()
    val stack=ArrayDeque<Pair<Category,Int>>()
    categories.filter { it.parentId !in ids }.asReversed().forEach { stack.addLast(it to 0) }
    val result=mutableListOf<Pair<Category,Int>>();val seen=mutableSetOf<String>()
    while(stack.isNotEmpty()) {
        val (category,depth)=stack.removeLast()
        if(!seen.add(category.id))continue
        result+=category to depth
        children[category.id].orEmpty().asReversed().forEach { stack.addLast(it to depth+1) }
    }
    categories.filter { it.id !in seen }.forEach { result+=it to 0 }
    return result
}

internal fun categoryImageSaver(secrets:DeviceSecrets)=listSaver<DocumentRow?,String>(
    save={row->row?.let { listOf(it.id,android.util.Base64.encodeToString(secrets.seal(CategoryAssets.bytes(it)),android.util.Base64.NO_WRAP)) }?:emptyList()},
    restore={saved->runCatching {
        require(saved.size==2)
        DocumentRow(saved[0],"categoryasset",android.util.Base64.encodeToString(secrets.unseal(android.util.Base64.decode(saved[1],android.util.Base64.NO_WRAP)),android.util.Base64.NO_WRAP)).also(CategoryAssets::validate)
    }.getOrNull()}
)
@Composable internal fun CategoryIcon(c:Category,s:VaultState,modifier:Modifier=Modifier,previewAsset:DocumentRow?=null) {
    val builtin=categoryIcons.firstOrNull { it.key==c.icon }
    val context=LocalContext.current
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null,c.icon,previewAsset) {
        value=null
        if(c.icon.startsWith("asset:"))value=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val row=previewAsset?.takeIf { it.id==c.icon }?:(context.applicationContext as VaultApp).repository.dao.document(c.icon)
            row?.let { runCatching { val bytes=CategoryAssets.bytes(it);BitmapFactory.decodeByteArray(bytes,0,bytes.size).asImageBitmap() }.getOrNull() }
        }
    }
    val rendered=bitmap
    when {
        builtin!=null->Icon(painterResource(builtin.resource),contentDescription=null,modifier=modifier.size(28.dp),tint=MaterialTheme.colorScheme.onSurface)
        rendered!=null->Image(rendered,contentDescription=null,modifier=modifier.size(28.dp))
        else->Text(if(c.icon.startsWith("asset:")||c.icon.startsWith("lucide:"))"◇"else c.icon,modifier=modifier.background(Color(0xFF2D3440),RoundedCornerShape(4.dp)),fontSize=24.sp,color=Color.White)
    }
}
/** Side actions leave the short landscape IME viewport available for the focused field. */
@Composable private fun CategorySideActionDialog(title:String,close:()->Unit,error:String?=null,actions:@Composable RowScope.()->Unit,content:@Composable ColumnScope.()->Unit) {
    val scroll=rememberScrollState();val errorTarget=remember { BringIntoViewRequester() }
    LaunchedEffect(error) { if(error!=null){withFrameNanos { };errorTarget.bringIntoView()} }
    androidx.compose.ui.window.Dialog(onDismissRequest=close,properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)) {
        Surface(modifier=Modifier.safeDrawingPadding().widthIn(max=LocalConfiguration.current.screenWidthDp.dp-48.dp).semantics { paneTitle=title },shape=MaterialTheme.shapes.extraLarge,color=MaterialTheme.colorScheme.surfaceContainerHigh) {
            Row(Modifier.padding(horizontal=8.dp),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f).verticalScroll(scroll),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    Text(title,style=MaterialTheme.typography.headlineSmall,modifier=Modifier.semantics { heading() })
                    error?.let { Text(it,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall,modifier=Modifier.bringIntoViewRequester(errorTarget)) }
                    content()
                }
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically,content=actions)
            }
        }
    }
}
@Composable fun CategoryEditor(s:VaultState,model:VaultModel,id:String?,close:()->Unit) {
    val editorScope=rememberCoroutineScope()
    var keyboard by remember { mutableStateOf<SoftwareKeyboardController?>(null) }
    var saveAttempt by remember { mutableIntStateOf(0) }
    val closeEditor={editorScope.cancel();close()}
    val context=LocalContext.current
    val imageSaver=remember(context){categoryImageSaver(DeviceSecrets(context))}
    var pendingAsset by rememberSaveable(stateSaver=imageSaver) { mutableStateOf<DocumentRow?>(null) }
    val old=s.categoryRows().firstOrNull { it.id==id }
    var english by rememberSaveable { mutableStateOf(old?.english?:"") };var arabic by rememberSaveable { mutableStateOf(old?.arabic?:"") }
    var icon by rememberSaveable { mutableStateOf(old?.icon?:"lucide:wallet") };var color by rememberSaveable { mutableStateOf(old?.accent?:"#D9B76A") }
    var aliases by rememberSaveable { mutableStateOf(old?.aliases?.joinToString(", ")?:"") };var notes by rememberSaveable { mutableStateOf(old?.notes?:"") }
    var parent by rememberSaveable { mutableStateOf(old?.parentId?:"") };var query by rememberSaveable { mutableStateOf("") }
    var choose by rememberSaveable { mutableStateOf(false) }
    var details by rememberSaveable { mutableStateOf(false) }
    var saveError by rememberSaveable { mutableStateOf<String?>(null) }
    val englishError=saveError?.takeIf { it=="Enter an English name of 1 to 60 characters." }?.let { operationFailureMessage(it,LocalArabic.current) }
    val duplicateError=saveError?.takeIf { it=="A category with this name already exists" }?.let { operationFailureMessage(it,LocalArabic.current) }
    val duplicateTarget=remember { BringIntoViewRequester() }
    LaunchedEffect(duplicateError,saveAttempt) { if(duplicateError!=null){withFrameNanos { };duplicateTarget.bringIntoView()} }
    val arabicError=saveError?.takeIf { it=="Enter an Arabic name of 1 to 60 characters." }?.let { operationFailureMessage(it,LocalArabic.current) }
    val accentError=saveError?.takeIf { it=="Enter a colour as #RRGGBB, for example #D9B76A." }?.let { operationFailureMessage(it,LocalArabic.current) }
    val categoryKey=rememberSaveable { id?:UUID.randomUUID().toString() }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri->if(uri!=null){saveError=null;model.clearMessage();model.execute(reportFailure={!editorScope.isActive},onFailure={saveError=it.message.orEmpty()}) {
        val input=requireNotNull(context.contentResolver.openInputStream(uri)).use { stream->
            val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(8192)
            while(true){val n=stream.read(buffer);if(n<0)break;require(out.size()+n<=CategoryAssets.MAX_INPUT){"Choose an image smaller than 4 MB"};out.write(buffer,0,n)}
            out.toByteArray()
        }
        val asset=CategoryAssets.prepare(input)
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main){pendingAsset=asset;icon=asset.id}
    } } }
    val save:()->Unit={saveAttempt++;keyboard?.hide();saveError=null;model.clearMessage();model.execute(reportFailure={!editorScope.isActive},onSuccess=closeEditor,onFailure={saveError=it.message.orEmpty()}) {
        model.repo.saveCategory(Category(categoryKey,english.trim(),arabic.trim().ifBlank { english.trim() },icon,color,aliases.split(',', '،').map { it.trim() }.filter { it.isNotBlank() }.distinct(),parent.ifBlank { null },notes.trim(),old?.archivedAt,old?.revision?:1),pendingAsset?.takeIf { it.id==icon })
    }}
    val title=tr("Category studio","تصميم الفئة")
    val error=saveError?.takeIf { englishError==null&&arabicError==null&&duplicateError==null&&accentError==null }?.let { operationFailureMessage(it,LocalArabic.current) }
    val landscape=LocalConfiguration.current.screenHeightDp<LocalConfiguration.current.screenWidthDp
    val fieldErrorTarget=remember { BringIntoViewRequester() }
    val content:@Composable ColumnScope.()->Unit={
        val dialogKeyboard=LocalSoftwareKeyboardController.current
        SideEffect { keyboard=dialogKeyboard }
        val imeBottom=WindowInsets.ime.getBottom(LocalDensity.current)
        LaunchedEffect(saveAttempt,saveError,imeBottom) {
            if(imeBottom==0&&(englishError!=null||arabicError!=null||accentError!=null)) {
                withFrameNanos { };fieldErrorTarget.bringIntoView()
            }
        }
        Box(if(englishError!=null)Modifier.bringIntoViewRequester(fieldErrorTarget)else Modifier) { Field(tr("English name","الاسم بالإنجليزية"),english,{english=it;saveError=null},error=englishError) }
        Box(if(arabicError!=null)Modifier.bringIntoViewRequester(fieldErrorTarget)else Modifier) { Field(tr("Arabic name","الاسم بالعربية"),arabic,{arabic=it;saveError=null},error=arabicError) }
        if(duplicateError!=null)Text(duplicateError,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall,modifier=Modifier.bringIntoViewRequester(duplicateTarget))
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            CategoryIcon(Category(categoryKey,english,arabic,icon,color,emptyList()),s,previewAsset=pendingAsset)
            val selectedIcon=categoryIcons.firstOrNull { it.key==icon||it.emoji==icon }?.let { tr(it.english,it.arabic) }?:if(icon.startsWith("asset:"))tr("Personal image","صورة شخصية")else icon
            OutlinedButton(modifier=Modifier.semantics { stateDescription=selectedIcon },onClick={choose=true}){Text(tr("Choose an icon","اختر أيقونة"))}
        }
        Box(if(accentError!=null)Modifier.bringIntoViewRequester(fieldErrorTarget)else Modifier) { Field(tr("Accent · #RRGGBB","لون التمييز · \u2066#RRGGBB\u2069"),color,{color=it;saveError=null},error=accentError,leftToRight=true) }
        OutlinedButton(colors=readableOutlinedButtonColors(),enabled=!LocalBusy.current,onClick={picker.launch(arrayOf("image/png","image/webp","image/jpeg"))}){Text(tr("Use a personal image","استخدام صورة شخصية"))}
        Caption(tr("PNG, WebP or JPEG · up to 4 MB · center cropped. Personal icons are encrypted and included in backups.","PNG أو WebP أو JPEG · حتى ٤ ميجابايت · قص من المنتصف. الأيقونات الشخصية مشفرة ومشمولة في النسخ."))
        Choice(tr("Parent category · optional","الفئة الرئيسية · اختياري"),parent,listOf("" to tr("None","بدون"))+s.categoryRows().filter { it.id!=categoryKey }.map { it.id to categoryName(it,LocalArabic.current) }){parent=it}
        val detailState=if(details)tr("Expanded","موسعة")else tr("Collapsed","مطوية")
        TextButton(modifier=Modifier.semantics { stateDescription=detailState },onClick={details=!details}) { Text(if(details)tr("Hide details","إخفاء التفاصيل")else tr("More details","تفاصيل إضافية")) }
        if(details) {
            Field(tr("Also understand · optional synonyms","كلمات بنفس المعنى · اختياري"),aliases,{aliases=it},lines=2,minLines=if(landscape)1 else 2)
            Field(tr("Personal notes","ملاحظات شخصية"),notes,{notes=it},lines=2,minLines=if(landscape)1 else 2)
        }
    }
    if(landscape)CategorySideActionDialog(title,closeEditor,error,actions={
        TextButton(onClick=closeEditor){Text(tr("Cancel","إلغاء"))}
        Button(colors=readableButtonColors(),enabled=!LocalBusy.current,onClick=save){Text(tr("Save","حفظ"))}
    },content=content)else Editor(title,closeEditor,save,error=error,content=content)
    if(choose) {
        val iconsTitle=tr("Category icons","أيقونات الفئات")
        val q=CategoryResolver.normalize(query)
        val found=categoryIcons.filter { q.isBlank()||CategoryResolver.normalize(it.english+" "+it.arabic).contains(q) }
        val search:@Composable ()->Unit={Field(tr("Search in Arabic or English","ابحث بالعربية أو الإنجليزية"),query,{query=it})}
        val emoji:@Composable ()->Unit={Choice(tr("Or choose an emoji","أو اختر رمزاً تعبيرياً"),icon,categoryIcons.filter { it.emoji.isNotEmpty() }.map { it.emoji to (it.emoji+" · "+tr(it.english,it.arabic)) }){icon=it;choose=false}}
        val option:@Composable (Int)->Unit={i->val item=found[i];Row(Modifier.fillMaxWidth().clickable { icon=item.key;choose=false }.padding(vertical=10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Icon(painterResource(item.resource),null,tint=MaterialTheme.colorScheme.onSurface)
            Text(if(LocalArabic.current)item.arabic else item.english,color=MaterialTheme.colorScheme.onSurface)
        } }
        val closeIcons={choose=false}
        CategorySideActionDialog(iconsTitle,closeIcons,actions={TextButton(onClick=closeIcons){Text(tr("Close","إغلاق"))}}) {
            search();emoji();found.indices.forEach { option(it) }
            if(found.isEmpty())Caption(tr("No matching icons","لا توجد أيقونات مطابقة"))
        }
    }
}

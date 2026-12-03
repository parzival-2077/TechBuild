@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package techbuild

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.ComposeViewport
import kotlinx.browser.document
import kotlinx.coroutines.launch

private val stitchColors = darkColorScheme(
    primary=Color(0xFF84F3FF), onPrimary=Color(0xFF00363B),
    primaryContainer=Color(0xFF004F55), onPrimaryContainer=Color(0xFF87F3FF),
    secondary=Color(0xFFB1CBD0), onSecondary=Color(0xFF1C3438),
    secondaryContainer=Color(0xFF354D51), onSecondaryContainer=Color(0xFFCDE7EC),
    tertiary=Color(0xFFD8E1FF), background=Color(0xFF0C1516), onBackground=Color(0xFFDBE4E6),
    surface=Color(0xFF0C1516), onSurface=Color(0xFFDBE4E6),
    surfaceVariant=Color(0xFF232B2D), onSurfaceVariant=Color(0xFFBBC9CB),
    surfaceContainerLowest=Color(0xFF071011), surfaceContainerLow=Color(0xFF151D1F),
    surfaceContainer=Color(0xFF192123), surfaceContainerHigh=Color(0xFF232B2D),
    surfaceContainerHighest=Color(0xFF2E3638),
    outline=Color(0xFF869395), outlineVariant=Color(0xFF3C494B),
    error=Color(0xFFFFB4AB), onError=Color(0xFF690005),
    errorContainer=Color(0xFF93000A), onErrorContainer=Color(0xFFFFDAD6)
)
fun main() {
    hideLoading()
    ComposeViewport(document.body!!) {
        MaterialTheme(colorScheme=stitchColors, shapes=Shapes(
            small=RoundedCornerShape(12.dp), medium=RoundedCornerShape(20.dp),
            large=RoundedCornerShape(28.dp), extraLarge=RoundedCornerShape(32.dp)
        )) { App() }
    }
}
@Composable fun App() {
    val scope=rememberCoroutineScope()
    var pending by remember { mutableIntStateOf(0) }
    val busy=pending>0
    val actions: (suspend ()->Unit)->Unit = { block -> pending++; scope.launch {
        try { block() } catch(e:Exception) { State.notice=e.message?:"Не удалось выполнить запрос" } finally { pending-- }
    } }
    LaunchedEffect(Unit) { actions { Api.restoreSession();State.categories=Api.request("/categories") } }
    val pages=listOf("Каталог","Конфигуратор","Готовые сборки","Мои сборки","Корзина и заказы","Профиль") +
        if(State.user?.role=="admin") listOf("Администрирование") else emptyList()
    Surface(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val narrow=maxWidth<1000.dp
            Column(Modifier.fillMaxSize()) {
                Surface(color=Color(0xFF151D1F)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal=if(narrow)16.dp else 28.dp,vertical=16.dp),
                        horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically) {
                        Surface(shape=RoundedCornerShape(14.dp),color=MaterialTheme.colorScheme.primaryContainer) {
                            Text("TB",Modifier.padding(12.dp),color=MaterialTheme.colorScheme.primary,style=MaterialTheme.typography.titleMedium)
                        }
                        Column(Modifier.weight(1f)) {
                            Text("TechBuild",style=MaterialTheme.typography.titleLarge)
                            if(!narrow) Text("Комплектующие. Совместимость. Ваш компьютер.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if(!narrow) AssistChip(onClick={State.page="Конфигуратор"},label={Text("Сборка ${State.selected.size}/8 · ${money(State.selected.sumOf { it.price })}")})
                        AppTextButton(onClick={State.page="Профиль"}) { Text(if(State.restoringSession) "Проверка входа…" else State.user?.name?:if(State.sessionRestoreFailed) "Повторить вход" else "Войти",maxLines=1) }
                        if(!narrow) FilledTonalButton(onClick={State.page="Корзина и заказы"}) { ActionLabel("Корзина","cart") }
                    }
                }
                if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    if(!narrow) Surface(Modifier.width(252.dp).fillMaxHeight(),color=Color(0xFF151D1F)) {
                        Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                            Text("ВАШЕ ПРОСТРАНСТВО",Modifier.padding(12.dp),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            pages.forEach { page ->
                                Surface(onClick={State.page=page},shape=RoundedCornerShape(24.dp),
                                    color=if(State.page==page)MaterialTheme.colorScheme.secondaryContainer else Color.Transparent) {
                                    Row(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=14.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                                        AppIcon(pageIcon(page))
                                        Text(pageLabel(page),Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.labelLarge)
                                    }
                                }
                            }
                            Spacer(Modifier.height(20.dp))
                            Text("8 компонентов — одна продуманная сборка",Modifier.padding(12.dp),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        if(narrow) { var menu by remember { mutableStateOf(false) }; Box(Modifier.padding(horizontal=12.dp)) {
                            AppTextButton(onClick={menu=true}) { ActionLabel(pageLabel(State.page),"menu") }
                            DropdownMenu(expanded=menu,onDismissRequest={menu=false}) { pages.forEach { page -> DropdownMenuItem(text={Text(pageLabel(page))},leadingIcon={AppIcon(pageIcon(page))},onClick={State.page=page;menu=false}) } }
                        } }
                        if(State.notice.isNotBlank()) Surface(color=MaterialTheme.colorScheme.secondaryContainer) {
                            Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically) {
                                Text(State.notice,Modifier.weight(1f)); AppTextButton(onClick={State.notice=""}) { ActionLabel("Закрыть","close") }
                            }
                        }
                        key(State.page) {
                            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(if(narrow)16.dp else 28.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
                                when(State.page) {
                                    "Каталог" -> CatalogPage(busy,actions)
                                    "Конфигуратор" -> ConfiguratorPage(busy,actions)
                                    "Готовые сборки" -> TemplatesPage(busy,actions)
                                    "Мои сборки" -> BuildsPage(busy,actions)
                                    "Корзина и заказы" -> ShopPage(busy,actions)
                                    "Администрирование" -> if(State.user?.role=="admin") AdminPage(busy,actions) else Text("Требуются права администратора")
                                    else -> ProfilePage(busy,actions)
                                }
                                Spacer(Modifier.height(20.dp))
                                Text("TechBuild · Версия $APP_VERSION",color=MaterialTheme.colorScheme.onSurfaceVariant,fontSize=12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}
@Composable fun Title(text:String,sub:String="") { Text(text,style=MaterialTheme.typography.headlineMedium); if(sub.isNotBlank()) Text(sub,color=MaterialTheme.colorScheme.onSurfaceVariant) }
@Composable fun Input(label:String,value:String,onChange:(String)->Unit,modifier:Modifier=Modifier.fillMaxWidth(),lines:Int=1) { OutlinedTextField(value=value,onValueChange=onChange,label={Text(label)},modifier=modifier,singleLine=lines==1,minLines=lines) }
@Composable fun Select(label:String,value:String,options:List<Pair<String,String>>,onChange:(String)->Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        AppOutlinedButton(onClick={expanded=true},modifier=Modifier.height(controlHeight).widthIn(max=480.dp)) {
            Text("$label: ${options.firstOrNull { it.first==value }?.second?:value}",Modifier.weight(1f,fill=false),maxLines=1,overflow=TextOverflow.Ellipsis)
            Spacer(Modifier.width(8.dp)); AppIcon("down")
        }
        DropdownMenu(expanded=expanded,onDismissRequest={expanded=false},modifier=Modifier.widthIn(max=400.dp)) {
            options.forEach { (key,text) -> DropdownMenuItem(text={Text(text)},onClick={onChange(key);expanded=false}) }
        }
    }
}
@Composable fun Confirm(label:String,onConfirm:()->Unit) { var show by remember { mutableStateOf(false) }; AppTextButton(onClick={show=true}) { Text(label) }; if(show) AlertDialog(onDismissRequest={show=false},title={Text(label)},text={Text("Подтвердите действие")},confirmButton={AppButton(onClick={show=false;onConfirm()}) { Text("Подтвердить") }},dismissButton={AppTextButton(onClick={show=false}) { Text("Отмена") }}) }
@Composable fun NeedLogin():Boolean {
    if(State.restoringSession) { Text("Восстанавливаем вход…");LinearProgressIndicator(Modifier.fillMaxWidth());return true }
    if(State.sessionRestoreFailed) {
        Text("Сохранённый вход пока не удалось проверить. Откройте профиль и повторите проверку.")
        AppButton(onClick={State.page="Профиль"}) { Text("Открыть профиль") };return true
    }
    if(State.user!=null) return false; Text("Войдите в аккаунт, чтобы открыть этот раздел"); AppButton(onClick={State.page="Профиль"}) { Text("Войти или зарегистрироваться") }; return true }
@Composable fun CheckView(v:Validation?) {
    if(v==null) { Text("Выберите компоненты для проверки"); return }
    if(State.page=="Конфигуратор" && State.selected.any { it.price<=0 }) Text("У части компонентов не указана цена. Итог неполный.",color=MaterialTheme.colorScheme.error)
    Text("Итого ${money(v.total)}",style=MaterialTheme.typography.titleLarge)
    if(v.watts!=null) Text("Расчётное потребление: ${v.watts} Вт")
    else Text("Выберите процессор и видеокарту для расчёта мощности")
    if(v.recommendedWatts!=null) Text("Блок питания: от ${v.recommendedWatts} Вт",color=MaterialTheme.colorScheme.primary)
    Text("Расчётная оценка: CPU + GPU + 75 Вт, запас БП 25%. Для части GPU используется паспортная мощность референсной модели.",style=MaterialTheme.typography.bodySmall)
    if(v.compatible) Text("Совместимость подтверждена по заполненным характеристикам",color=MaterialTheme.colorScheme.primary)
    if(v.errors.isNotEmpty()) Surface(color=MaterialTheme.colorScheme.errorContainer,shape=MaterialTheme.shapes.medium) {
        Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            ActionLabel("Есть несовместимые детали", "warning")
            v.errors.forEach { Text(it,color=MaterialTheme.colorScheme.onErrorContainer) }
        }
    }
    if(v.warnings.isNotEmpty()) Surface(color=MaterialTheme.colorScheme.tertiaryContainer,shape=MaterialTheme.shapes.medium) {
        Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("Нужно проверить",style=MaterialTheme.typography.titleSmall)
            v.warnings.forEach { Text(it,color=MaterialTheme.colorScheme.onTertiaryContainer) }
        }
    }
}

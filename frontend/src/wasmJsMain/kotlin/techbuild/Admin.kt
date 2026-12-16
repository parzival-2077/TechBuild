@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, kotlin.js.ExperimentalWasmJsInterop::class)
package techbuild

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.ktor.http.*
import kotlinx.serialization.json.*

@Composable fun AdminPage(busy:Boolean,act:(suspend ()->Unit)->Unit) {
    var tab by remember { mutableStateOf("Товары") }
    Title("Управление магазином")
    Select("Раздел",tab,listOf("Товары","Заказы","Пользователи","Готовые сборки","Правила","Категории","Журнал безопасности","Импорт").map { it to it }) { tab=it }
    when(tab) { "Товары"->AdminProducts(busy,act);"Заказы"->AdminOrders(busy,act);"Пользователи"->AdminUsers(busy,act);"Готовые сборки"->AdminTemplates(busy,act);"Правила"->AdminRules(busy,act);"Категории"->AdminCategories(busy,act);"Журнал безопасности"->AdminAudit(busy,act);else->AdminImport(busy,act) }
}
@Composable fun AdminProducts(busy:Boolean,act:(suspend ()->Unit)->Unit) {
    var result by remember { mutableStateOf<ProductPage?>(null) }; var page by remember { mutableIntStateOf(1) }; var search by remember { mutableStateOf("") }; var edited by remember { mutableStateOf<Product?>(null) }
    var saveError by remember { mutableStateOf("") }
    LaunchedEffect(edited) { saveError="" }
    var missingPrice by remember { mutableStateOf(false) }
    var missingCount by remember { mutableLongStateOf(0) }
    suspend fun load() {
        result=Api.request("/products?admin=true&page=$page&missingPrice=$missingPrice&search=${search.encodeURLParameter()}")
        val audit:ProductPage=Api.request("/products?admin=true&missingPrice=true&size=1")
        missingCount=audit.total
    }
    LaunchedEffect(page,missingPrice) { act { load() } }
    AppFilterChip(selected=missingPrice,onClick={missingPrice=!missingPrice;page=1},label={Text("Без цены: $missingCount")})
    Input("Поиск",search,{search=it}); FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) { AppButton(enabled=!busy,onClick={page=1;act { load() }}) { ActionLabel("Найти","search") };AppOutlinedButton(onClick={edited=Product(category="cpu",name="",price=0)}) { ActionLabel("Добавить товар","add") } }
    result?.let { r -> Text("Всего: ${r.total}");r.items.forEach { p -> OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp)) { Text("#${p.id} · ${p.name}");Text("${priceLabel(p.price)} · остаток ${p.stock} · ${if(p.active)"в продаже" else "архив"}");FlowRow { AppTextButton(onClick={edited=p}) { ActionLabel("Редактировать","edit") };if(p.active) Confirm("Снять с продажи") { act { Api.request<Health>("/admin/products/${p.id}",HttpMethod.Delete);load() } } } } } };Pagination(page,r.pages,busy=busy) { page=it } }
    edited?.let { p -> ProductEditor(p,busy,onClose={edited=null},saveError=saveError,onSave={ product ->
        saveError=""
        act {
            try {
                Api.send<Product,Product>(if(product.id==0L)"/admin/products" else "/admin/products/${product.id}",product,if(product.id==0L)HttpMethod.Post else HttpMethod.Put)
                edited=null;load();State.notice="Товар сохранён"
            } catch(e:Exception) { saveError=e.message?:"Не удалось сохранить товар" }
        }
    }) }
}
@Composable fun AdminOrders(busy:Boolean,act:(suspend ()->Unit)->Unit) {
    var items by remember { mutableStateOf<List<Order>>(emptyList()) };var page by remember { mutableIntStateOf(1) }
    suspend fun load() { items=Api.request("/admin/orders?page=$page") };LaunchedEffect(page) { act { load() } }
    AppOutlinedButton(enabled=!busy,onClick={act { load() }}) { ActionLabel("Обновить","refresh") }
    if(items.isEmpty()) Text("Заказов нет")
    items.forEach { o -> OrderCard(o) { Select("Статус",o.status,statusNames.entries.map { it.key to it.value }) { status -> act { Api.send<StatusChange,Order>("/admin/orders/${o.id}",StatusChange(status),HttpMethod.Put);load() } } } }
    Pagination(page,busy=busy,hasNext=items.size==50) { page=it }
}
@Composable fun AdminUsers(busy:Boolean,act:(suspend ()->Unit)->Unit) {
    var items by remember { mutableStateOf<List<User>>(emptyList()) };var page by remember { mutableIntStateOf(1) };var edited by remember { mutableStateOf<User?>(null) }
    suspend fun load() { items=Api.request("/admin/users?page=$page") };LaunchedEffect(page) { act { load() } }
    items.forEach { u -> OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp)) { Text("${u.name} · ${u.email}");Text("${u.role} · ${if(u.active)"активен" else "отключён"}");AppTextButton(enabled=u.id!=State.user?.id,onClick={edited=u}) { ActionLabel("Редактировать","edit") } } } }
    Pagination(page,busy=busy,hasNext=items.size==50) { page=it }
    edited?.let { u -> var email by remember { mutableStateOf(u.email) };var name by remember { mutableStateOf(u.name) };var role by remember { mutableStateOf(u.role) };var active by remember { mutableStateOf(u.active) }
        AlertDialog(onDismissRequest={edited=null},title={Text("Пользователь #${u.id}")},text={Column(verticalArrangement=Arrangement.spacedBy(10.dp)) { Input("Email",email,{email=it});Input("Имя",name,{name=it});Select("Роль",role,listOf("customer" to "Покупатель","admin" to "Администратор")) { role=it };AppFilterChip(selected=active,onClick={active=!active},label={Text("Активен")}) }},confirmButton={AppButton(enabled=!busy,onClick={act { Api.send<UserEdit,User>("/admin/users/${u.id}",UserEdit(email,name,role,active),HttpMethod.Put);edited=null;load() }}) { Text("Сохранить") }},dismissButton={AppTextButton(onClick={edited=null}) { Text("Отмена") }})
    }
}
@Composable fun AdminTemplates(busy:Boolean,act:(suspend ()->Unit)->Unit) {
    var items by remember { mutableStateOf<List<Template>>(emptyList()) };var edited by remember { mutableStateOf<Template?>(null) }
    suspend fun load() { items=Api.request("/admin/templates") };LaunchedEffect(Unit) { act { load() } }
    AppButton(onClick={edited=Template(0,"","work","",false,State.selected,validateEmpty())}) { Text("Создать из текущего конфигуратора") }
    items.forEach { t -> Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) { Text(t.name);Text(if(t.published)"Опубликована" else "Черновик");CheckView(t.validation);AppTextButton(onClick={State.openBuild(t.products,t.name)}) { Text("Открыть компоненты в конфигураторе") };AppTextButton(onClick={edited=t}) { ActionLabel("Редактировать","edit") };Confirm("Удалить шаблон") { act { Api.request<Health>("/admin/templates/${t.id}",HttpMethod.Delete);load() } } } } }
    edited?.let { t -> var name by remember { mutableStateOf(t.name) };var purpose by remember { mutableStateOf(t.purpose) };var description by remember { mutableStateOf(t.description) };var ids by remember { mutableStateOf(t.products.joinToString(",") { it.id.toString() }) };var published by remember { mutableStateOf(t.published) }
        AlertDialog(onDismissRequest={edited=null},title={Text("Шаблон сборки")},text={Column(Modifier.heightIn(max=500.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) { Input("Название",name,{name=it});Select("Назначение",purpose,listOf("gaming" to "Игры","work" to "Работа","editing" to "Монтаж","server" to "Сервер")) { purpose=it };Input("Описание",description,{description=it},lines=3);Input("ID компонентов через запятую",ids,{ids=it});AppTextButton(onClick={ids=State.selected.joinToString(",") { it.id.toString() }}) { Text("Взять из текущего конфигуратора") };AppFilterChip(selected=published,onClick={published=!published},label={Text("Опубликовать")});Text("Сервер проверяет все характеристики перед публикацией.") }},confirmButton={AppButton(enabled=!busy,onClick={act { val productIds=ids.split(',').filter { it.isNotBlank() }.map { it.trim().toLong() };Api.send<TemplateInput,Template>(if(t.id==0L)"/admin/templates" else "/admin/templates/${t.id}",TemplateInput(name,purpose,description,productIds,published),if(t.id==0L)HttpMethod.Post else HttpMethod.Put);edited=null;load() }}) { Text("Сохранить") }},dismissButton={AppTextButton(onClick={edited=null}) { Text("Отмена") }})
    }
}
fun validateEmpty()=Validation(emptyList(),emptyList(),0)
@Composable fun AdminRules(busy:Boolean,act:(suspend ()->Unit)->Unit) {
    var items by remember { mutableStateOf<List<Rule>>(emptyList()) };var edited by remember { mutableStateOf<Rule?>(null) }
    suspend fun load() { items=Api.request("/admin/rules") };LaunchedEffect(Unit) { act { load() } }
    AppButton(onClick={edited=Rule(name="",leftCategory="cpu",leftKey="socket",rightCategory="motherboard",rightKey="socket")}) { Text("Добавить правило") }
    items.forEach { r -> OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp)) { Text("${r.name} · ${if(r.enabled)"включено" else "выключено"}");Text("${r.leftCategory}.${r.leftKey} ${r.operator} ${r.rightCategory}.${r.rightKey}");AppTextButton(onClick={edited=r}) { ActionLabel("Редактировать","edit") };Confirm("Удалить правило") { act { Api.request<Health>("/admin/rules/${r.id}",HttpMethod.Delete);load() } } } } }
    edited?.let { r -> var name by remember { mutableStateOf(r.name) };var left by remember { mutableStateOf(r.leftCategory) };var right by remember { mutableStateOf(r.rightCategory) };var lk by remember { mutableStateOf(r.leftKey) };var rk by remember { mutableStateOf(r.rightKey) };var op by remember { mutableStateOf(r.operator) };var enabled by remember { mutableStateOf(r.enabled) }
        AlertDialog(onDismissRequest={edited=null},title={Text("Правило совместимости")},text={Column(Modifier.heightIn(max=500.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) { Input("Текст ошибки",name,{name=it});Select("Левая категория",left,State.categories.map { it.id to it.name }) { left=it };Input("Левое поле",lk,{lk=it});Select("Правая категория",right,State.categories.map { it.id to it.name }) { right=it };Input("Правое поле",rk,{rk=it});Select("Проверка",op,listOf("equal" to "Равны","contains" to "Правый список содержит левое","gte" to "Левое ≥ правого","lte" to "Левое ≤ правого")) { op=it };AppFilterChip(selected=enabled,onClick={enabled=!enabled},label={Text("Включено")}) }},confirmButton={AppButton(enabled=!busy,onClick={act { Api.send<Rule,Rule>(if(r.id==0L)"/admin/rules" else "/admin/rules/${r.id}",Rule(r.id,name,left,lk,right,rk,op,enabled),if(r.id==0L)HttpMethod.Post else HttpMethod.Put);edited=null;load() }}) { Text("Сохранить") }},dismissButton={AppTextButton(onClick={edited=null}) { Text("Отмена") }})
    }
}
@Composable fun AdminCategories(busy:Boolean,act:(suspend ()->Unit)->Unit) {
    var id by remember { mutableStateOf("") };var name by remember { mutableStateOf("") };var edit by remember { mutableStateOf(false) }
    State.categories.forEach { c -> Row(Modifier.fillMaxWidth(),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) { Text("${c.id}: ${c.name}",Modifier.weight(1f));AppTextButton(onClick={id=c.id;name=c.name;edit=true}) { Text("Изменить") };if(c.id !in coreSlots && c.id!="other") Confirm("Удалить") { act { Api.request<Health>("/admin/categories/${c.id}",HttpMethod.Delete);State.categories=Api.request("/categories") } } } }
    Input("Код новой категории",id,{if(!edit)id=it});Input("Название категории",name,{name=it});FlowRow { AppButton(enabled=!busy,onClick={act { Api.send<Category,Category>(if(edit)"/admin/categories/$id" else "/admin/categories",Category(id,name),if(edit)HttpMethod.Put else HttpMethod.Post);State.categories=Api.request("/categories");id="";name="";edit=false }}) { Text(if(edit)"Сохранить" else "Добавить") };if(edit)AppTextButton(onClick={id="";name="";edit=false}) { Text("Отмена") } }
}
@JsFun("(callback) => { const i=document.createElement('input');i.type='file';i.accept='.json,application/json';i.onchange=async()=>{const f=i.files[0];if(!f)return;if(f.size>8000000){callback('');return;}callback(await f.text());};i.click(); }")
external fun chooseJson(callback:(String)->Unit)
@Composable fun AdminImport(busy:Boolean,act:(suspend ()->Unit)->Unit) {
    var json by remember { mutableStateOf("") };var result by remember { mutableStateOf<ImportResult?>(null) }
    Text("Импорт исходного каталога DNS. Записи сопоставляются по id. Новые товары получают остаток 0; остатки и состояние существующих товаров сохраняются. Цены и характеристики обновляются из файла.")
    AppOutlinedButton(onClick={chooseJson { text -> if(text.isBlank())State.notice="Файл пуст или превышает 8 МБ" else { json=text;result=null } }}) { Text("Выбрать JSON-файл") }
    Text(if(json.isBlank())"Файл не выбран" else "Готово к импорту: ${json.length} символов")
    AppButton(enabled=!busy && json.isNotBlank(),onClick={act { result=Api.request("/admin/import",HttpMethod.Post,json);json="" }}) { Text("Импортировать") }
    result?.let { Text("Добавлено ${it.inserted}, обновлено ${it.updated}");it.warnings.forEach { warning -> Text(warning) } }
}

@Composable fun AdminAudit(busy:Boolean,act:(suspend ()->Unit)->Unit) {
    var events by remember { mutableStateOf<List<AuditEvent>>(emptyList()) }
    var page by remember { mutableIntStateOf(1) }
    suspend fun load() { events=Api.request("/admin/audit?page=$page") }
    LaunchedEffect(page) { act { load() } }
    AppOutlinedButton(enabled=!busy,onClick={act { load() }}) { Text("Обновить журнал") }
    Text("Входы, отказы, ограничения попыток, обновление и отзыв сессий, удаление аккаунтов и действия администраторов.")
    events.forEach { event->OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp)) {
        Text(event.action,style=MaterialTheme.typography.titleMedium)
        Text("${event.createdAt} · пользователь ${event.actorId?.toString()?:"—"}")
        Text(event.target)
    } } }
    Pagination(page,busy=busy,hasNext=events.size==100) { page=it }
}

@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package techbuild

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import io.ktor.http.*
import kotlinx.coroutines.delay

@Composable fun ConfiguratorPage(busy:Boolean,act:(suspend ()->Unit)->Unit) {
    val order=listOf("cpu","motherboard","ram","gpu","storage","cooler","case","psu")
    var slot by remember { mutableStateOf<String?>(null) }
    var search by remember { mutableStateOf("") }
    var choicePage by remember { mutableIntStateOf(1) }
    var options by remember { mutableStateOf<ComponentPage?>(null) }
    var onlyStock by remember { mutableStateOf(false) }
    var compatibleOnly by remember { mutableStateOf(true) }
    var includeUnknown by remember { mutableStateOf(false) }
    val ids=State.selected.map { it.id }
    LaunchedEffect(ids) {
        State.check=null
        delay(200)
        try {
            val result:Validation=Api.send("/configurator/check",CheckInput(ids))
            if(State.selected.map { it.id }==ids) State.check=result
        } catch(e:Exception) { State.notice="Проверка не выполнена: ${e.message}" }
    }
    LaunchedEffect(slot,choicePage,search,onlyStock,compatibleOnly,includeUnknown,ids) {
        val category=slot
        if(category!=null) {
            options=null
            delay(200)
            val query=ComponentQuery(category,ids,search,choicePage,inStock=onlyStock,compatibleOnly=compatibleOnly,includeUnknown=includeUnknown)
            act {
                val response:ComponentPage=Api.send("/configurator/options",query)
                if(slot==category && choicePage==query.page && search==query.search && State.selected.map { it.id }==query.selectedIds && onlyStock==query.inStock && compatibleOnly==query.compatibleOnly && includeUnknown==query.includeUnknown) options=response
            }
        }
    }
    fun open(key:String) { options=null;slot=key;search="";choicePage=1 }
    Title("Соберите свой компьютер","Процессор → плата → память: каждый следующий список учитывает выбранные детали")
    Input("Название сборки",State.buildName,{State.buildName=it})
    if(State.check?.errors?.isNotEmpty()==true) Surface(color=MaterialTheme.colorScheme.errorContainer,shape=MaterialTheme.shapes.medium) {
        Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            ActionLabel("В сборке есть конфликты", "warning")
            Text("Замените подсвеченные компоненты. Подробности — в итогах сборки.")
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val wide=maxWidth>=840.dp
        @Composable fun components(mod:Modifier) {
            Column(mod,verticalArrangement=Arrangement.spacedBy(10.dp)) {
                order.forEachIndexed { index,key ->
                    val p=State.selected.firstOrNull { it.category==key }
                    val conflict=key in (State.check?.conflictCategories?:emptyList())
                    Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=if(conflict)MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainer)) {
                        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                                AppIcon(if(conflict) "warning" else key)
                                Text("${index+1}. ${slotNames.getValue(key)}",style=MaterialTheme.typography.titleMedium)
                            }
                            Text(p?.name?:"Не выбран")
                            if(p!=null) Text(priceLabel(p.price))
                            if(conflict) Text("Несовместимый компонент — нужна замена",color=MaterialTheme.colorScheme.onErrorContainer)
                            FlowRow {
                                AppTextButton(onClick={open(key)}) { ActionLabel(if(p==null) "Выбрать" else "Заменить","add") }
                                if(p!=null) AppTextButton(onClick={State.selected=State.selected.filter { it.id!=p.id };State.check=null}) { ActionLabel("Убрать","close") }
                            }
                        }
                    }
                }
            }
        }
        @Composable fun summary(mod:Modifier) {
            Card(mod) { Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Text("Ваша конфигурация",style=MaterialTheme.typography.titleLarge)
                Text("Выбрано ${State.selected.size} из 8 компонентов")
                LinearProgressIndicator(progress={State.selected.size/8f},modifier=Modifier.fillMaxWidth())
                CheckView(State.check)
                Text("Незавершённый подбор можно сохранить и продолжить позже.")
                AppButton(enabled=!busy && State.selected.isNotEmpty(),onClick={if(State.user==null)State.page="Профиль" else act {
                    val b:Build=Api.send(if(State.buildId==null)"/builds" else "/builds/${State.buildId}",BuildInput(State.buildName,ids),if(State.buildId==null)HttpMethod.Post else HttpMethod.Put)
                    State.buildId=b.id;State.notice="Сборка сохранена"
                }}) { Text("Сохранить сборку") }
                AppOutlinedButton(enabled=!busy && State.selected.isNotEmpty() && State.selected.all { it.price>0 } && State.check?.errors?.isEmpty()==true,onClick={if(State.user==null)State.page="Профиль" else act {
                    Api.send<CheckInput,List<CartItem>>("/cart/build",CheckInput(ids));State.page="Корзина и заказы"
                }}) { ActionLabel("В корзину","cart") }
                if(State.buildId!=null) AppOutlinedButton(onClick={act { if(Api.refreshSession())downloadPdf("/api/builds/${State.buildId}/pdf",Api.token) }}) { Text("Скачать PDF") }
                Confirm("Начать новую сборку") { State.openBuild(emptyList(),"Мой компьютер") }
            } }
        }
        if(wide) Row(horizontalArrangement=Arrangement.spacedBy(20.dp)) { components(Modifier.weight(1f));summary(Modifier.width(340.dp)) }
        else Column(verticalArrangement=Arrangement.spacedBy(16.dp)) { components(Modifier.fillMaxWidth());summary(Modifier.fillMaxWidth()) }
    }
    if(slot!=null) AlertDialog(onDismissRequest={slot=null},title={Text(slotNames[slot]?:"Компонент")},text={
        Column(Modifier.heightIn(max=560.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Text("Подбор по уже выбранным компонентам")
            Input("Поиск",search,{search=it;choicePage=1})
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                AppFilterChip(selected=compatibleOnly,onClick={compatibleOnly=!compatibleOnly;choicePage=1},label={Text("Только совместимые")})
                if(compatibleOnly) AppFilterChip(selected=includeUnknown,onClick={includeUnknown=!includeUnknown;choicePage=1},label={Text("С неполными данными")})
                AppFilterChip(selected=onlyStock,onClick={onlyStock=!onlyStock;choicePage=1},label={Text("В наличии")})
            }
            if(options==null) Text("Проверяем совместимость…")
            options?.let { r ->
                Text("Доступно вариантов: ${r.total}")
                if(r.hiddenConflicts>0) Text("Скрыто несовместимых: ${r.hiddenConflicts}")
                if(r.hiddenUnknown>0) Text("Ещё ${r.hiddenUnknown} вариантов требуют уточнения характеристик. Их можно открыть переключателем «С неполными данными».")
                if(r.items.isEmpty()) Text("Подтверждённых вариантов нет. Измените фильтры или предыдущий компонент.")
                r.items.forEach { option ->
                    val p=option.product
                    OutlinedCard(modifier=Modifier.fillMaxWidth(),onClick={
                        State.selected=State.selected.filter { it.category!=p.category }+p;State.check=null
                        val next=order.drop(order.indexOf(p.category)+1).firstOrNull { key -> State.selected.none { it.category==key } }
                        if(next==null)slot=null else open(next)
                    }) {
                        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                            Text(p.name);Text("${priceLabel(p.price)} · остаток ${p.stock}")
                            when {
                                option.errors.isNotEmpty() -> { Text("Несовместимо",color=MaterialTheme.colorScheme.error);option.errors.forEach { Text(it,color=MaterialTheme.colorScheme.error) } }
                                option.warnings.isNotEmpty() -> { Text("Совместимость требует проверки",color=MaterialTheme.colorScheme.tertiary);option.warnings.forEach { Text(it,style=MaterialTheme.typography.bodySmall) } }
                                else -> Text("Конфликтов с выбранными деталями нет",color=MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
                Pagination(r.page,r.pages,busy) { choicePage=it }
            }
        }
    },confirmButton={AppTextButton(onClick={slot=null}) { ActionLabel("Закрыть","close") }})
}
@Composable fun BuildsPage(busy:Boolean,act:(suspend ()->Unit)->Unit) {
    if(NeedLogin()) return
    var builds by remember { mutableStateOf<List<Build>>(emptyList()) }; var compared by remember { mutableStateOf<Set<Long>>(emptySet()) }
    suspend fun load() { builds=Api.request("/builds") }
    LaunchedEffect(Unit) { act { load() } }
    Title("Мои сборки","Выберите до трёх сборок для сравнения")
    AppOutlinedButton(enabled=!busy,onClick={act { load() }}) { ActionLabel("Обновить","refresh") }
    if(builds.isEmpty()) Text("Пока нет сохранённых сборок")
    builds.forEach { b -> Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text(b.name,style=MaterialTheme.typography.titleLarge); CheckView(b.validation)
        FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            AppFilterChip(selected=b.id in compared,onClick={compared=if(b.id in compared)compared-b.id else if(compared.size<3)compared+b.id else compared},label={Text("Сравнить")})
            AppTextButton(onClick={State.openBuild(b.products,b.name,b.id)}) { Text("Открыть") }; AppTextButton(onClick={act { if(Api.refreshSession())downloadPdf("/api/builds/${b.id}/pdf",Api.token) }}) { Text("PDF") }
            Confirm("Удалить сборку") { act { Api.request<Health>("/builds/${b.id}",HttpMethod.Delete);load();compared=compared-b.id } }
        }
    } } }
    if(compared.size>=2) { Text("Сравнение",style=MaterialTheme.typography.headlineSmall); val chosen=builds.filter { it.id in compared }; coreSlots.forEach { slot -> Text(slotNames.getValue(slot),style=MaterialTheme.typography.titleMedium); chosen.forEach { b -> Text("${b.name}: ${b.products.firstOrNull { it.category==slot }?.name?:"—"}") } }; chosen.forEach { Text("${it.name}: ${money(it.validation.total)} · ${it.validation.watts?:"?"} Вт") } }
}
@Composable fun TemplatesPage(busy:Boolean,act:(suspend ()->Unit)->Unit) {
    var items by remember { mutableStateOf<List<Template>>(emptyList()) }; var purpose by remember { mutableStateOf("") }
    suspend fun load() { items=Api.request("/templates") }; LaunchedEffect(Unit) { act { load() } }
    Title("Готовые сборки","Опубликованные конфигурации, проверенные по характеристикам каталога")
    var budget by remember { mutableStateOf("100000") }; var recommendation by remember { mutableStateOf<RecommendationResult?>(null) }
    Input("Бюджет автоматического подбора, ₽",budget,{budget=it})
    AppButton(enabled=!busy,onClick={act { val b=budget.replace(',','.').toDouble();require(b.isFinite() && b>0) { "Введите бюджет" };recommendation=Api.send("/recommendations",RecommendationInput(kotlin.math.round(b*100).toLong(),purpose.ifBlank { "gaming" })) }}) { Text("Подобрать по бюджету") }
    recommendation?.let { r -> Text(r.message); if(r.products.isNotEmpty()) { CheckView(r.validation);AppOutlinedButton(onClick={State.openBuild(r.products,"Подбор под задачу")}) { Text("Открыть подобранную сборку") } } }
    Select("Назначение",purpose,listOf("" to "Все","gaming" to "Игры","work" to "Работа","editing" to "Монтаж","server" to "Сервер")) { purpose=it }
    AppOutlinedButton(enabled=!busy,onClick={act { load() }}) { ActionLabel("Обновить","refresh") }
    if(items.isEmpty()) Text("Опубликованных сборок пока нет. Администратор может составить и опубликовать их после заполнения характеристик.")
    items.filter { purpose.isBlank()||it.purpose==purpose }.forEach { t -> Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) { Text(t.name,style=MaterialTheme.typography.titleLarge);Text(t.description);t.products.forEach { Text("${slotNames[it.category]?:it.category}: ${it.name}") }; CheckView(t.validation);AppButton(onClick={State.openBuild(t.products,t.name)}) { Text("Открыть в конфигураторе") } } } }
}

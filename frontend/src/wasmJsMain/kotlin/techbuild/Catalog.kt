@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package techbuild

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.ktor.http.*
import kotlinx.serialization.json.*

@Composable fun CatalogPage(busy:Boolean,act:(suspend ()->Unit)->Unit) {
    var search by remember { mutableStateOf("") }; var category by remember { mutableStateOf("") }; var brand by remember { mutableStateOf("") }; var spec by remember { mutableStateOf("") }
    var min by remember { mutableStateOf("") }; var max by remember { mutableStateOf("") }; var stock by remember { mutableStateOf(false) }; var sort by remember { mutableStateOf("name") }
    var page by remember { mutableIntStateOf(1) }; var result by remember { mutableStateOf<ProductPage?>(null) }; var details by remember { mutableStateOf<Product?>(null) }
    suspend fun load() {
        val params=mapOf("search" to search,"category" to category,"brand" to brand,"spec" to spec,"min" to (min.toDoubleOrNull()?.times(100)?.toLong()?.toString()?:""),"max" to (max.toDoubleOrNull()?.times(100)?.toLong()?.toString()?:""),"stock" to stock.toString(),"sort" to sort,"page" to page.toString())
        result=Api.request("/products?"+params.entries.joinToString("&") { "${it.key}=${it.value.encodeURLParameter()}" })
    }
    LaunchedEffect(page) { act { load() } }
    Title("Комплектующие", "Найдите детали для вашего следующего компьютера")
    var filters by remember { mutableStateOf(false) }
    Input("Название или бренд",search,{search=it})
    FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Select("Категория",category,listOf("" to "Все")+State.categories.map { it.id to it.name }) { category=it }
        Select("Сортировка",sort,listOf("name" to "Название","price_asc" to "Дешевле","price_desc" to "Дороже")) { sort=it }
        AppFilterChip(selected=stock,onClick={stock=!stock},label={Text("В наличии")})
    }
    AppTextButton(onClick={filters=!filters}) { Text(if(filters) "Скрыть фильтры" else "Ещё фильтры: цена, бренд, характеристики") }
    if(filters) FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) { Input("Бренд",brand,{brand=it},Modifier.widthIn(max=250.dp)); Input("От, ₽",min,{min=it},Modifier.widthIn(max=150.dp)); Input("До, ₽",max,{max=it},Modifier.widthIn(max=150.dp)); Input("Характеристика: DDR5, AM5…",spec,{spec=it},Modifier.widthIn(max=300.dp)) }
    AppButton(enabled=!busy,onClick={page=1;act { load() }}) { ActionLabel("Найти","search") }
    result?.let { r -> Text("Найдено: ${r.total}"); if(r.items.isEmpty()) Text("Товаров по этим условиям нет. Измените фильтры.")
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns=when { maxWidth>=1180.dp -> 4; maxWidth>=870.dp -> 3; maxWidth>=560.dp -> 2; else -> 1 }
            Column(verticalArrangement=Arrangement.spacedBy(16.dp)) { r.items.chunked(columns).forEach { products ->
                Row(horizontalArrangement=Arrangement.spacedBy(16.dp)) { products.forEach { p ->
            Card(Modifier.weight(1f)) { Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                Surface(Modifier.fillMaxWidth().height(160.dp),color=Color.White,shape=MaterialTheme.shapes.medium) {
                    if(p.image.isNotBlank()) AsyncImage(model=p.image,contentDescription=p.name,modifier=Modifier.fillMaxSize().padding(12.dp))
                    else Box(contentAlignment=Alignment.Center) { Text(slotNames[p.category]?:"Комплектующие",color=Color(0xFF315D50)) }
                }
                Text(p.brand.ifBlank { slotNames[p.category]?:"Комплектующие" },style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.primary)
                Text(p.name,style=MaterialTheme.typography.titleMedium,minLines=3,maxLines=3,overflow=TextOverflow.Ellipsis)
                Text(priceLabel(p.price),style=MaterialTheme.typography.titleLarge)
                Text(if(p.stock>0) "В наличии · ${p.stock} шт." else "Нет в наличии",color=MaterialTheme.colorScheme.onSurfaceVariant)
                AppTextButton(onClick={details=p}) { Text("Характеристики") }
                AppOutlinedButton(modifier=Modifier.fillMaxWidth(),enabled=p.category in coreSlots,onClick={State.selected=State.selected.filter { it.category!=p.category }+p;State.buildId=null;State.page="Конфигуратор"}) { Text("В конфигуратор") }
                AppButton(modifier=Modifier.fillMaxWidth(),enabled=!busy && p.stock>0 && p.price>0,onClick={if(State.user==null) { State.page="Профиль";State.notice="Для покупки войдите в аккаунт" } else act { val current:List<CartItem> = Api.request("/cart"); Api.send<CartChange,List<CartItem>>("/cart",CartChange(p.id,(current.firstOrNull { it.product.id==p.id }?.quantity?:0)+1),HttpMethod.Put);State.notice="Товар добавлен в корзину" }}) { ActionLabel("В корзину","cart") }
            } }
        }
                repeat(columns-products.size) { Spacer(Modifier.weight(1f)) }
                }
            } }
        }
        Pagination(page,r.pages,busy=busy) { page=it }
    }
    details?.let { p -> AlertDialog(onDismissRequest={details=null},title={Text(p.name)},text={Column(Modifier.heightIn(max=420.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) { if(p.description.isNotBlank()) Text(p.description); ProductSpecsView(p) }},confirmButton={AppTextButton(onClick={details=null}) { ActionLabel("Закрыть","close") }}) }
}

@Composable fun ProductSpecsView(product:Product) {
    var showOriginal by remember { mutableStateOf(false) }
    val known=productSpecFields(product.category).filter { product.specs[it.key]!=null }
    if(known.isNotEmpty()) {
        Text("Основные характеристики",style=MaterialTheme.typography.titleMedium)
        known.forEach { field ->
            Column(Modifier.fillMaxWidth().padding(vertical=4.dp)) {
                Text(field.label,style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                Text(specInput(product.specs[field.key]))
            }
        }
    }
    val original=product.specs["original"] as? JsonObject
    if(!original.isNullOrEmpty()) {
        AppTextButton(onClick={showOriginal=!showOriginal}) { Text("Исходные характеристики (${original.size})") }
        if(showOriginal) original.forEach { (key,value) ->
            Text(key,style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
            Text(specInput(value))
        }
    } else if(known.isEmpty()) Text("Характеристики пока не заполнены")
}

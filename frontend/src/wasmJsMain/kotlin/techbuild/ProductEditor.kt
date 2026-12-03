@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package techbuild

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.serialization.json.*

@Composable fun ProductEditor(product:Product,busy:Boolean,onClose:()->Unit,saveError:String="",onSave:(Product)->Unit) {
    var name by remember { mutableStateOf(product.name) }
    var category by remember { mutableStateOf(product.category) }
    var brand by remember { mutableStateOf(product.brand) }
    var description by remember { mutableStateOf(product.description) }
    var price by remember { mutableStateOf(if(product.price>0)(product.price/100.0).toString() else "") }
    var stock by remember { mutableStateOf(product.stock.toString()) }
    var image by remember { mutableStateOf(product.image) }
    var active by remember { mutableStateOf(product.active) }
    var sourceId by remember { mutableStateOf(product.sourceId) }
    var sourceUrl by remember { mutableStateOf((product.specs["source_url"] as? JsonPrimitive)?.content.orEmpty()) }
    var baseSpecs by remember { mutableStateOf(product.specs) }
    var values by remember { mutableStateOf<Map<String,String>>(product.specs.mapValues { specInput(it.value) }) }
    var original by remember { mutableStateOf<Map<String,String>>((product.specs["original"] as? JsonObject)?.mapValues { specInput(it.value) }?:emptyMap()) }
    var paste by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<DnsPasteResult?>(null) }
    var error by remember { mutableStateOf("") }
    var attempted by remember { mutableStateOf(false) }
    var showOriginal by remember { mutableStateOf(false) }
    var imported by remember { mutableStateOf(false) }
    val fields=productSpecFields(category)
    val issues=specFormIssues(category,values)
    fun changeCategory(value:String) {
        if(value!=category) {
            category=value;values=emptyMap();baseSpecs=JsonObject(emptyMap());original=emptyMap();sourceId=null;sourceUrl="";preview=null;imported=false
        }
    }
    fun applyPaste(result:DnsPasteResult) {
        val target=result.category?:category
        val newModel=result.name?.let { name.trim().isNotEmpty() && !name.trim().equals(it.trim(),ignoreCase=true) }?:false
        if(target!=category || newModel) {
            values=emptyMap();baseSpecs=JsonObject(emptyMap());original=emptyMap();sourceId=null;sourceUrl=""
        }
        category=target
        result.name?.let { name=it }
        result.brand?.let { brand=it }
        values=values+result.specs.filterKeys { it!="original" }.mapValues { specInput(it.value) }
        original=original+result.attributes
        baseSpecs=JsonObject(baseSpecs.filterKeys { it !in setOf("spec_sources","spec_data_revision","source_updated","power_basis") })
        preview=null;paste="";error="";imported=true
    }
    fun save() {
        attempted=true;error=""
        try {
            require(name.trim().isNotEmpty()) { "Введите название товара" }
            require(category.isNotBlank()) { "Выберите категорию" }
            val amount=if(price.isBlank() && !active) 0.0 else price.replace(Regex("[\\s\u00A0\u202F]"),"").removeSuffix("₽").removeSuffix("руб.").replace(',','.').toDoubleOrNull()
            require(amount!=null && amount.isFinite() && amount>=0 && amount<=100_000_000) { "Введите корректную цену в рублях" }
            if(active) require(amount>0) { "Для продажи укажите цену больше нуля" }
            val quantity=stock.trim().toIntOrNull()
            require(quantity!=null && quantity in 0..1_000_000) { "Остаток — целое число от 0 до 1 000 000" }
            if(active) require(issues.isEmpty()) { issues.joinToString("\n") }
            require(image.isBlank() || image.trim().startsWith("https://")) { "Ссылка на изображение должна начинаться с https://" }
            require(sourceUrl.isBlank() || sourceUrl.trim().startsWith("https://")) { "Ссылка на источник должна начинаться с https://" }
            val allFields=coreSlots.flatMap(::productSpecFields).map { it.key }.toSet()
            val next=baseSpecs.filterKeys { it !in allFields && it!="original" }.toMutableMap()
            for(field in fields) readSpecValue(field,values[field.key].orEmpty())?.let { next[field.key]=it }
            next["original"]=JsonObject(original.mapValues { JsonPrimitive(it.value) })
            if(sourceUrl.isNotBlank()) next["source_url"]=JsonPrimitive(sourceUrl.trim()) else next.remove("source_url")
            onSave(product.copy(name=name.trim(),category=category,brand=brand.trim(),description=description,
                price=kotlin.math.round(amount*100).toLong(),stock=quantity,image=image.trim(),active=active,
                specs=JsonObject(next),sourceId=sourceId))
        } catch(e:IllegalArgumentException) { error=e.message?:"Проверьте поля" }
    }
    Dialog(onDismissRequest={if(!busy)onClose()},properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.padding(12.dp).widthIn(max=1080.dp).fillMaxWidth().fillMaxHeight(0.94f),shape=MaterialTheme.shapes.extraLarge) {
            Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text(if(product.id==0L) "Новый товар" else "Редактирование товара",Modifier.weight(1f),style=MaterialTheme.typography.headlineSmall)
                    IconButton(enabled=!busy,onClick=onClose) { AppIcon("close","Закрыть редактор") }
                }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                    val wide=maxWidth>=780.dp
                    @Composable fun basics(mod:Modifier) {
                        Column(mod,verticalArrangement=Arrangement.spacedBy(12.dp)) {
                            Text("Карточка товара",style=MaterialTheme.typography.titleLarge)
                            Input("Название *",name,{name=it})
                            Select("Категория",category,State.categories.map { it.id to it.name },::changeCategory)
                            Input("Бренд",brand,{brand=it})
                            Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                                Input("Цена, ₽ *",price,{price=it},Modifier.weight(1f))
                                Input("Остаток, шт. *",stock,{stock=it},Modifier.weight(1f))
                            }
                            Input("Описание",description,{description=it},lines=3)
                            Input("Ссылка на фото (https://)",image,{image=it})
                            Input("Ссылка на страницу DNS (необязательно)",sourceUrl,{sourceUrl=it})
                            AppFilterChip(active,{active=!active},label={Text(if(active) "В продаже" else "Черновик / архив")})
                            Text("Можно сохранить черновик с неполными характеристиками. Для продажи заполните обязательные поля.",style=MaterialTheme.typography.bodySmall)
                            Text("Характеристики для конфигуратора",style=MaterialTheme.typography.titleMedium)
                            if(fields.isEmpty()) Text("Для этой категории нет обязательных проверок конфигуратора.")
                            fields.forEach { field ->
                                val missing=specFieldRequired(category,field,values) && values[field.key].isNullOrBlank()
                                OutlinedTextField(value=values[field.key].orEmpty(),onValueChange={values=values+(field.key to it);if(field.key=="power_w") baseSpecs=JsonObject(baseSpecs.filterKeys { key -> key!="power_basis" })},
                                    label={Text(field.label+if(specFieldRequired(category,field,values)) " *" else "")},
                                    placeholder={if(field.hint.isNotBlank())Text(field.hint)},
                                    supportingText={if(field.kind==SpecKind.LIST)Text("Несколько значений — через запятую")},
                                    isError=missing && (attempted||imported),singleLine=true,modifier=Modifier.fillMaxWidth())
                            }
                            if(original.isNotEmpty()) {
                                AppTextButton(onClick={showOriginal=!showOriginal}) { Text("Исходные характеристики: ${original.size}") }
                                if(showOriginal) original.forEach { (key,value) ->
                                    Text(key,style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(value,style=MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                    @Composable fun clipboard(mod:Modifier) {
                        Column(mod,verticalArrangement=Arrangement.spacedBy(12.dp)) {
                            Text("Вставить с DNS",style=MaterialTheme.typography.titleLarge)
                            Text("Скопируйте таблицу характеристик вместе с названиями полей. Подойдут обычный текст, Markdown и строки из таблицы. Цена и остаток задаются отдельно.")
                            OutlinedTextField(value=paste,onValueChange={paste=it;preview=null},label={Text("Характеристики товара")},
                                placeholder={Text("Тип\nблок питания\nМодель\nAeroCool KCAS PLUS 600W\nМощность (номинал)\n600 Вт")},
                                minLines=8,maxLines=16,modifier=Modifier.fillMaxWidth())
                            AppButton(enabled=paste.isNotBlank() && !busy,onClick={
                                try { preview=parseDnsPaste(paste,category);error="" } catch(e:IllegalArgumentException) { error=e.message.orEmpty() }
                            }) { ActionLabel("Распознать данные","search") }
                            preview?.let { parsed ->
                                Card(Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                                        Text("Проверьте перед применением",style=MaterialTheme.typography.titleMedium)
                                        Text("${State.categories.firstOrNull { it.id==parsed.category }?.name?:"Категория не определена"}\n${parsed.name?:"Модель не определена"}")
                                        parsed.brand?.let { Text("Бренд: $it") }
                                        val recognized=productSpecFields(parsed.category?:category).filter { parsed.specs[it.key]!=null }
                                        recognized.forEach { field -> Text("${field.label}: ${specInput(parsed.specs[field.key])}") }
                                        Text("Всего скопировано характеристик: ${parsed.attributes.size}. Для конфигуратора распознано: ${recognized.size}.")
                                        parsed.warnings.forEach { Text(it,color=MaterialTheme.colorScheme.tertiary) }
                                        if(product.id!=0L) Text("При смене модели прежние характеристики будут заменены. Цена и остаток сохранятся.",style=MaterialTheme.typography.bodySmall)
                                        AppButton(enabled=parsed.attributes.isNotEmpty() && !busy,onClick={applyPaste(parsed)}) { ActionLabel("Применить к форме","check") }
                                    }
                                }
                            }
                            if(imported) Text("Данные перенесены в форму. Проверьте цену, остаток и поля со звёздочкой.",color=MaterialTheme.colorScheme.primary)
                        }
                    }
                    if(wide) Row(horizontalArrangement=Arrangement.spacedBy(24.dp)) { basics(Modifier.weight(1f));clipboard(Modifier.weight(1f)) }
                    else Column(verticalArrangement=Arrangement.spacedBy(24.dp)) { clipboard(Modifier.fillMaxWidth());basics(Modifier.fillMaxWidth()) }
                }
                if(error.isNotBlank() || saveError.isNotBlank()) Surface(color=MaterialTheme.colorScheme.errorContainer,shape=MaterialTheme.shapes.medium) {
                    Text(error.ifBlank { saveError },Modifier.fillMaxWidth().heightIn(max=120.dp).verticalScroll(rememberScrollState()).padding(12.dp),color=MaterialTheme.colorScheme.onErrorContainer)
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End,verticalAlignment=Alignment.CenterVertically) {
                    AppTextButton(enabled=!busy,onClick=onClose) { Text("Отмена") }
                    Spacer(Modifier.width(12.dp))
                    AppButton(enabled=!busy,onClick=::save) { Text(if(active) "Сохранить товар" else "Сохранить черновик") }
                }
            }
        }
    }
}

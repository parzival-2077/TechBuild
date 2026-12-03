package techbuild

import kotlinx.serialization.json.*

data class DnsPasteResult(
    val category:String?, val name:String?, val brand:String?, val specs:JsonObject,
    val attributes:Map<String,String>, val warnings:List<String>
)
private val dnsSections=setOf("Заводские данные","Общие параметры","Внешний вид","Кабели и разъемы","Электрические параметры","Система охлаждения","Сертификация","Дополнительная информация","Габариты и вес","Габариты и вес в упаковке","Процессор и чипсет","Память","Слоты расширения","Контроллеры накопителей","Порты на задней панели","Разъемы на плате","Питание и охлаждение","Совместимость","Форм-фактор и размеры","Форм-фактор и габариты","Основные характеристики","Технические характеристики","Обслуживание","Охлаждение")
private val dnsKeys=setOf(
    "Тип","Модель","Бренд","Производитель","Код производителя","Мощность (номинал)","Мощность","Форм-фактор","Цвет",
    "Гарантия продавца / производителя","Срок эксплуатации","Страна-производитель","Отстегивающиеся кабели","Оплетка проводов","Цвета проводов","Тип подсветки",
    "Основной разъем питания","Разъемы для питания процессора (CPU)","Разъемы для питания видеокарты (PCI-E)","Количество разъемов 15-pin SATA","Количество разъемов 4-pin Molex","Разъем 4 pin Floppy",
    "Длина основного кабеля питания","Длина кабеля питания процессора","Длина кабеля питания PCI-E","Длина кабеля питания SATA","Длина кабеля питания Molex",
    "Мощность по линии 12 В","Ток по линии +12 В","Ток по линии +3.3 В","Ток по линии +5 В","Ток дежурного источника (+5 В Standby)","Ток по линии -12 В","Диапазон входного напряжения сети",
    "Система охлаждения","Размеры вентиляторов","Регулировка оборотов","Переключатель режима работы вентилятора (Hybrid mode)","Сертификат 80 PLUS","Корректор коэффициента мощности (PFC)","Соответствие стандартам","Технологии защиты","Сетевой кабель в комплекте","Комплектация",
    "Длина","Ширина","Высота","Вес","Сокет","Поддерживаемые сокеты","Совместимые сокеты","Ядро","Кодовое название","Тип поддерживаемой памяти","Тип памяти","Чипсет AMD","Чипсет Intel","Чипсет",
    "Совместимые ядра процессоров AMD","Совместимые ядра процессоров Intel","Максимальное тепловыделение","Тепловыделение (TDP)","Базовое тепловыделение","Потребляемая мощность","Длина видеокарты","Рекомендуемый блок питания",
    "Суммарный объем памяти всего комплекта","Объем памяти","Количество модулей в комплекте","Тактовая частота","Частота","Максимальный объем памяти","Количество слотов памяти","Количество разъемов M.2","Количество портов SATA",
    "Разъемы M.2 (M), PCIe линии процессора","Разъемы M.2 (M), PCIe линии чипсета","Физический интерфейс","Интерфейс","Максимальная длина устанавливаемой видеокарты","Максимальная высота процессорного кулера","Форм-фактор совместимых плат","Форм-фактор совместимых блоков питания","Максимальная длина блока питания","Высота кулера","Рассеиваемая мощность","Максимальная рассеиваемая мощность"
)
private fun cleanDnsLine(line:String):String = line
    .replace("&nbsp;"," ").replace("&#160;"," ").replace("&#xA0;"," ").replace("&#x20;"," ")
    .replace('\u00A0',' ').replace('\u202F',' ').replace("\u200B","").replace("\uFEFF","")
    .trim().removePrefix("- ").removePrefix("• ").removePrefix("* ")
    .replace("**","").replace("__","").replace("`","")
    .replace(Regex("^#{1,6}\\s+"),"").replace(Regex("\\s+")," ").trim()
private fun detectDnsCategory(type:String):String? {
    val value=type.lowercase()
    return when {
        "блок питания" in value -> "psu"
        "материнск" in value -> "motherboard"
        "видеокарт" in value -> "gpu"
        "оперативн" in value || "модуль памяти" in value -> "ram"
        "корпус" in value -> "case"
        "кулер" in value || "охлажден" in value -> "cooler"
        "процессор" in value -> "cpu"
        "накопител" in value || "жесткий диск" in value -> "storage"
        else -> null
    }
}
fun parseDnsPaste(input:String,categoryHint:String=""):DnsPasteResult {
    require(input.isNotBlank()) { "Вставьте характеристики товара" }
    require(input.length<=60000) { "Не более 60 000 символов за один раз" }
    val lines=input.lines().map { raw -> raw to cleanDnsLine(raw) }.filter { it.second.isNotBlank() }
    val attrs=linkedMapOf<String,String>();val warnings=mutableListOf<String>()
    fun add(key:String,value:String) {
        if(key.isBlank() || value.isBlank()) return
        val previous=attrs[key]
        if(previous!=null && previous!=value) warnings+="Повторяется поле «$key»: оставлено последнее значение"
        attrs[key]=value
    }
    var index=0
    while(index<lines.size) {
        val (raw,line)=lines[index]
        val next=lines.getOrNull(index+1)?.second
        val markedHeading=raw.trim().startsWith("#") || (raw.trim().startsWith("**") && raw.trim().endsWith("**"))
        if(line in dnsSections && (markedHeading || next==null || next in dnsKeys || next in dnsSections)) { index++;continue }
        // Browser clipboard tables use tabs; plain text and Markdown commonly use key/value on separate lines.
        val columns=raw.split('\t').map(::cleanDnsLine).filter(String::isNotBlank)
        if(columns.size>=2) { add(columns.first(),columns.drop(1).joinToString(" "));index++;continue }
        val colon=line.indexOf(':')
        if(colon>0 && line.substring(0,colon).trim() in dnsKeys && line.substring(colon+1).isNotBlank()) {
            add(line.substring(0,colon).trim(),line.substring(colon+1).trim());index++;continue
        }
        if(next!=null && next !in dnsKeys && next !in dnsSections && !lines[index+1].first.trim().startsWith("#")) {
            add(line,next);index+=2
        } else {
            if(line in dnsKeys) warnings+="Нет значения у поля «$line»"
            index++
        }
    }
    val category=detectDnsCategory(attrs["Тип"].orEmpty()) ?: categoryHint.takeIf { it in coreSlots }
    val name=attrs["Модель"]?.takeIf(String::isNotBlank)
    val brands=listOf("AeroCool","DeepCool","be quiet!","Cooler Master","Thermalright","ZALMAN","MSI","ASUS","GIGABYTE","ASRock","Palit","Kingston","ADATA","Corsair","Seasonic","FSP","AMD","Intel","Samsung","Cougar","MONTECH","ARDOR GAMING")
    val brand=attrs["Бренд"]?:attrs["Производитель"]?:brands.firstOrNull { name?.startsWith(it,ignoreCase=true)==true }
    val specs=normalizedAttributes(category.orEmpty(),attrs)
    if(attrs.isEmpty()) warnings+="Пары характеристика/значение не найдены. Копируйте таблицу характеристик, включая названия полей."
    if(name==null) warnings+="Модель не найдена: название можно ввести в форме"
    if(category==null) warnings+="Категория не определена: выберите её в форме"
    return DnsPasteResult(category,name,brand,specs,attrs,warnings.distinct())
}

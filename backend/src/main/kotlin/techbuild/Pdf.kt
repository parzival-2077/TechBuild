package techbuild

import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.font.PDType0Font
import java.io.ByteArrayOutputStream
import java.io.File

fun buildPdf(build:Build):ByteArray = PDDocument().use { doc ->
    val path=System.getenv("PDF_FONT")?:"/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
    require(File(path).isFile) { "Задайте PDF_FONT: путь к TTF-шрифту с кириллицей" }
    val font=PDType0Font.load(doc,File(path)); var y=0f; var stream:PDPageContentStream?=null
    fun page() { stream?.close(); val p=PDPage(PDRectangle.A4); doc.addPage(p); stream=PDPageContentStream(doc,p); y=790f }
    fun line(text:String,size:Float=11f) {
        val safe=buildString { text.forEach { c -> if(!c.isISOControl()) try { font.encode(c.toString()); append(c) } catch(_:IllegalArgumentException) { append('?') } } }
        var current=""
        fun flush() { if(y<50) page(); stream!!.beginText(); stream!!.setFont(font,size); stream!!.newLineAtOffset(42f,y); stream!!.showText(current); stream!!.endText(); y-=size+6; current="" }
        for(word in safe.split(' ')) {
            for(chunk in word.chunked(65)) {
                val candidate=if(current.isBlank()) chunk else "$current $chunk"
                if(font.getStringWidth(candidate)/1000*size>505 && current.isNotEmpty()) flush()
                current=if(current.isEmpty()) chunk else "$current $chunk"
            }
        }; flush()
    }
    page(); line("TechBuild / ${build.name}",18f); line("Состав сборки № ${build.id}"); line("")
    build.products.forEach { p -> line(slotNames[p.category]?:p.category,12f); line(p.name); line("Цена: ${money(p.price)}"); line("") }
    line("Итого: ${money(build.validation.total)}",15f)
    line("Расчётное потребление: ${build.validation.watts?.let { "$it Вт" }?:"недостаточно данных"}")
    line("Рекомендуемый БП: ${build.validation.recommendedWatts?.let { "$it Вт" }?:"недостаточно данных"}")
    line("Оценка по мощности CPU + GPU + 75 Вт; запас БП 25%. Физические измерения не выполнялись.")
    (build.validation.errors+build.validation.warnings).forEach { line(it) }
    stream?.close(); ByteArrayOutputStream().also { doc.save(it) }.toByteArray()
}

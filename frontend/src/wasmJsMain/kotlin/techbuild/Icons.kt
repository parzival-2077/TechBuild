package techbuild

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Drawn icons do not depend on Unicode glyph support in the browser font. */
@Composable fun AppIcon(kind:String,description:String?=null,modifier:Modifier=Modifier,color:Color=LocalContentColor.current) {
    Canvas(modifier.size(20.dp).then(if(description==null) Modifier else Modifier.semantics { contentDescription=description })) {
        scale(size.width/24f,size.height/24f,pivot=Offset.Zero) {
            fun line(x:Float,y:Float,a:Float,b:Float) = drawLine(color,Offset(x,y),Offset(a,b),strokeWidth=1.8f)
            fun rect(x:Float,y:Float,w:Float,h:Float) = drawRect(color,Offset(x,y),Size(w,h),style=Stroke(1.8f))
            when(kind) {
                "menu" -> { line(3f,6f,21f,6f);line(3f,12f,21f,12f);line(3f,18f,21f,18f) }
                "down" -> { line(6f,9f,12f,15f);line(12f,15f,18f,9f) }
                "back" -> { line(15f,5f,8f,12f);line(8f,12f,15f,19f) }
                "next" -> { line(9f,5f,16f,12f);line(16f,12f,9f,19f) }
                "close" -> { line(5f,5f,19f,19f);line(19f,5f,5f,19f) }
                "add", "remove" -> { line(5f,12f,19f,12f);if(kind=="add")line(12f,5f,12f,19f) }
                "check" -> { line(4f,12f,9f,17f);line(9f,17f,20f,6f) }
                "warning" -> { line(12f,3f,2f,21f);line(2f,21f,22f,21f);line(22f,21f,12f,3f);line(12f,9f,12f,14f);drawCircle(color,1f,Offset(12f,18f)) }
                "search" -> { drawCircle(color,7f,Offset(10f,10f),style=Stroke(1.8f));line(15f,15f,22f,22f) }
                "edit" -> { line(4f,17f,17f,4f);line(17f,4f,20f,7f);line(20f,7f,7f,20f);line(7f,20f,3f,21f);line(3f,21f,4f,17f) }
                "refresh" -> { drawArc(color,45f,300f,false,Offset(4f,4f),Size(16f,16f),style=Stroke(1.8f));line(20f,3f,20f,9f);line(20f,9f,14f,9f) }
                "cart" -> { line(2f,4f,5f,4f);line(5f,4f,8f,16f);line(8f,16f,19f,16f);line(7f,7f,22f,7f);line(22f,7f,19f,13f);line(19f,13f,8f,13f);drawCircle(color,1.6f,Offset(9f,21f));drawCircle(color,1.6f,Offset(18f,21f)) }
                "user" -> { drawCircle(color,4f,Offset(12f,7f),style=Stroke(1.8f));drawArc(color,180f,180f,false,Offset(4f,13f),Size(16f,14f),style=Stroke(1.8f)) }
                "catalog" -> { rect(3f,3f,7f,7f);rect(14f,3f,7f,7f);rect(3f,14f,7f,7f);rect(14f,14f,7f,7f) }
                "builds" -> { rect(4f,5f,16f,16f);line(8f,2f,16f,2f);line(8f,11f,16f,11f);line(8f,16f,16f,16f) }
                "settings" -> { drawCircle(color,8f,Offset(12f,12f),style=Stroke(1.8f));drawCircle(color,3f,Offset(12f,12f),style=Stroke(1.8f));line(12f,1f,12f,4f);line(12f,20f,12f,23f);line(1f,12f,4f,12f);line(20f,12f,23f,12f) }
                "ram", "storage", "gpu" -> { rect(2f,6f,20f,12f);for(x in listOf(6f,12f,18f)){rect(x-1f,9f,2f,5f);line(x,18f,x,21f)} }
                "cooler" -> { drawCircle(color,9f,Offset(12f,12f),style=Stroke(1.8f));drawCircle(color,2f,Offset(12f,12f));line(12f,3f,12f,10f);line(14f,12f,21f,12f);line(12f,14f,12f,21f);line(3f,12f,10f,12f) }
                "psu" -> { rect(3f,3f,18f,18f);line(13f,6f,8f,13f);line(8f,13f,15f,13f);line(15f,13f,11f,19f) }
                else -> { rect(5f,5f,14f,14f);rect(9f,9f,6f,6f);for(x in listOf(8f,16f)){line(x,1f,x,5f);line(x,19f,x,23f);line(1f,x,5f,x);line(19f,x,23f,x)} }
            }
        }
    }
}
fun pageIcon(page:String)=when(page) { "Каталог"->"catalog";"Корзина и заказы"->"cart";"Профиль"->"user";"Администрирование"->"settings";"Конфигуратор"->"cpu";else->"builds" }
fun pageLabel(page:String)=if(page=="Администрирование") "Админ-панель" else page
@Composable fun ActionLabel(label:String,kind:String) {
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        AppIcon(kind); Text(label,maxLines=1,overflow=TextOverflow.Ellipsis)
    }
}
@Composable fun Pagination(page:Int,pages:Int?=null,busy:Boolean=false,hasNext:Boolean=pages?.let { page<it }?:false,onPage:(Int)->Unit) {
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center) {
        IconButton(enabled=page>1 && !busy,onClick={onPage(page-1)}) { AppIcon("back","Предыдущая страница") }
        Text(if(pages==null) "$page" else "$page / ${maxOf(1,pages)}",Modifier.padding(horizontal=16.dp),style=MaterialTheme.typography.labelLarge,maxLines=1)
        IconButton(enabled=hasNext && !busy,onClick={onPage(page+1)}) { AppIcon("next","Следующая страница") }
    }
}
fun priceLabel(price:Long)=if(price>0) money(price) else "Цена не указана"

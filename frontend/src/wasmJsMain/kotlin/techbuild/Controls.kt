package techbuild

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

val controlHeight = 48.dp
@Composable fun AppButton(onClick:()->Unit,modifier:Modifier=Modifier,enabled:Boolean=true,content:@Composable RowScope.()->Unit) {
    Button(onClick,modifier.heightIn(min=controlHeight),enabled,shape=RoundedCornerShape(24.dp),contentPadding=PaddingValues(horizontal=16.dp,vertical=10.dp),content=content)
}
@Composable fun AppOutlinedButton(onClick:()->Unit,modifier:Modifier=Modifier,enabled:Boolean=true,content:@Composable RowScope.()->Unit) {
    OutlinedButton(onClick,modifier.heightIn(min=controlHeight),enabled,shape=RoundedCornerShape(24.dp),contentPadding=PaddingValues(horizontal=16.dp,vertical=10.dp),content=content)
}
@Composable fun AppTextButton(onClick:()->Unit,modifier:Modifier=Modifier,enabled:Boolean=true,content:@Composable RowScope.()->Unit) {
    TextButton(onClick,modifier.heightIn(min=controlHeight),enabled,content=content)
}
@Composable fun AppFilterChip(selected:Boolean,onClick:()->Unit,label:@Composable ()->Unit,modifier:Modifier=Modifier) {
    FilterChip(selected,onClick,label,modifier.height(controlHeight),shape=RoundedCornerShape(24.dp))
}

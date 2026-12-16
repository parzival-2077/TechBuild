@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
package techbuild

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.ktor.http.*
import kotlin.random.Random

@Composable fun ProfilePage(busy:Boolean,act:(suspend ()->Unit)->Unit) {
    if(State.restoringSession) { Title("Восстанавливаем вход");LinearProgressIndicator(Modifier.fillMaxWidth());return }
    if(State.sessionRestoreFailed) {
        Title("Проверка сохранённого входа")
        Text("Сессия сохранена, но сервер пока не ответил. Повторите проверку, когда соединение восстановится.")
        AppButton(enabled=!busy,onClick={act { Api.restoreSession() }}) { Text("Повторить проверку") }
        AppTextButton(enabled=!busy,onClick={Api.clear()}) { Text("Войти в другой аккаунт") }
        return
    }
    var email by remember(State.user?.id) { mutableStateOf(State.user?.email?:"") }; var name by remember(State.user?.id) { mutableStateOf(State.user?.name?:"") }; var password by remember { mutableStateOf("") }; var register by remember { mutableStateOf(false) }
    var currentPassword by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf(false) }
    var consentAccepted by remember(register,State.user?.id) { mutableStateOf(false) }
    Title(if(State.user==null)"Добро пожаловать" else "Мой профиль")
    Column(Modifier.widthIn(max=480.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        if(State.user==null) Select("Действие",if(register)"register" else "login",listOf("login" to "Войти","register" to "Зарегистрироваться")) { register=it=="register" }
        Input("Email",email,{email=it}); if(register||State.user!=null) Input("Имя",name,{name=it})
        OutlinedTextField(value=password,onValueChange={password=it},label={Text(if(State.user==null)"Пароль" else "Новый пароль (необязательно)")},visualTransformation=PasswordVisualTransformation(),singleLine=true,modifier=Modifier.fillMaxWidth())
        if(State.user!=null) OutlinedTextField(value=currentPassword,onValueChange={currentPassword=it},label={Text("Текущий пароль для смены email или пароля")},visualTransformation=PasswordVisualTransformation(),singleLine=true,modifier=Modifier.fillMaxWidth())
        Text("Пароль от 10 символов. Вход сохраняется до 30 дней. Выход завершает все сеансы.",style=MaterialTheme.typography.bodySmall)
        PrivacyDocuments()
        if(State.user==null && register) {
            Row(Modifier.fillMaxWidth().toggleable(value=consentAccepted,role=Role.Checkbox,onValueChange={consentAccepted=it}),verticalAlignment=Alignment.CenterVertically) {
                Checkbox(checked=consentAccepted,onCheckedChange=null)
                Spacer(Modifier.width(8.dp))
                Text("Даю согласие на обработку моих персональных данных",Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
            }
            Text("Согласие относится к отдельному документу выше. Без него создать аккаунт нельзя.",style=MaterialTheme.typography.bodySmall)
        }
        AppButton(enabled=!busy && (State.user!=null || !register || consentAccepted),onClick={act {
            val result:Session=if(State.user==null) Api.send(if(register)"/auth/register" else "/auth/login",Credentials(email,password,name,personalDataConsent=register && consentAccepted,consentVersion=if(register)CONSENT_VERSION else "",privacyVersion=if(register)PRIVACY_VERSION else "")) else Api.send("/me",UserEdit(email,name,password=password,currentPassword=currentPassword),HttpMethod.Put)
            if(State.user?.id!=result.user.id) State.buildId=null;Api.accept(result);password="";currentPassword="";State.notice=if(register)"Аккаунт создан" else "Данные сохранены"
        }}) { Text(if(State.user==null)if(register)"Создать аккаунт" else "Войти" else "Сохранить профиль") }
        if(State.user!=null) AppOutlinedButton(enabled=!busy,onClick={act { Api.request<Health>("/auth/logout",HttpMethod.Post); Api.clear();State.page="Профиль";State.notice="Вы вышли из аккаунта" }}) { Text("Выйти из всех сеансов") }
        if(State.user!=null) AppTextButton(enabled=!busy,onClick={deleting=true}) { Text("Удалить аккаунт",color=MaterialTheme.colorScheme.error) }
    }
    if(deleting) {
        var deletePassword by remember { mutableStateOf("") }
        var confirmation by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest={if(!busy)deleting=false},title={Text("Удалить аккаунт навсегда?")},text={
            Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Text("Профиль, согласие, корзина и сборки будут удалены. Новые заказы и заказы в обработке будут отменены. Контакты во всех заказах будут удалены, история покупок станет недоступна. Восстановить аккаунт нельзя.")
                OutlinedTextField(value=deletePassword,onValueChange={deletePassword=it},label={Text("Текущий пароль")},visualTransformation=PasswordVisualTransformation(),singleLine=true)
                Input("Введите УДАЛИТЬ",confirmation,{confirmation=it})
            }
        },confirmButton={AppButton(enabled=!busy && confirmation=="УДАЛИТЬ" && deletePassword.isNotBlank(),onClick={act {
            Api.send<DeleteAccount,Health>("/me",DeleteAccount(deletePassword,confirmation),HttpMethod.Delete)
            Api.clear();password="";currentPassword="";deleting=false;State.page="Профиль";State.notice="Аккаунт и персональные данные удалены"
        }}) { Text("Удалить навсегда") }},dismissButton={AppTextButton(enabled=!busy,onClick={deleting=false}) { Text("Отмена") }})
    }
}
val statusNames=mapOf("new" to "Новый","processing" to "В обработке","shipped" to "Отправлен","completed" to "Завершён","cancelled" to "Отменён")
@Composable fun ShopPage(busy:Boolean,act:(suspend ()->Unit)->Unit) {
    if(NeedLogin()) return
    var cart by remember { mutableStateOf<List<CartItem>>(emptyList()) }; var orders by remember { mutableStateOf<List<Order>>(emptyList()) }
    var orderPage by remember { mutableIntStateOf(1) }
    var recipient by remember { mutableStateOf(State.user?.name?:"") }; var phone by remember { mutableStateOf("") }; var address by remember { mutableStateOf("") }; var note by remember { mutableStateOf("") }
    var requestId by remember { mutableStateOf("order-${Random.nextLong().toString().replace('-','0')}-${Random.nextInt(100000)}") }
    suspend fun load() { cart=Api.request("/cart");orders=Api.request("/orders?page=$orderPage") }
    LaunchedEffect(orderPage) { act { load() } }
    Title("Корзина и заказы")
    AppOutlinedButton(enabled=!busy,onClick={act { load() }}) { ActionLabel("Обновить","refresh") }
    if(cart.isEmpty()) Text("В корзине пока пусто. Выберите товары в каталоге.")
    cart.forEach { item -> Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) {
        Text(item.product.name,style=MaterialTheme.typography.titleMedium);Text("${money(item.product.price)} × ${item.quantity} = ${money(item.product.price*item.quantity)}")
        Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) { IconButton(enabled=!busy,onClick={act { cart=Api.send("/cart",CartChange(item.product.id,item.quantity-1),HttpMethod.Put) }}) { AppIcon("remove","Уменьшить количество") };Text("${item.quantity}");IconButton(enabled=!busy && item.quantity<99,onClick={act { cart=Api.send("/cart",CartChange(item.product.id,item.quantity+1),HttpMethod.Put) }}) { AppIcon("add","Увеличить количество") };AppTextButton(enabled=!busy,onClick={act { cart=Api.send("/cart",CartChange(item.product.id,0),HttpMethod.Put) }}) { Text("Удалить") } }
    } } }
    if(cart.isNotEmpty()) {
        Text("Итого ${money(cart.sumOf { it.product.price*it.quantity })}",style=MaterialTheme.typography.headlineSmall)
        Input("Получатель",recipient,{recipient=it}); Input("Телефон",phone,{phone=it}); Input("Адрес получения",address,{address=it}); Input("Комментарий к заказу",note,{note=it},lines=2)
        Text("После оформления магазин обработает заказ и свяжется с вами. Оплата согласуется с магазином.")
        AppButton(enabled=!busy,onClick={act { val order:Order=Api.send("/orders",Checkout(recipient,phone,address,note,requestId));State.notice="Заказ №${order.id} оформлен"; requestId="order-${Random.nextLong().toString().replace('-','0')}-${Random.nextInt(100000)}";load() }}) { Text("Оформить заказ") }
    }
    Text("История заказов",style=MaterialTheme.typography.headlineSmall)
    if(orders.isEmpty()) Text("Вы ещё не оформляли заказы")
    orders.forEach { order -> OrderCard(order) { if(order.status in listOf("new","processing")) Confirm("Отменить заказ") { act { Api.request<Order>("/orders/${order.id}/cancel",HttpMethod.Post);load() } } } }
    Pagination(orderPage,busy=busy,hasNext=orders.size==50) { orderPage=it }
}
@Composable fun OrderCard(order:Order,actions:@Composable ()->Unit) {
    Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) { Text("Заказ №${order.id} · ${statusNames[order.status]?:order.status}",style=MaterialTheme.typography.titleLarge);Text(order.createdAt);order.items.forEach { Text("${it.name} × ${it.quantity} — ${money(it.price*it.quantity)}") };Text("Итого: ${money(order.total)}");Text("${order.recipient}, ${order.phone}");Text(order.address);if(order.note.isNotBlank())Text(order.note);actions() } }
}

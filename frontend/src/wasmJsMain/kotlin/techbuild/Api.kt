@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
package techbuild

import androidx.compose.runtime.*
import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.engine.js.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import kotlinx.serialization.json.*

object Api {
    // Access tokens live in memory. Only the HttpOnly refresh cookie survives a reload.
    private var currentToken by mutableStateOf("")
    private val refreshLock=kotlinx.coroutines.sync.Mutex()
    var token:String
        get()=currentToken
        set(value) { currentToken=value;saveSession("") }
    fun accept(session:Session) { token=session.token;State.user=session.user;State.sessionRestoreFailed=false }
    fun clear() { token="";State.user=null;State.sessionRestoreFailed=false;State.buildId=null;State.selected=emptyList();State.check=null }
    val client=HttpClient(Js) { install(ContentNegotiation) { json(wire) } }
    suspend fun refreshSession(observed:String=token):Boolean {
        refreshLock.lock()
        try {
            if(token.isNotBlank() && token!=observed) return true
            val raw=kotlinx.coroutines.suspendCancellableCoroutine<String> { continuation ->
                lockedRefresh { value->if(continuation.isActive)continuation.resumeWith(Result.success(value)) }
            }
            val response=wire.parseToJsonElement(raw).jsonObject
            val status=response.getValue("status").jsonPrimitive.int
            if(status==401) { clear();return false }
            check(status in 200..299) { "Не удалось обновить вход" }
            accept(wire.decodeFromString<Session>(response.getValue("body").jsonPrimitive.content));return true
        } finally { refreshLock.unlock() }
    }
    suspend fun restoreSession() {
        State.restoringSession=true;State.sessionRestoreFailed=false;saveSession("")
        try { refreshSession() }
        catch(e:Exception) { State.sessionRestoreFailed=true;State.notice="Не удалось проверить вход. Повторите проверку в профиле." }
        finally { State.restoringSession=false }
    }
    suspend inline fun <reified T> request(path:String,method:HttpMethod=HttpMethod.Get,body:String?=null):T {
        val observed=token
        var response=client.request("/api$path") { this.method=method;header("X-TechBuild-CSRF","1");if(observed.isNotBlank())bearerAuth(observed);if(body!=null){contentType(ContentType.Application.Json);setBody(body)} }
        if(response.status==HttpStatusCode.Unauthorized && observed.isNotBlank() && path !in listOf("/auth/login","/auth/register","/auth/refresh") && refreshSession(observed)) {
            response=client.request("/api$path") { this.method=method;header("X-TechBuild-CSRF","1");bearerAuth(token);if(body!=null){contentType(ContentType.Application.Json);setBody(body)} }
        }
        if(!response.status.isSuccess()) {
            if(response.status==HttpStatusCode.Unauthorized && path !in listOf("/auth/login","/auth/register")) clear()
            error(runCatching { response.body<ErrorMessage>().message }.getOrDefault("Ошибка сервера: ${response.status.value}"))
        }
        return response.body()
    }
    suspend inline fun <reified B,reified T> send(path:String,body:B,method:HttpMethod=HttpMethod.Post):T=request(path,method,wire.encodeToString(body))
}
object State {
    var restoringSession by mutableStateOf(true)
    var sessionRestoreFailed by mutableStateOf(false)
    var user by mutableStateOf<User?>(null)
    var page by mutableStateOf("Каталог")
    var selected by mutableStateOf<List<Product>>(emptyList())
    var buildId by mutableStateOf<Long?>(null)
    var buildName by mutableStateOf("Мой компьютер")
    var check by mutableStateOf<Validation?>(null)
    var categories by mutableStateOf<List<Category>>(emptyList())
    var notice by mutableStateOf("")
    fun openBuild(products:List<Product>,name:String,id:Long?=null) { selected=products; buildName=name; buildId=id; check=null; page="Конфигуратор" }
}
@JsFun("() => { const e=document.getElementById('loading'); if(e) e.remove(); }")
external fun hideLoading()
@JsFun("(path, token) => { fetch(path,{headers:{Authorization:'Bearer '+token}}).then(async r=>{if(!r.ok) throw new Error(await r.text()); const b=await r.blob();const u=URL.createObjectURL(b);const a=document.createElement('a');a.href=u;a.download='TechBuild.pdf';a.click();setTimeout(()=>URL.revokeObjectURL(u),10000);}).catch(e=>alert('Не удалось скачать PDF: '+e.message)); }")
external fun downloadPdf(path:String,token:String)

@JsFun("() => { try { return window.localStorage.getItem('techbuild.session') || ''; } catch (_) { return ''; } }")
external fun readSavedSession():String
@JsFun("(token) => { try { if(token) window.localStorage.setItem('techbuild.session',token); else window.localStorage.removeItem('techbuild.session'); } catch (_) {} }")
external fun saveSession(token:String)

// Web Locks serialize cookie rotation between tabs, not only between coroutines in one tab.
@JsFun("(done) => { const run=async()=>{try{const r=await fetch('/api/auth/refresh',{method:'POST',credentials:'same-origin',headers:{'X-TechBuild-CSRF':'1'}});done(JSON.stringify({status:r.status,body:await r.text()}));}catch(e){done(JSON.stringify({status:0,body:''}));}}; if(navigator.locks)navigator.locks.request('techbuild-refresh',run).catch(()=>run());else run(); }")
external fun lockedRefresh(done:(String)->Unit)

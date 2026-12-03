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

object Api {
    private var currentToken by mutableStateOf(readSavedSession())
    var token:String
        get()=currentToken
        set(value) { currentToken=value;saveSession(value) }
    suspend fun restoreSession() {
        val saved=token
        State.restoringSession=true
        State.sessionRestoreFailed=false
        try {
            if(saved.isNotBlank()) {
                val user:User=request("/me")
                if(token==saved) State.user=user
            }
        } catch(e:Exception) {
            // A network error does not invalidate the saved session. A 401 does.
            if(token==saved && saved.isNotBlank()) {
                State.sessionRestoreFailed=true
                State.notice="Не удалось проверить вход. Можно повторить проверку в профиле."
            } else State.notice="Сессия завершилась. Войдите в аккаунт снова."
        } finally { State.restoringSession=false }
    }
    val client=HttpClient(Js) { install(ContentNegotiation) { json(wire) } }
    suspend inline fun <reified T> request(path:String,method:HttpMethod=HttpMethod.Get,body:String?=null):T {
        val requestToken=token
        val response=client.request("/api$path") { this.method=method; if(requestToken.isNotBlank()) bearerAuth(requestToken); if(body!=null) { contentType(ContentType.Application.Json); setBody(body) } }
        if(!response.status.isSuccess()) {
            if(response.status==HttpStatusCode.Unauthorized && requestToken.isNotBlank() && requestToken==token && path !in listOf("/auth/login","/auth/register")) {
                token="";State.user=null;State.sessionRestoreFailed=false;State.buildId=null
            }
            val error=runCatching { response.body<ErrorMessage>().message }.getOrDefault("Ошибка сервера: ${response.status.value}")
            error(error)
        }
        return response.body()
    }
    suspend inline fun <reified B,reified T> send(path:String,body:B,method:HttpMethod=HttpMethod.Post):T = request(path,method,wire.encodeToString(body))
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

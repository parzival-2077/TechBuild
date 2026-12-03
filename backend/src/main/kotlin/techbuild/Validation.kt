package techbuild

class ApiFailure(val code: Int, override val message: String): RuntimeException(message)
fun need(value:Boolean,code:Int=400,message:String) { if(!value) throw ApiFailure(code,message) }

fun requireRegistrationConsent(input:Credentials) {
    need(input.personalDataConsent,message="Для регистрации необходимо отдельное согласие на обработку персональных данных")
    need(input.consentVersion==CONSENT_VERSION && input.privacyVersion==PRIVACY_VERSION,message="Документы обновились. Обновите страницу и ознакомьтесь с актуальной редакцией")
}

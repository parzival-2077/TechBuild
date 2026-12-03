package techbuild

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable fun PrivacyDocuments() {
    var opened by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxWidth()) {
        AppTextButton(onClick={opened="privacy"}) { Text("Политика конфиденциальности") }
        AppTextButton(onClick={opened="consent"}) { Text("Согласие на обработку персональных данных") }
    }
    opened?.let { document ->
        AlertDialog(onDismissRequest={opened=null},title={Text(if(document=="privacy") "Политика конфиденциальности" else "Согласие на обработку данных")},
            text={Column(Modifier.heightIn(max=480.dp).verticalScroll(rememberScrollState())) {
                Text(if(document=="privacy") privacyPolicyText else personalDataConsentText)
            }},confirmButton={AppTextButton(onClick={opened=null}) { ActionLabel("Закрыть","close") }})
    }
}

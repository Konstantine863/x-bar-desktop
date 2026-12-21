package xbar.desktop.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter
import xbar.desktop.model.AppModel
import xbar.desktop.ui.Strings
import xbar.desktop.ui.components.GradientButton

private const val TEXT_URL_PLACEHOLDER = "vless://… или https://… (можно несколько строк)"
private const val TEXT_PASTE = "Вставить из буфера"
private const val TEXT_FROM_FILE = "Из файла"
private const val TEXT_EMPTY_CLIPBOARD = "В буфере обмена нет текста подписки"

/**
 * Добавление подписки: только ввод и проверка ссылки.
 * Сеть (загрузка и разбор подписки) — на стороне AppModel в onSave.
 */
@Composable
fun AddSubscriptionScreen(
    model: AppModel,
    onBack: () -> Unit,
    onSave: (String) -> Unit,
) {
    var url by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    // Текст подписки (base64/JSON/список vless) уходит в разбор без сети, затем возврат к списку.
    val importText: (String) -> Unit = { text ->
        model.addProviderFromText(text)
        onBack()
    }

    ScreenScaffold(settings = model.settings, title = "Добавить подписку", onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = url,
                onValueChange = {
                    url = it
                    error = null
                },
                label = { Text(Strings.subscriptionUrl) },
                placeholder = { Text(TEXT_URL_PLACEHOLDER) },
                modifier = Modifier.fillMaxWidth(),
                minLines = 5,
                maxLines = 10,
            )

            if (error != null) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                    ),
                ) {
                    Text(
                        text = error.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }

            // Импорт подписки без ввода ссылки: из буфера обмена или из файла (просьба 10.12.2026).
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        val text = clipboardText()
                        when {
                            text.isNullOrBlank() -> error = TEXT_EMPTY_CLIPBOARD
                            validSubscriptionLink(text) -> onSave(text.trim())
                            else -> importText(text)
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Text(TEXT_PASTE)
                }
                OutlinedButton(
                    onClick = {
                        val file = chooseSubscriptionFile() ?: return@OutlinedButton
                        val text = runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
                        when {
                            text.isNullOrBlank() -> error = "Не удалось прочитать файл"
                            validSubscriptionLink(text) -> onSave(text.trim())
                            else -> importText(text)
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Text(TEXT_FROM_FILE)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onBack,
                    modifier = Modifier.weight(1f).height(56.dp),
                ) {
                    Text(Strings.cancel)
                }
                GradientButton(
                    text = Strings.save,
                    enabled = url.isNotBlank(),
                    onClick = {
                        val link = url.trim()
                        if (validSubscriptionLink(link)) {
                            error = null
                            onSave(link)
                        } else {
                            error = Strings.invalidLink
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

private fun validSubscriptionLink(raw: String): Boolean =
    Regex("^https?://\\S+$", RegexOption.IGNORE_CASE).matches(raw.trim())

/** Текст из системного буфера обмена; null — буфер пуст или в нём не текст. */
private fun clipboardText(): String? = runCatching {
    Toolkit.getDefaultToolkit().systemClipboard.getData(DataFlavor.stringFlavor) as? String
}.getOrNull()

/** Выбор файла подписки через системный диалог; null — отменили. */
private fun chooseSubscriptionFile(): java.io.File? {
    val chooser = JFileChooser()
    chooser.dialogTitle = "Файл подписки"
    chooser.fileFilter = FileNameExtensionFilter("Подписка (*.txt, *.json, *.conf)", "txt", "json", "conf")
    return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
}

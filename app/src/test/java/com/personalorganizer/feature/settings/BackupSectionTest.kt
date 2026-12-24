package com.personalorganizer.feature.settings

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.personalorganizer.data.backup.BackupPrefs
import com.personalorganizer.data.settings.ThemeMode
import com.personalorganizer.ui.theme.OrganizerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertSame

@RunWith(RobolectricTestRunner::class)
class BackupSectionTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val zone = ZoneId.of("UTC")

    private fun render(
        state: BackupUiState,
        onExport: () -> Unit = {},
        onRestoreFile: () -> Unit = {},
        onConfirm: () -> Unit = {},
        onCancel: () -> Unit = {},
        onToggleAuto: (Boolean) -> Unit = {},
        onDismissRestoreFailure: () -> Unit = {},
    ) {
        composeRule.setContent {
            OrganizerTheme(ThemeMode.LIGHT) {
                BackupSectionContent(
                    state = state,
                    zone = zone,
                    onExport = onExport,
                    onRestoreFile = onRestoreFile,
                    onRestoreInternal = {},
                    onToggleAuto = onToggleAuto,
                    onPickFolder = {},
                    onConfirmRestore = onConfirm,
                    onCancelRestore = onCancel,
                    onDismissRestoreFailure = onDismissRestoreFailure,
                )
            }
        }
    }

    @Test
    fun rowsAreTappableAndAtLeast48dpTall() {
        var exported = 0
        var restored = 0
        render(BackupUiState(), onExport = { exported++ }, onRestoreFile = { restored++ })

        composeRule.onNodeWithText("Exportar agora").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Restaurar de um arquivo").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Backup automático semanal").assertHeightIsAtLeast(48.dp)

        assertEquals(1, exported)
        assertEquals(1, restored)
    }

    @Test
    fun confirmDialogShowsTheBackupDateAndBothButtons() {
        var confirmed = 0
        var canceled = 0
        render(
            BackupUiState(prompt = RestorePrompt(Instant.parse("2026-12-20T14:05:00Z"))),
            onConfirm = { confirmed++ },
            onCancel = { canceled++ },
        )

        composeRule.onNodeWithText(
            "Restaurar o backup de 20/12/2026 14:05? Tudo o que está no app agora será substituído.",
        ).assertIsDisplayed()
        composeRule.onNodeWithText("Cancelar").performClick()
        composeRule.onNodeWithText("Restaurar e reabrir").performClick()

        assertEquals(1, canceled)
        assertEquals(1, confirmed)
    }

    @Test
    fun showsValidationErrorsInPortuguese() {
        render(BackupUiState(message = BackupMessage.NewerVersion))
        composeRule.onNodeWithText("Backup de uma versão mais nova. Atualize o app primeiro.").assertIsDisplayed()
    }

    private val failedRestore = "A última restauração não foi concluída. Seus dados atuais foram mantidos. " +
        "Escolha o arquivo de novo para tentar outra vez."

    @Test
    fun showsAFailedRestoreWithAButtonToDismissIt() {
        var dismissed = 0
        render(BackupUiState(restoreFailed = true), onDismissRestoreFailure = { dismissed++ })

        composeRule.onNodeWithText(failedRestore).assertIsDisplayed()
        composeRule.onNodeWithText("Entendi").assertHeightIsAtLeast(40.dp).performClick()

        assertEquals(1, dismissed)
    }

    @Test
    fun saysNothingWhenNoRestoreFailed() {
        render(BackupUiState())

        composeRule.onNodeWithText(failedRestore).assertDoesNotExist()
        composeRule.onNodeWithText("Entendi").assertDoesNotExist()
    }

    @Test
    fun showsFolderLastBackupAndError() {
        val last = Instant.parse("2026-12-21T08:30:00Z").toEpochMilli()
        render(
            BackupUiState(
                prefs = BackupPrefs(treeUri = "content://x", autoEnabled = true, lastAutoBackupAt = last),
                folderName = "Backups",
            ),
        )
        composeRule.onNodeWithText("Pasta: Backups").assertIsDisplayed()
        composeRule.onNodeWithText("Último backup: 21/12 08:30").assertIsDisplayed()
    }

    @Test
    fun showsTheStoredAutoBackupError() {
        render(
            BackupUiState(
                prefs = BackupPrefs(
                    treeUri = "content://x",
                    autoEnabled = true,
                    lastAutoBackupError = "Sem acesso à pasta. Escolha de novo.",
                ),
            ),
        )
        composeRule.onNodeWithText("Sem acesso à pasta. Escolha de novo.").assertIsDisplayed()
    }

    @Test
    fun warnsThatTheFileIsNotEncrypted() {
        render(BackupUiState())
        composeRule.onNodeWithText(
            "O arquivo não é criptografado e inclui suas fotos, até as de progresso do corpo. " +
                "Guarde em um lugar só seu.",
        ).assertIsDisplayed()
        composeRule.onNodeWithText("Salva tudo num arquivo ZIP: hábitos, notas, treinos, fotos e ajustes.")
            .assertIsDisplayed()
    }

    @Test
    fun explainsAnExportThatIsTooLarge() {
        render(BackupUiState(message = BackupMessage.TooLarge))
        composeRule.onNodeWithText(
            "O backup ficou grande demais e não poderia ser restaurado. Apague vídeos de exercícios ou fotos e tente de novo.",
        ).assertIsDisplayed()
    }

    @Test
    fun exportOpensTheFileTruncatingIt() {
        val modes = mutableListOf<String>()

        openForExport { mode -> ByteArrayOutputStream().also { modes += mode } }

        assertEquals(listOf("wt"), modes)
    }

    @Test
    fun exportFallsBackToPlainWriteWhenTruncatingIsNotSupported() {
        val plain = ByteArrayOutputStream()

        val opened = openForExport { mode -> if (mode == "w") plain else throw IllegalArgumentException(mode) }

        assertSame(plain, opened)
    }
}

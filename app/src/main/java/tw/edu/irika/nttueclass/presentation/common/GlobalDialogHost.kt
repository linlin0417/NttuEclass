package tw.edu.irika.nttueclass.presentation.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import tw.edu.irika.nttueclass.presentation.auth.AuthViewModel
import tw.edu.irika.nttueclass.presentation.auth.LoginDialog

@Composable
fun GlobalDialogHost(
    showLoginDialog: Boolean,
    showLogoutDialog: Boolean,
    showAboutDialog: Boolean = false,
    currentStudentId: String?,
    displayVersionName: String = "",
    displayVersionCode: Long = 0L,
    authViewModel: AuthViewModel,
    onLoginSuccess: (String) -> Unit,
    onDismissLogin: () -> Unit,
    onLogoutConfirm: (Boolean) -> Unit,
    onDismissLogout: () -> Unit,
    onDismissAbout: () -> Unit = {}
) {
    if (showLoginDialog) {
        LoginDialog(
            authViewModel = authViewModel,
            onLoginSuccess = onLoginSuccess,
            onDismiss = onDismissLogin
        )
    }

    if (showLogoutDialog) {
        LogoutDialog(
            studentId = currentStudentId,
            onConfirm = onLogoutConfirm,
            onDismiss = onDismissLogout
        )
    }

    if (showAboutDialog) {
        AboutDialog(
            displayVersionName = displayVersionName,
            displayVersionCode = displayVersionCode,
            onDismiss = onDismissAbout
        )
    }
}

@Composable
fun LogoutDialog(
    studentId: String?,
    onConfirm: (clearManualData: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var clearManualData by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("登出 ${studentId.orEmpty()}") },
        text = {
            Column {
                Text(
                    text = "登出將清除本機登入資料、學園快取與課前提醒；手動新增的考試預設會保留在本機。",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { clearManualData = !clearManualData }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = clearManualData,
                        onCheckedChange = { clearManualData = it }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "同時清除本機手動新增的考試與考前提醒",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(clearManualData) }) {
                Text("確認登出")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

@Composable
fun AboutDialog(
    displayVersionName: String,
    displayVersionCode: Long,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("關於 NttuEclass 網路學園") },
        text = {
            Column {
                Text(
                    text = "國立臺東大學網路學園非官方輔助工具。",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "版本號：$displayVersionName (Build $displayVersionCode)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "© 2026 irika. All rights reserved.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("關閉")
            }
        }
    )
}

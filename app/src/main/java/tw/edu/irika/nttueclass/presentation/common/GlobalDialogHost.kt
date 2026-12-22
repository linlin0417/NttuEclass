package tw.edu.irika.nttueclass.presentation.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
    onLogoutConfirm: () -> Unit,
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
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("登出 $studentId") },
        text = { Text("登出將清除本機登入資料、快取與提醒。") },
        confirmButton = {
            TextButton(onClick = onConfirm) {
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

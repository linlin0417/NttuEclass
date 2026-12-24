package tw.edu.irika.nttueclass.presentation.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tw.edu.irika.nttueclass.domain.auth.ReauthReason
import tw.edu.irika.nttueclass.domain.auth.SessionState
import tw.edu.irika.nttueclass.ui.motion.MotionExpandable
import tw.edu.irika.nttueclass.ui.theme.StatusUrgent
import tw.edu.irika.nttueclass.ui.theme.StatusWarning
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val DIALOG_LOCKOUT_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

@Composable
fun LoginDialog(
    authViewModel: AuthViewModel,
    onLoginSuccess: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val uiState by authViewModel.uiState.collectAsStateWithLifecycle()
    val appPrefs by authViewModel.appPreferences.collectAsStateWithLifecycle()
    val successState = uiState as? AuthUiState.Success
    val sessionState = successState?.sessionState ?: SessionState.LoggedOut

    LaunchedEffect(Unit) {
        authViewModel.refreshLockoutState()
    }

    val prefillStudentId = when (sessionState) {
        is SessionState.ReauthRequired -> sessionState.studentId
        is SessionState.LockedOut -> sessionState.studentId.orEmpty()
        else -> successState?.studentId.orEmpty()
    }
    var studentId by remember(prefillStudentId) { mutableStateOf(prefillStudentId) }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    val passwordFocusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    val isLocked = successState?.isLockedOut ?: false
    val remainingAttempts = successState?.remainingAttempts ?: 5
    val shouldWarn = successState?.shouldWarn ?: false
    val isLoading = successState?.isLoggingIn ?: false
    val errorMessage = successState?.loginErrorMessage
    val canSubmit = !isLoading && !isLocked && studentId.isNotBlank() && password.isNotBlank()
    val triggerLogin: () -> Unit = {
        if (canSubmit) {
            focusManager.clearFocus()
            authViewModel.login(studentId, password) { loggedInId ->
                onLoginSuccess(loggedInId)
            }
        }
    }
    val lockedUntilText = remember(sessionState) {
        (sessionState as? SessionState.LockedOut)?.unlockAtMillis?.let { millis ->
            runCatching {
                Instant.ofEpochMilli(millis)
                    .atZone(ZoneId.systemDefault())
                    .format(DIALOG_LOCKOUT_FORMATTER)
            }.getOrNull()
        }
    }

    AlertDialog(
        onDismissRequest = {
            if (!isLoading) {
                authViewModel.clearErrorMessage()
                onDismiss()
            }
        },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (sessionState is SessionState.ReauthRequired) "重新驗證登入" else "網路學園 3.0 帳號登入",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 鎖定或錯誤次數警示卡片
                MotionExpandable(visible = isLocked || shouldWarn) {
                    Surface(
                        color = if (isLocked) StatusUrgent.copy(alpha = 0.12f)
                        else StatusWarning.copy(alpha = 0.15f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = if (isLocked) StatusUrgent else StatusWarning,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = if (isLocked) "帳號暫時鎖定保護中"
                                    else "登入安全提醒",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isLocked) StatusUrgent else MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = if (isLocked) {
                                        if (lockedUntilText != null) {
                                            "帳號暫時鎖定，請於 $lockedUntilText 後再試。"
                                        } else {
                                            "已達 5 次錯誤，請 30 分鐘後再試。"
                                        }
                                    } else {
                                        "密碼錯誤，剩餘 $remainingAttempts 次機會。"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = studentId,
                    onValueChange = { studentId = it },
                    label = { Text("學生學號") },
                    leadingIcon = {
                        Icon(imageVector = Icons.Default.Person, contentDescription = null)
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(
                        onNext = { passwordFocusRequester.requestFocus() }
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    singleLine = true,
                    enabled = !isLoading && !isLocked
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("網路學園密碼") },
                    leadingIcon = {
                        Icon(imageVector = Icons.Default.Lock, contentDescription = null)
                    },
                    trailingIcon = {
                        IconButton(
                            onClick = { passwordVisible = !passwordVisible },
                            enabled = !isLoading && !isLocked
                        ) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (passwordVisible) "隱藏密碼" else "顯示密碼"
                            )
                        }
                    },
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { triggerLogin() }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(passwordFocusRequester),
                    shape = RoundedCornerShape(10.dp),
                    singleLine = true,
                    enabled = !isLoading && !isLocked
                )

                // 錯誤訊息提示 (平滑展開)
                MotionExpandable(visible = !errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = StatusUrgent,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                val canAutoRetry = sessionState is SessionState.ReauthRequired &&
                    sessionState.reason != ReauthReason.INVALID_CREDENTIALS &&
                    sessionState.reason != ReauthReason.AUTO_RELOGIN_DISABLED &&
                    appPrefs.autoReloginEnabled &&
                    !isLocked
                MotionExpandable(visible = canAutoRetry) {
                    TextButton(
                        onClick = {
                            authViewModel.silentRefresh { ok ->
                                if (ok) onLoginSuccess(studentId)
                            }
                        },
                        enabled = !isLoading
                    ) {
                        Text("使用已儲存密碼自動重新登入")
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Security,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "密碼僅加密儲存於本機",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = triggerLogin,
                enabled = canSubmit,
                shape = RoundedCornerShape(8.dp)
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(text = "確認登入")
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    authViewModel.clearErrorMessage()
                    onDismiss()
                },
                enabled = !isLoading
            ) {
                Text(text = "離線 / 稍後")
            }
        }
    )
}

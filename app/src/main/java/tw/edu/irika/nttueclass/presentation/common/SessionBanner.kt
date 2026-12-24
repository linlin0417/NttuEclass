package tw.edu.irika.nttueclass.presentation.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.LockClock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import tw.edu.irika.nttueclass.domain.auth.ReauthReason
import tw.edu.irika.nttueclass.domain.auth.SessionState
import tw.edu.irika.nttueclass.ui.motion.MotionExpandable
import tw.edu.irika.nttueclass.ui.theme.StatusUrgent
import tw.edu.irika.nttueclass.ui.theme.StatusWarning
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val LOCKOUT_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

@Composable
fun SessionBanner(
    sessionState: SessionState,
    onReauthClick: () -> Unit,
    onAutoRetryClick: (() -> Unit)? = null,
    onLockoutExpired: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val visible = sessionState is SessionState.Refreshing ||
        sessionState is SessionState.ReauthRequired ||
        sessionState is SessionState.LockedOut

    if (sessionState is SessionState.LockedOut) {
        LaunchedEffect(sessionState.unlockAtMillis) {
            val remainingMs = sessionState.unlockAtMillis - System.currentTimeMillis()
            if (remainingMs <= 0L) {
                onLockoutExpired()
            } else {
                delay(remainingMs)
                onLockoutExpired()
            }
        }
    }

    MotionExpandable(visible = visible, modifier = modifier.fillMaxWidth()) {
        when (sessionState) {
            is SessionState.Refreshing -> {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "正在重新驗證登入…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            is SessionState.ReauthRequired -> {
                val canAutoRetry = onAutoRetryClick != null &&
                    (sessionState.reason == ReauthReason.SESSION_EXPIRED ||
                        sessionState.reason == ReauthReason.OCR_EXHAUSTED)
                val bannerText = if (canAutoRetry) {
                    "學園連線已逾期，點此自動重新登入"
                } else {
                    "學園登入已失效，點此重新登入"
                }
                Surface(
                    color = StatusWarning.copy(alpha = 0.14f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = if (canAutoRetry) onAutoRetryClick else onReauthClick)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = StatusWarning,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = bannerText,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            is SessionState.LockedOut -> {
                val formattedTime = remember(sessionState.unlockAtMillis) {
                    runCatching {
                        Instant.ofEpochMilli(sessionState.unlockAtMillis)
                            .atZone(ZoneId.systemDefault())
                            .format(LOCKOUT_TIME_FORMATTER)
                    }.getOrDefault("--:--")
                }
                Surface(
                    color = StatusUrgent.copy(alpha = 0.12f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.LockClock,
                            contentDescription = null,
                            tint = StatusUrgent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "帳號暫時鎖定，請於 $formattedTime 後再試",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = StatusUrgent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            else -> Unit
        }
    }
}

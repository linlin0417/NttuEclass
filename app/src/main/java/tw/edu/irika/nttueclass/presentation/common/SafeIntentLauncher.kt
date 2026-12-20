package tw.edu.irika.nttueclass.presentation.common

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.net.URI

private const val DEFAULT_ECLASS_BASE_URL = "https://eclass.nttu.edu.tw"
private val URI_SCHEME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:")

/**
 * Resolves relative URLs against [baseUrl] and validates that the resulting URL
 * uses an `http` or `https` scheme with a non-blank host.
 *
 * Returns the normalized URL string, or `null` if invalid or unsupported.
 */
internal fun resolveAndValidateHttpUrl(
    rawUrl: String,
    baseUrl: String = DEFAULT_ECLASS_BASE_URL
): String? {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty()) return null

    val normalizedBase = baseUrl.trim().trimEnd('/')
    val candidate = when {
        trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed
        trimmed.startsWith("//") -> "https:$trimmed"
        trimmed.startsWith("/") -> "$normalizedBase$trimmed"
        URI_SCHEME_REGEX.containsMatchIn(trimmed) -> return null
        else -> "$normalizedBase/$trimmed"
    }

    return try {
        val parsed = URI(candidate)
        val scheme = parsed.scheme?.lowercase()
        if ((scheme == "http" || scheme == "https") && !parsed.host.isNullOrBlank()) {
            parsed.toString()
        } else {
            null
        }
    } catch (_: Exception) {
        null
    }
}

/**
 * Safely opens an HTTP/HTTPS URL in an external browser/app.
 *
 * @return A user-friendly Traditional Chinese error message on failure, or `null` on success.
 */
fun safeOpenUrl(
    context: Context,
    rawUrl: String,
    baseUrl: String = DEFAULT_ECLASS_BASE_URL
): String? {
    if (rawUrl.isBlank()) return "無效的連結網址"
    val resolvedUrl = resolveAndValidateHttpUrl(rawUrl, baseUrl)
        ?: return "不支援的連結格式"

    return try {
        val uri = Uri.parse(resolvedUrl)
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        null
    } catch (_: ActivityNotFoundException) {
        "找不到可開啟此連結的瀏覽器應用程式"
    } catch (_: SecurityException) {
        "無法開啟此連結，系統已拒絕存取"
    } catch (_: Exception) {
        "無法開啟瀏覽器，請稍後再試"
    }
}

/**
 * Safely opens a local file content [Uri] (obtained via FileProvider or ViewModel)
 * with read permission granted.
 *
 * @return A user-friendly Traditional Chinese error message on failure, or `null` on success.
 */
fun safeOpenLocalFile(
    context: Context,
    uri: Uri,
    mimeType: String,
    chooserTitle: String = ""
): String? {
    return try {
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launchIntent = if (chooserTitle.isNotBlank()) {
            Intent.createChooser(viewIntent, chooserTitle).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            viewIntent
        }
        context.startActivity(launchIntent)
        null
    } catch (_: ActivityNotFoundException) {
        "找不到可開啟此檔案格式的應用程式"
    } catch (_: SecurityException) {
        "無法存取此檔案，請重新下載後再試"
    } catch (_: Exception) {
        "找不到可開啟此檔案格式的應用程式"
    }
}

/**
 * Safely launches a system settings [Intent].
 *
 * @return A user-friendly Traditional Chinese error message on failure, or `null` on success.
 */
fun safeOpenSettingsIntent(
    context: Context,
    intent: Intent,
    fallbackError: String = "無法開啟系統設定頁面"
): String? {
    return try {
        context.startActivity(intent)
        null
    } catch (_: ActivityNotFoundException) {
        fallbackError
    } catch (_: SecurityException) {
        fallbackError
    } catch (_: Exception) {
        fallbackError
    }
}

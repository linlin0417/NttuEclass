package tw.edu.irika.nttueclass

import android.content.Intent
import android.os.Bundle
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Immutable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import tw.edu.irika.nttueclass.notification.NotificationHelper
import tw.edu.irika.nttueclass.performance.AdaptivePerformanceController
import tw.edu.irika.nttueclass.presentation.common.MainScaffold

@Immutable
data class DeepLinkTarget(
    val route: String,
    val courseId: String? = null,
    val initialTab: Int? = null
)

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val _deepLinkTarget = MutableStateFlow<DeepLinkTarget?>(null)
    val deepLinkTarget: StateFlow<DeepLinkTarget?> = _deepLinkTarget.asStateFlow()
    private lateinit var performanceController: AdaptivePerformanceController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        performanceController = AdaptivePerformanceController(this)
        performanceController.attachWindow()
        parseDeepLink(intent)
        setContent {
            val targetState = deepLinkTarget.collectAsStateWithLifecycle()
            MainScaffold(
                deepLinkTarget = targetState.value,
                onDeepLinkConsumed = ::clearDeepLink
            )
        }
    }

    override fun onResume() {
        super.onResume()
        performanceController.onResume()
    }

    override fun onPause() {
        performanceController.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        performanceController.onDestroy()
        super.onDestroy()
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        performanceController.onUserInteraction()
        return super.dispatchTouchEvent(ev)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        parseDeepLink(intent)
    }

    fun clearDeepLink() {
        _deepLinkTarget.value = null
    }

    private fun parseDeepLink(intent: Intent?) {
        if (intent == null) return
        val route = intent.getStringExtra(NotificationHelper.EXTRA_NAV_ROUTE)
        val courseId = intent.getStringExtra(NotificationHelper.EXTRA_COURSE_ID)
        val initialTab = if (intent.hasExtra(NotificationHelper.EXTRA_INITIAL_TAB)) {
            intent.getIntExtra(NotificationHelper.EXTRA_INITIAL_TAB, 0)
        } else {
            null
        }

        if (!route.isNullOrBlank() || !courseId.isNullOrBlank()) {
            _deepLinkTarget.value = DeepLinkTarget(
                route = route.orEmpty(),
                courseId = courseId?.takeIf { it.isNotBlank() },
                initialTab = initialTab
            )
            // Prevent re-triggering on configuration change / recreation
            intent.removeExtra(NotificationHelper.EXTRA_NAV_ROUTE)
            intent.removeExtra(NotificationHelper.EXTRA_COURSE_ID)
            intent.removeExtra(NotificationHelper.EXTRA_INITIAL_TAB)
        }
    }
}

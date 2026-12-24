package tw.edu.irika.nttueclass.ui.theme

import androidx.compose.ui.graphics.Color

// ==========================================
// 普通模式（臺東大學網路學園主題色）
// ==========================================
val PacificBlue = Color(0xFF0591C6)         // Primary
val SkyBlue = Color(0xFF00B8E6)             // Primary Container / Focus
val OceanCyan = Color(0xFF0288D1)           // Secondary
val AquaAccent = Color(0xFF26C6DA)          // Secondary Container / Accent

val LightBackground = Color(0xFFF8FAFC)     // 柔和低眩光明亮灰白
val LightSurface = Color(0xFFFFFFFF)        // 潔白卡片
val LightSurfaceVariant = Color(0xFFF1F5F9) // 次級卡片/輸入框底色
val LightBorder = Color(0xFFE2E8F0)         // 淺邊框
val LightTextPrimary = Color(0xFF0F172A)    // 深藍黑標題文字
val LightTextSecondary = Color(0xFF475569)  // 次要中灰文字

// ==========================================
// 黑暗模式（極簡純淨黑白灰階，OLED 友善）
// ==========================================
val DarkBackground = Color(0xFF121212)      // 深黑底色
val DarkSurface = Color(0xFF1E1E1E)         // 第一層深灰卡片
val DarkSurfaceVariant = Color(0xFF252525)  // 第二層次級深灰卡片
val DarkBorder = Color(0xFF333333)          // 低調微灰邊框
val DarkDivider = Color(0xFF3D3D3D)         // 分割線
val DarkTextPrimary = Color(0xFFEDEDED)     // 高對比亮白主要文字
val DarkTextSecondary = Color(0xFFA0A0A0)   // 中性中灰次要文字
val DarkTextMuted = Color(0xFF707070)       // 深灰弱化提示字

// ==========================================
// 狀態反饋色 (Functional Colors)
// ==========================================
val StatusUrgent = Color(0xFFEF4444)        // 即期截止/錯誤警示 (紅)
val StatusWarning = Color(0xFFF59E0B)       // 倒數預警 (橘黃)
val StatusSuccess = Color(0xFF10B981)       // 已完成/已繳交 (綠)

// ==========================================
// 日曆類型識別色 (淺色 / OLED 深色主題)
// ==========================================
val CalendarAssignmentLight = PacificBlue
val CalendarAssignmentDark = Color(0xFF60A5FA)
val CalendarQuizLight = Color(0xFFD97706)
val CalendarQuizDark = Color(0xFFFBBF24)
val CalendarExamLight = Color(0xFF7C3AED)
val CalendarExamDark = Color(0xFFC084FC)

package incident.client.core.util

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalLocale

/** The language the app shows its texts in ("nl" or "en"), e.g. for answers written by the server. */
@Composable
fun currentLanguage(): String = if (LocalLocale.current.language == "nl") "nl" else "en"

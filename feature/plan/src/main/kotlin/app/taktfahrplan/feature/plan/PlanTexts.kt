package app.taktfahrplan.feature.plan

import android.icu.text.ListFormatter
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource

/** Titles in quotes, joined as the language does, such as `“A”, “B” and “C”`. */
@Composable
internal fun quotedTitles(titles: List<String>): String =
    ListFormatter.getInstance(LocalLocale.current.platformLocale).format(titles.map { stringResource(R.string.plan_quoted, it) })

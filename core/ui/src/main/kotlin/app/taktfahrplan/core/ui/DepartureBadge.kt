package app.taktfahrplan.core.ui

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.Departure
import kotlin.time.Duration

private const val MAX_FONT_SCALE_BESIDE_BADGE = 1.3f

/**
 * The next event of the plan, on a card in its colour: a dark badge with what to do about it, and the [texts] beside it,
 * or below it if the visitor has large text. No other event has this badge. It is [small] on a card among others.
 */
@Composable
public fun WithDepartureBadge(
    departure: Departure,
    isWalkEstimate: Boolean,
    small: Boolean,
    modifier: Modifier = Modifier,
    texts: @Composable (Modifier) -> Unit,
) {
    if (LocalDensity.current.fontScale > MAX_FONT_SCALE_BESIDE_BADGE) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Badge(departure, isWalkEstimate, small)
            texts(Modifier)
        }
    } else {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Badge(departure, isWalkEstimate, small)
            texts(Modifier.weight(1f))
        }
    }
}

/** Is read out once with the card. It does not speak up when the minute changes. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class) // reason: Material's shapes have no stable API yet
@Composable
private fun Badge(departure: Departure, isWalkEstimate: Boolean, small: Boolean) {
    val text = badgeText(departure, isWalkEstimate)
    // Grows with the text, but leaves room for the title.
    val size = (if (small) 80.dp else 96.dp) * LocalDensity.current.fontScale.coerceIn(1f, 1.5f)
    val typography = MaterialTheme.typography
    // Close to each other in the small one, because the shape is narrow at the top and at the bottom.
    val line = if (small) typography.labelSmall.copy(lineHeight = 12.sp) else typography.labelSmall
    val number = if (small) typography.titleLarge else typography.headlineLarge
    val lineModifier = if (small) Modifier.padding(horizontal = size / 6) else Modifier
    Box(
        modifier = Modifier
            .size(size)
            .background(TaktfahrplanTheme.colors.onPlan, MaterialShapes.Cookie12Sided.toShape())
            .clearAndSetSemantics { contentDescription = text.spoken }
            .padding(horizontal = if (small) 6.dp else 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            text.before?.let { BadgeLine(it, line, lineModifier) }
            // Without the lines around it, the value is a text of its own, and as wide as they are.
            if (text.before == null) BadgeLine(text.value, typography.titleMedium, lineModifier) else BadgeLine(text.value, number)
            text.after?.let { BadgeLine(it, line, lineModifier) }
        }
    }
}

@Composable
private fun BadgeLine(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier,
        color = TaktfahrplanTheme.colors.plan,
        textAlign = TextAlign.Center,
        maxLines = text.count { it == '\n' } + 1,
        // Less than elsewhere, because with large text even this is large, and half of a line would be wrong.
        autoSize = TextAutoSize.StepBased(minFontSize = 6.sp, maxFontSize = style.fontSize),
        style = style,
    )
}

/** The lines of the badge. */
private class BadgeText(val before: String?, val value: String, val after: String?, val spoken: String)

@Composable
private fun badgeText(departure: Departure, isWalkEstimate: Boolean): BadgeText = when (departure) {
    is Departure.LeaveIn -> countdown(
        time = departure.time,
        before = if (isWalkEstimate) R.string.badge_leave_about_before else R.string.badge_leave_before,
        after = R.string.badge_leave_after,
        spoken = R.string.leave_in,
        isEstimate = isWalkEstimate,
    )
    Departure.LeaveNow -> single(R.string.badge_leave_now, R.string.leave_now)
    is Departure.StartsIn ->
        countdown(departure.time, R.string.badge_start_before, R.string.badge_start_after, R.string.starts_in)
    is Departure.Running -> if (departure.since == Duration.ZERO) {
        single(R.string.badge_start_now, R.string.spoken_starts_now)
    } else {
        countdown(departure.since, R.string.badge_running_before, R.string.badge_running_after, R.string.spoken_running)
    }
}

@Composable
private fun countdown(
    time: Duration,
    @StringRes before: Int,
    @StringRes after: Int,
    @StringRes spoken: Int,
    isEstimate: Boolean = false,
): BadgeText {
    val inWords = spokenDuration(time)
    return BadgeText(
        before = stringResource(before),
        value = time.toComponents { hours, minutes, _, _ ->
            if (hours == 0L) minutes.toString() else stringResource(R.string.badge_hours_minutes, hours, minutes)
        },
        after = stringResource(after),
        spoken = stringResource(spoken, if (isEstimate) stringResource(R.string.about, inWords) else inWords),
    )
}

@Composable
private fun single(@StringRes text: Int, @StringRes spoken: Int) =
    BadgeText(before = null, stringResource(text), after = null, stringResource(spoken))

/** Such as `45 min`, `2 h` or `1 h 20 min`, or in full words if it [isSpoken]. */
@Composable
public fun durationText(duration: Duration, isSpoken: Boolean = false): String = if (isSpoken) {
    spokenDuration(duration)
} else {
    duration.toComponents { hours, minutes, _, _ ->
        when {
            hours == 0L -> stringResource(R.string.duration_minutes, minutes)
            minutes == 0 -> stringResource(R.string.duration_hours, hours)
            else -> stringResource(R.string.duration_hours_minutes, hours, minutes)
        }
    }
}

/** In full words for the screen reader, such as `1 hour, 20 minutes`. */
@Composable
public fun spokenDuration(duration: Duration): String {
    val format = MeasureFormat.getInstance(LocalLocale.current.platformLocale, MeasureFormat.FormatWidth.WIDE)
    return duration.toComponents { hours, minutes, _, _ ->
        val parts = listOf(Measure(hours, MeasureUnit.HOUR), Measure(minutes, MeasureUnit.MINUTE)).filter { it.number.toInt() > 0 }
        format.formatMeasures(*parts.toTypedArray())
    }
}

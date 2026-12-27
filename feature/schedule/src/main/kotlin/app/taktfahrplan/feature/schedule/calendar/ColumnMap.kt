package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.ui.util.lerp
import app.taktfahrplan.core.model.CalendarLayout
import app.taktfahrplan.core.model.HallGroup

/** The part of its width that a folding hall may lose for a moment. */
private const val LARGEST_SQUEEZE = 0.2f

/**
 * Where the columns of [to] are while halls fold and unfold, in widths of a column from the left.
 * At progress 0 every group is where it was in [from], at 1 where it belongs.
 */
internal class ColumnMap(from: CalendarLayout, private val to: CalendarLayout) {
    private val groups = to.groups.map { group ->
        val before = from.groups.find { it.group == group.group } ?: group
        Place(before.firstColumn, before.columnCount, group.firstColumn, group.columnCount)
    }
    private val groupOfColumn = to.groups.flatMapIndexed { index, group -> List(group.columnCount) { index } }
    private val totalBefore = from.columns

    /** How far past 1 the progress may spring. Beyond that the columns of a hall that folds would get too narrow. */
    val farthest: Float = groups.filter { it.countBefore > it.count }
        .minOfOrNull { 1 + LARGEST_SQUEEZE * it.count / (it.countBefore - it.count) } ?: Float.POSITIVE_INFINITY

    /** Blocks and headers of the day before can still ask for their place until the next composition. */
    fun hasColumn(column: Int): Boolean = column in groupOfColumn.indices

    fun hasGroup(index: Int): Boolean = index in groups.indices

    fun left(column: Int, progress: Float): Float {
        val group = groups[groupOfColumn[column]]
        return left(group, progress) + (column - group.first) * columnWidth(group, progress)
    }

    fun width(column: Int, progress: Float): Float = columnWidth(groups[groupOfColumn[column]], progress)

    fun groupLeft(index: Int, progress: Float): Float = left(groups[index], progress)

    fun groupWidth(index: Int, progress: Float): Float = columnWidth(groups[index], progress) * groups[index].count

    fun total(progress: Float): Float = lerp(totalBefore.toFloat(), to.columns.toFloat(), progress)

    private fun left(group: Place, progress: Float) = lerp(group.firstBefore.toFloat(), group.first.toFloat(), progress)

    private fun columnWidth(group: Place, progress: Float) =
        lerp(group.countBefore.toFloat(), group.count.toFloat(), progress) / group.count

    private class Place(val firstBefore: Int, val countBefore: Int, val first: Int, val count: Int)
}

/** Whether the halls are the same in both, and only some of them were folded or unfolded. */
internal fun CalendarLayout.differsOnlyInFolding(other: CalendarLayout): Boolean =
    groups.map { it.group } == other.groups.map { it.group } &&
        groups.zip(other.groups).any { (a, b) -> a is HallGroup.Collapsed != b is HallGroup.Collapsed }

/** The group that contains [column], counted from the left and possibly between two columns. */
internal fun CalendarLayout.groupAt(column: Float): HallGroup? =
    groups.lastOrNull { it.firstColumn <= column } ?: groups.firstOrNull()

/** Where [column] of [from] is in this layout, or as close to it as possible if its hall is folded or gone. */
internal fun CalendarLayout.sameColumn(column: Float, from: CalendarLayout): Float {
    val before = from.groupAt(column) ?: return 0f
    val same = groups.find { it.group == before.group }
    if (same != null) return same.firstColumn + (column - before.firstColumn).coerceIn(0f, same.columnCount - 1f)
    // The next hall that is still there.
    val following = from.groups.dropWhile { it != before }.map { it.group }
    return groups.firstOrNull { it.group in following }?.firstColumn?.toFloat() ?: columns.toFloat()
}

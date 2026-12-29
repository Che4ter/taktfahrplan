package app.taktfahrplan.buildlogic

private val versionPattern = Regex("""(\d{1,2})\.(\d{1,2})\.(\d{1,2})(?:-beta\.(\d{1,2}))?""")

/** Higher than the number of any test version. */
private const val FINISHED = 99

/**
 * `1.2.3` becomes `1020399` and the test version `1.2.3-beta.4` becomes `1020304`. So a higher version always has a higher
 * code, and a finished one comes after its test versions. Up to 0.4.0 the code was `10203`, which is always lower.
 */
internal fun versionCodeOf(versionName: String): Int {
    val parts = versionPattern.matchEntire(versionName)?.groupValues?.drop(1)
    val test = parts?.last()?.toIntOrNull()
    require(parts != null && (test == null || test in 1..<FINISHED)) {
        "taktfahrplan in libs.versions.toml must be such as 1.2.3 or 1.2.3-beta.4 with parts up to 99, but is $versionName"
    }
    val (major, minor, patch) = parts.map { it.toIntOrNull() ?: 0 }
    return major * 1_000_000 + minor * 10_000 + patch * 100 + (test ?: FINISHED)
}

package app.taktfahrplan.feature.settings

/** Stands in for the system. [refusing] leaves a choice without effect. */
internal class FakeLanguageSettings(
    var language: AppLanguage = AppLanguage.System,
    private val refusing: Boolean = false,
) : LanguageSettings {
    val chosen = mutableListOf<AppLanguage>()

    override fun current() = language

    override fun choose(language: AppLanguage) {
        chosen += language
        if (!refusing) this.language = language
    }
}

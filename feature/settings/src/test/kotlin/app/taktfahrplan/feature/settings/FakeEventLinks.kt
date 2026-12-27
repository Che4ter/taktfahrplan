package app.taktfahrplan.feature.settings

/** Stands in for the system, which at first opens links in this app. */
internal class FakeEventLinks(var opener: LinkOpener = LinkOpener.ThisApp) : EventLinks {
    val openedSettings = mutableListOf<LinkOpener>()

    override fun current() = opener

    override fun openSettings(of: LinkOpener) {
        openedSettings += of
    }
}

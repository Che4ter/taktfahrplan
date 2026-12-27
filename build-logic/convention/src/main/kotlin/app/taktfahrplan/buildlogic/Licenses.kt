package app.taktfahrplan.buildlogic

import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import groovy.json.JsonOutput
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedArtifactResult
import org.gradle.api.attributes.Attribute
import org.gradle.api.attributes.AttributeContainer
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.kotlin.dsl.register
import org.w3c.dom.Element
import java.io.File
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

private const val APACHE = "Apache License 2.0"
private const val BSD = "BSD 3-Clause License"

/** The end of each address that a POM may name, without the ending of the file. */
private val KNOWN_LICENSES = mapOf(
    "apache.org/licenses/LICENSE-2.0" to APACHE,
    "opensource.org/licenses/BSD-3-Clause" to BSD,
)

/** Libraries whose own POM names no license, looked up by hand. */
private val LOOKED_UP = mapOf(
    // From its parent com.google.guava:guava-parent:26.0-android.
    "com.google.guava:listenablefuture" to APACHE,
)

/** Copyright lines that belong to a license and are missing in the archive, from the source of the library. */
private val COPYRIGHTS = mapOf(
    "androidx.datastore:datastore-preferences-external-protobuf" to "Copyright 2008 Google Inc. All rights reserved.",
    "androidx.glance:glance-appwidget-external-protobuf" to "Copyright 2008 Google Inc. All rights reserved.",
)

/** What is in the APK without being a library of its own. */
private val publicSuffixList get() = LicenseSection(
    name = "Mozilla Public License 2.0",
    libraries = listOf("Public Suffix List (in com.squareup.okhttp3)"),
    text = listOf("The source is at https://publicsuffix.org/list/public_suffix_list.dat.") + paragraphs(textOf("MPL-2.0")),
)
private const val ICONS = "Material Symbols"

private val LICENSE_FILE = Regex("""(.*/)?(LICENSE|LICENCE|COPYING)(\.txt|\.md)?""", RegexOption.IGNORE_CASE)
private val NOTICE_FILE = Regex("""(.*/)?NOTICE(\.txt|\.md)?""", RegexOption.IGNORE_CASE)

/** Puts `licenses.json` with the licenses of all libraries in the APK into the assets of each variant. */
internal fun Project.generateLicenses(android: ApplicationAndroidComponentsExtension) = android.onVariants { variant ->
    val name = variant.name.replaceFirstChar(Char::uppercase)
    val runtime = variant.runtimeConfiguration
    val artifacts = runtime.incoming
        .artifactView { componentFilter { it is ModuleComponentIdentifier } }
        .artifacts.resolvedArtifacts
        // A library is there twice if others ask for two of its capabilities.
        .map { all -> all.distinctBy { it.file }.sortedBy { it.id.componentIdentifier.displayName } }
    val poms = configurations.create("${variant.name}LicensePoms") {
        isCanBeConsumed = false
        isTransitive = false
        copyAttributes(runtime.attributes, attributes)
        dependencies.addAllLater(
            artifacts.map { all -> all.map { this@generateLicenses.dependencies.create("${it.id.componentIdentifier.displayName}@pom") } },
        )
    }
    val task = tasks.register<GenerateLicenses>("generate${name}Licenses") {
        libraries.set(artifacts.map { all -> all.map { it.id.componentIdentifier.displayName } })
        archives.from(artifacts.map { all -> all.map(ResolvedArtifactResult::getFile) })
        this.poms.from(poms)
    }
    variant.sources.assets?.addGeneratedSourceDirectory(task, GenerateLicenses::assets)
}

private fun copyAttributes(from: AttributeContainer, to: AttributeContainer) = from.keySet().forEach { key ->
    @Suppress("UNCHECKED_CAST") // reason: the key comes from the same container as the value
    to.attribute(key as Attribute<Any>, from.getAttribute(key) as Any)
}

private data class LicenseSection(val name: String, val libraries: List<String>, val text: List<String>)

@CacheableTask
internal abstract class GenerateLicenses : DefaultTask() {
    /** `group:name:version` of each of the [archives], in the same order. */
    @get:Input
    abstract val libraries: ListProperty<String>

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val archives: ConfigurableFileCollection

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val poms: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val assets: DirectoryProperty

    @TaskAction
    fun generate() {
        val apache = textOf("Apache-2.0")
        val pomsByName = poms.files.associateBy(File::getName)
        val files = libraries.get().zip(archives.files).also {
            check(it.size == libraries.get().size) { "${libraries.get()} do not match ${archives.files}" }
        }
        val licenses = files.map { (library, archive) ->
            val (group, name, version) = library.split(':')
            val module = "$group:$name"
            val license = pomsByName["$name-$version.pom"]?.let(::licenseIn) ?: LOOKED_UP[module]
                ?: throw GradleException("No known license for $library. Look it up and add it to Licenses.kt.")
            val text = when (license) {
                APACHE -> apache
                else -> archive.textsOf(LICENSE_FILE).firstOrNull()
                    ?: throw GradleException("$library comes without the text of its license ($license).")
            }
            LicenseSection(license, listOf("$module $version"), listOfNotNull(COPYRIGHTS[module]) + paragraphs(text))
        } + LicenseSection(APACHE, listOf(ICONS), paragraphs(apache))
        val notices = files.flatMap { (library, archive) ->
            archive.textsOf(NOTICE_FILE).map { LicenseSection("Notice", listOf(library), paragraphs(it)) }
        }
        val sections = licenses.groupBy { it.name to it.text }.map { (key, same) ->
            LicenseSection(key.first, same.flatMap { it.libraries }.distinct().sorted(), key.second)
        } + publicSuffixList + notices
        val json = JsonOutput.toJson(sections.map { mapOf("name" to it.name, "libraries" to it.libraries, "text" to it.text) })
        assets.file("licenses.json").get().asFile.apply { parentFile.mkdirs() }.writeText(json)
    }

    private fun licenseIn(pom: File): String? {
        val factory = DocumentBuilderFactory.newInstance()
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        val urls = factory.newDocumentBuilder().parse(pom).getElementsByTagName("license").let { nodes ->
            (0 until nodes.length).map { (nodes.item(it) as Element).getElementsByTagName("url").item(0)?.textContent.orEmpty() }
        }
        if (urls.isEmpty()) return null
        // More than one would need a decision which of them applies.
        val url = urls.singleOrNull() ?: throw GradleException("${pom.name} names several licenses: $urls")
        return KNOWN_LICENSES.entries.firstOrNull { url.trim().removeSuffix(".txt").endsWith(it.key) }?.value
            ?: throw GradleException("${pom.name} names a license that Licenses.kt does not know: $url")
    }

    private fun File.textsOf(name: Regex): List<String> = ZipFile(this).use { zip ->
        zip.entries().asSequence()
            .filter { !it.isDirectory && name.matches(it.name) }
            .map { zip.getInputStream(it).reader().readText() }
            .toList()
    }
}

private fun textOf(license: String): String =
    checkNotNull(GenerateLicenses::class.java.getResource("/licenses/$license.txt")).readText()

/** Joins the lines of each paragraph, because their width fits no phone. */
private fun paragraphs(text: String): List<String> = text.split(Regex("""\n\s*\n"""))
    .map { paragraph -> paragraph.lines().joinToString(" ", transform = String::trim).trim() }
    .filter(String::isNotEmpty)

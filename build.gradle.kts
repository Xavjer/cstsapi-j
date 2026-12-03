// CSTS API (CCSDS 921.1 framework, issues 1 and 2, and Monitored Data 922.1): ESA's esa/cstsapi-j
// 2.0.13 built with Gradle and Java 25 instead of Maven and Java 8 (Xavjer/sleapi-j roadmap P8.3).
import javax.inject.Inject

plugins {
    `java-library`
    `maven-publish`
    alias(libs.plugins.bnd)
}

description = "Cross Support Transfer Service API"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
    withSourcesJar()
}

sourceSets {
    main {
        // the jASN1 classes of the ASN.1 modules (b1: framework issue 1, b2: issue 2), kept in the
        // repository; checkGeneratedAsn1 makes sure they match the modules
        java.srcDir("src-gen/main/java")
    }
}

val asn1Compiler = configurations.create("asn1Compiler") {
    isCanBeConsumed = false
    isCanBeResolved = true
}

dependencies {
    // the generated classes and the JAXB configuration classes are part of the API
    api(libs.jasn1)
    api(libs.jaxb.api)
    implementation(libs.commons.lang3)
    runtimeOnly(libs.jaxb.impl)
    // PackageUtils uses OSGi when it runs in a framework
    compileOnly(libs.osgi.core)

    testImplementation(libs.junit)

    asn1Compiler(libs.jasn1.compiler)
}

// CI writes the checksums of everything the build resolves (gradle/verification-metadata.xml)
tasks.register("resolveDependencies") {
    description = "Resolves every configuration the build uses."
    val all = files(
        configurations.compileClasspath,
        configurations.runtimeClasspath,
        configurations.testCompileClasspath,
        configurations.testRuntimeClasspath,
        asn1Compiler,
    )
    inputs.files(all)
    doLast {
        logger.lifecycle("${all.files.size} files resolved")
    }
}

// TEMPORARY (to be removed): for a local analysis of the failing tests
tasks.register("printTestRuntimeClasspath") {
    val cp = configurations.testRuntimeClasspath.get().incoming.files
    inputs.files(cp)
    doLast { println(cp.files.joinToString(":")) }
}

tasks.withType<JavaCompile>().configureEach {
    options.release = 25
    options.encoding = "UTF-8"
}

tasks.test {
    useJUnit()
    // the classes Maven Surefire ran
    include("**/Test*.class", "**/*Test.class", "**/*Tests.class", "**/*TestCase.class")
    exclude("**/*$*.class")
    maxHeapSize = "1g"
    testLogging {
        events("failed", "skipped")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

// OSGi bundle as before (maven-bundle-plugin): the same symbolic name and exports; the jASN1
// compiler and ANTLR are no longer part of it (only the generation needs them)
val packageVersion = version.toString().substringBefore("-") // as upstream: the API version, 2.0.13
tasks.jar {
    extensions.configure<aQute.bnd.gradle.BundleTaskExtension> {
        bnd(
            """
            Bundle-SymbolicName: esa.egos.csts.api
            Bundle-Name: CSTS API
            -exportcontents: esa.*;version=$packageVersion,b1.*;version=$packageVersion,b2.*;version=$packageVersion
            Import-Package: *
            Main-Class: esa.egos.csts.api.main.Slecsexe
            -noextraheaders: true
            -reproducible: true
            -removeheaders: Private-Package
            -noimportjava: true
            """.trimIndent()
        )
    }
}

// ------------------------------------------------------------------ generated ASN.1 code

/** Runs the jASN1 compiler as the Maven build did: one run per issue of the framework. */
abstract class GenerateAsn1 @Inject constructor(
    private val exec: ExecOperations,
    private val files: FileSystemOperations,
) : DefaultTask() {
    @get:Classpath
    abstract val compilerClasspath: ConfigurableFileCollection

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val issue1: ConfigurableFileCollection

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val issue2: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun generate() {
        val out = outputDirectory.get().asFile
        files.delete { delete(out) }
        out.mkdirs()
        for ((prefix, modules) in listOf("b1" to issue1, "b2" to issue2)) {
            exec.javaexec {
                classpath(compilerClasspath)
                mainClass = "com.beanit.jasn1.compiler.Compiler"
                args("-o", out.path, "-p", prefix, "-f")
                args(modules.files.map { it.path })
            }
        }
    }
}

/** Fails if the classes in src-gen are not those the compiler generates from the modules. */
abstract class CheckGeneratedAsn1 : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val generated: DirectoryProperty

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val committed: DirectoryProperty

    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun check() {
        val generatedRoot = generated.get().asFile
        val committedRoot = committed.get().asFile
        fun tree(root: File) = root.walkTopDown().filter { it.isFile }.associateBy { it.relativeTo(root).invariantSeparatorsPath }
        val expected = tree(generatedRoot)
        val actual = tree(committedRoot)
        val differences = (expected.keys + actual.keys).sorted().mapNotNull { path ->
            val e = expected[path]
            val a = actual[path]
            when {
                e == null -> "not generated: $path"
                a == null -> "missing in src-gen: $path"
                !e.readBytes().contentEquals(a.readBytes()) -> "differs: $path"
                else -> null
            }
        }
        report.get().asFile.writeText(differences.joinToString("\n", postfix = "\n"))
        if (differences.isNotEmpty()) {
            throw GradleException(
                "src-gen/main/java does not match the ASN.1 modules (${differences.size} files), " +
                    "regenerate it with ./gradlew updateGeneratedAsn1:\n" + differences.take(20).joinToString("\n")
            )
        }
    }
}

val asn1 = "src/main/resources/asn1"
val generateAsn1 = tasks.register<GenerateAsn1>("generateAsn1") {
    description = "Generates the jASN1 classes of the ASN.1 modules into the build directory."
    compilerClasspath.from(asn1Compiler)
    issue1.from("$asn1/922.1-B-1.asn", "$asn1/921x1r2[Draft_20160901]_ASN.1.ori.asn", "$asn1/ISP1-CREDENTIALS.asn")
    issue2.from("$asn1/922.1-B-1.asn", "$asn1/ISP1-CREDENTIALS.asn", "src/main/resources/asn1_b2/SFW_B2_ASN1.asn")
    outputDirectory = layout.buildDirectory.dir("generated/asn1")
}

val checkGeneratedAsn1 = tasks.register<CheckGeneratedAsn1>("checkGeneratedAsn1") {
    description = "Checks that src-gen/main/java is what the jASN1 compiler generates."
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    generated = generateAsn1.flatMap { it.outputDirectory }
    committed = layout.projectDirectory.dir("src-gen/main/java")
    report = layout.buildDirectory.file("reports/generated-asn1.txt")
}

tasks.register<Sync>("updateGeneratedAsn1") {
    description = "Replaces src-gen/main/java with the classes the jASN1 compiler generates."
    from(generateAsn1)
    into("src-gen/main/java")
}

tasks.check {
    dependsOn(checkGeneratedAsn1)
}

// ------------------------------------------------------------------ release assets

// The POM of the GitHub release assets (workflow release); the fork publishes no other way.
publishing {
    publications {
        create<MavenPublication>("maven") {
            from(components["java"])
            pom {
                name = "CSTS API"
                description = project.description
                url = "https://github.com/Xavjer/cstsapi-j"
                licenses {
                    license {
                        name = "European Space Agency Public License (ESA-PL) Weak Copyleft (Type 2) v2.4"
                        url = "https://essr.esa.int/license/european-space-agency-public-license-v2-4-weak-copyleft-type-2"
                    }
                }
                scm {
                    url = "https://github.com/Xavjer/cstsapi-j"
                }
            }
        }
    }
}

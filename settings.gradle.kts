// The CSTS API of ESA (esa/cstsapi-j), built with Gradle in this fork (Xavjer/sleapi-j roadmap P8.3).
pluginManagement {
    // bnd is a plain Maven Central artifact; without this it would come through the plugin portal's
    // mirror of Central, which fails now and then
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        mavenCentral()
    }
}

rootProject.name = "csts.api"

pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // The site's address follows the organisation's name. The owner of the repository being built is tried first,
        // so a rename needs no change here, and then the usual one, so forks can build too.
        listOfNotNull(System.getenv("GITHUB_REPOSITORY_OWNER"), providers.gradleProperty("githubOwner").get())
            .map { it.lowercase() }.distinct().forEach { owner ->
                maven("https://$owner.github.io/shoal-common/") {
                    name = "shoalCommon-$owner"
                    content { includeGroup("io.github.shoalapps.common") }
                }
            }
    }
}

rootProject.name = "CuttleNotes"
include(":app")
include(":core")
include(":desktop")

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
    }
}

rootProject.name = "Vibecodear"

include(":app", ":core", ":design_system", ":database", ":projects", ":export", ":agent_instructions", ":credentials", ":github_sync", ":blueprint", ":architecture", ":planning")

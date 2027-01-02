pluginManagement {
    repositories {
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        mavenCentral()
        maven("https://repo.papermc.io/repository/maven-public/") {
            name = "papermc"
        }
        maven("https://repo.momirealms.net/releases/") {
            name = "momirealms"
            content { includeGroup("net.momirealms") }
        }
        maven("https://repo.extendedclip.com/releases/") {
            name = "placeholderapi"
            content { includeGroup("me.clip") }
        }
        maven("https://jitpack.io/") {
            name = "jitpack"
            content { includeGroup("com.github.MilkBowl") }
        }
    }
}

rootProject.name = "SMPTags"

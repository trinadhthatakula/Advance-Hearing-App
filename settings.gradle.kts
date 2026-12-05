pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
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

// These constraints apply to Gradle plugins, lint and annotation processors. A constraint
// upgrades a module only when a tool actually requests it and permits newer versions.
gradle.lifecycle.beforeProject {
    val fixedToolDependencies = listOf(
        "com.google.guava:guava:33.8.0-jre",
        "org.bouncycastle:bcprov-jdk18on:1.87",
        "org.bouncycastle:bcpkix-jdk18on:1.87",
        "org.bitbucket.b_c:jose4j:0.9.7",
        "org.jdom:jdom2:2.0.6.1",
        "org.apache.commons:commons-lang3:3.22.0",
        "org.apache.httpcomponents:httpclient:4.5.14",
    )
    val toolingConstraints = configurations.dependencyScope("toolingSecurityConstraints").get()
    for (module in fixedToolDependencies) {
        buildscript.dependencies.constraints.add("classpath", module)
        dependencies.constraints.add(toolingConstraints.name, module)
    }
    configurations.configureEach {
        if (isCanBeResolved) {
            extendsFrom(toolingConstraints)
        }
    }
}

rootProject.name = "AdvanceHearing"
include(":app")

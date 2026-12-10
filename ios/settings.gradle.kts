pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositories { google(); mavenCentral() } }
rootProject.name = "ReMeshIOS"
include(":shared", ":composeApp")
project(":shared").projectDir = file("../shared")

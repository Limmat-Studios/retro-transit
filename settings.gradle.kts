pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositories { google(); mavenCentral() } }
rootProject.name = "retro-transit"
include(":lib:retro", ":lib:transit")
listOf("newyork", "tokyo", "london", "barcelona", "paris").forEach { include(":apps:$it") }

plugins {
    id("org.jetbrains.kotlin.jvm")
    application
}
kotlin {
    compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    sourceSets.main {
        kotlin.srcDir("../app/src/main/java/bo/caserit/nativeapp")
        kotlin.include("Market.kt", "Server.kt", "Database.kt", "StateSchema.kt")
    }
}
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
dependencies {
    val localJson = providers.gradleProperty("jsonTestJar")
    if (localJson.isPresent) implementation(files(localJson.get()))
    else implementation("org.json:json:20240303")
    implementation("org.postgresql:postgresql:42.7.15")
    testImplementation("junit:junit:4.13.2")
}
application { mainClass.set("bo.caserit.server.ServerKt") }
tasks.named<JavaExec>("run") { workingDir = rootProject.projectDir }

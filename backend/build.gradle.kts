plugins { kotlin("jvm"); kotlin("plugin.serialization"); application }
kotlin { jvmToolchain(21) }
application { mainClass.set("techbuild.ServerKt") }
val ktor = "3.3.1"
dependencies {
    implementation(project(":shared"))
    listOf("core", "netty", "content-negotiation", "auth", "auth-jwt", "status-pages", "call-logging").forEach { implementation("io.ktor:ktor-server-$it-jvm:$ktor") }
    implementation("io.ktor:ktor-serialization-kotlinx-json-jvm:$ktor")
    implementation("org.jetbrains.exposed:exposed-core:0.61.0")
    implementation("org.jetbrains.exposed:exposed-jdbc:0.61.0")
    implementation("org.jetbrains.exposed:exposed-json:0.61.0")
    implementation("org.postgresql:postgresql:42.7.7")
    implementation("com.zaxxer:HikariCP:6.3.0")
    implementation("org.flywaydb:flyway-core:11.7.2")
    implementation("org.flywaydb:flyway-database-postgresql:11.7.2")
    implementation("org.mindrot:jbcrypt:0.4")
    implementation("org.apache.pdfbox:pdfbox:3.0.5")
    implementation("ch.qos.logback:logback-classic:1.5.18")
    testImplementation(kotlin("test-junit5"))
    testImplementation("io.ktor:ktor-server-test-host-jvm:$ktor")
    testRuntimeOnly("org.junit.jupiter:junit-jupiter-engine:5.10.1")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.10.1")
}
tasks.test { useJUnitPlatform { excludeTags("integration") } }
tasks.register<Test>("securityIntegrationTest") {
    description="Security HTTP/DB checks against an isolated PostgreSQL database"
    group="verification"
    testClassesDirs=sourceSets.test.get().output.classesDirs
    classpath=sourceSets.test.get().runtimeClasspath
    useJUnitPlatform { includeTags("integration") }
    doFirst { require(!System.getenv("TEST_DB_URL").isNullOrBlank()) { "Set TEST_DB_URL to a separate disposable PostgreSQL database" } }
}

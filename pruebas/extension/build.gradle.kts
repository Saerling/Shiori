// Extensión de mentira para medir la búsqueda global y el lector sin depender de ninguna web (.github/scripts/consumo.sh).
// Son 8 paquetes con 3 fuentes cada uno, como quien tiene varias extensiones. Hablan con el servidor de pruebas/servidor.py.
// Se compila contra las clases de Shiori: antes hay que correr «gradle assembleSilencio» en la raíz.
plugins {
    id("com.android.application") version "8.7.3"
    id("org.jetbrains.kotlin.android") version "2.0.21"
}
android {
    namespace = "prueba"
    compileSdk = 35
    defaultConfig { minSdk = 26; targetSdk = 35; versionCode = 1; versionName = "1.4.1" }
    buildFeatures { buildConfig = true }
    flavorDimensions += "n"
    productFlavors {
        for (n in 1..8) create("p$n") {
            dimension = "n"
            applicationId = "eu.kanade.tachiyomi.extension.es.prueba$n"
            buildConfigField("int", "GRUPO", "$n")
            manifestPlaceholders["nombre"] = "Tachiyomi: Prueba $n"
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17"; freeCompilerArgs += "-Xskip-metadata-version-check" }
    lint { checkReleaseBuilds = false }
}
configurations.all { exclude(group = "org.jetbrains.kotlin", module = "kotlin-stdlib-jdk8") }
dependencies {
    compileOnly(files("../../app/build/tmp/kotlin-classes/silencio"))
    compileOnly("com.squareup.okhttp3:okhttp:5.3.2")
    compileOnly("io.reactivex:rxjava:1.3.8")
    compileOnly("org.jsoup:jsoup:1.23.2")
    compileOnly("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")
}

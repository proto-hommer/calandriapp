import com.google.protobuf.gradle.proto
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.protobuf)
}

android {
    namespace = "io.github.protohommer.meshpaper"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "io.github.protohommer.calandriapp"
        buildConfigField("boolean", "DEMO", "false")
        buildConfigField("boolean", "BETA", "false")
        buildConfigField("boolean", "PUENTE", "false")
        minSdk = 26
        targetSdk = 37
        versionCode = 61
        versionName = "2.5.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Firma de publicacion: la clave vive FUERA del repo (por defecto en ~/calandriapp-firma,
    // o donde diga la variable CALANDRIAPP_FIRMA). Sin ese archivo, el release sale sin firmar.
    val firma = Properties().apply {
        val f = file(System.getenv("CALANDRIAPP_FIRMA") ?: "${System.getProperty("user.home")}/calandriapp-firma/keystore.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    val firmaBeta = Properties().apply {
        val f = file("${System.getProperty("user.home")}/.config/whiplash/calandria-beta.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    signingConfigs {
        if (firmaBeta.getProperty("storeFile") != null) create("beta") {
            storeFile = file(firmaBeta.getProperty("storeFile"))
            storePassword = firmaBeta.getProperty("storePassword")
            keyAlias = firmaBeta.getProperty("keyAlias")
            keyPassword = firmaBeta.getProperty("keyPassword")
        }
        if (firma.getProperty("storeFile") != null) create("release") {
            storeFile = file(firma.getProperty("storeFile"))
            storePassword = firma.getProperty("storePassword")
            keyAlias = firma.getProperty("keyAlias")
            keyPassword = firma.getProperty("keyPassword")
        }
    }

    buildTypes {
        // Variante con datos inventados para las capturas del README. Se instala al lado de la de
        // verdad (otro paquete) y no se publica.
        create("demo") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".demo"
            versionNameSuffix = "-demo"
            buildConfigField("boolean", "DEMO", "true")
            matchingFallbacks += listOf("debug")
        }
        // Beta Whiplash: se instala al lado de la oficial (otro paquete), con nuestra firma y sin auto-actualizar.
        create("beta") {
            initWith(getByName("release"))
            applicationIdSuffix = ".whiplash"
            versionNameSuffix = "-whiplash"
            buildConfigField("boolean", "BETA", "true")
            signingConfig = signingConfigs.findByName("beta")
            matchingFallbacks += listOf("release")
        }
        // Igual a la beta + modo puente SMS (permisos de SMS). SÛlo para el telÈfono que queda de puente:
        // Play Protect bloquea las apps de afuera de la tienda que piden SMS.
        create("puente") {
            initWith(getByName("beta"))
            applicationIdSuffix = ".whiplash"
            versionNameSuffix = "-whiplash-puente"
            buildConfigField("boolean", "PUENTE", "true")
            matchingFallbacks += listOf("release")
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            optimization {
                // Apagada: con la optimizacion de R8 el release se cerraba al abrir
                // (IllegalAccessError en clases de Kotlin reempaquetadas). Probado en un moto e22.
                enable = false
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    sourceSets {
        getByName("main") {
            // SubmÛdulo meshtastic/protobufs (fijado al commit que usa el firmware del nodo)
            proto { srcDir("../protobufs") }
        }
    }
}

protobuf {
    protoc { artifact = libs.protoc.get().toString() }
    generateProtoTasks {
        all().forEach { task ->
            task.builtins {
                create("java") { option("lite") }
                create("kotlin") { option("lite") }
            }
        }
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.protobuf.kotlin.lite)
    implementation(libs.zxing.core)
    implementation(libs.zxing.embedded) { isTransitive = false } // solo la pantalla de escaneo; core va arriba
    implementation(libs.osmdroid.android)
    implementation(libs.androidx.core.splashscreen)
    implementation(files("libs/brouter-1.7.10-ro.jar")) // motor de rutas BRouter (MIT), ver libs/brouter-LICENSE.txt
    implementation(libs.haze) // vidrio esmerilado: desenfoca lo que hay detr√°s de los paneles (Android 12+)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
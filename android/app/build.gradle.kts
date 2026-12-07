plugins {
    id("com.android.application")
}

android {
    namespace = "br.com.aaki.zap"
    compileSdk = 37

    defaultConfig {
        applicationId = "br.com.aaki.zap"
        minSdk = 26
        targetSdk = 36
        versionCode = 5
        versionName = "1.1.3"
    }

    buildTypes {
        // Assinada com a chave de teste do PC: serve para instalar pelo APK do site.
        // Para a Play Store, troque por uma chave própria (keystore fora do repositório).
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// O editor é o mesmo do site: copia site/app.html e o ícone para dentro do APK.
val copiaWeb by tasks.registering(Copy::class) {
    from(rootProject.file("../site")) { include("app.html", "icon.svg") }
    into(layout.projectDirectory.dir("src/main/assets/web"))
}
tasks.named("preBuild") { dependsOn(copiaWeb) }

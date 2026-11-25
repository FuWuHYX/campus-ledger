plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.fuwuhyx.campusledger"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.fuwuhyx.campusledger"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            // 启用 AGP 9 的 R8 代码压缩（含资源优化）；无反射入口，依赖自带 consumer rules
            optimization {
                enable = true
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    testOptions {
        unitTests {
            // 演示数据生成器的 JVM 单元测试只用到 android.util.Log，返回默认值即可
            isReturnDefaultValues = true
        }
    }
}

dependencies {
    implementation(libs.activity.ktx)
    implementation(libs.appcompat)
    implementation(libs.constraintlayout)
    implementation(libs.material)
    testImplementation(libs.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
}
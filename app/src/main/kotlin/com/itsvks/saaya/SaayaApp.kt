package com.itsvks.saaya

import android.app.Application
import android.content.Context
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.annotation.ComponentScan
import org.koin.core.annotation.KoinApplication
import org.koin.core.annotation.Module
import org.koin.plugin.module.dsl.startKoin

@KoinApplication
class SaayaApp : Application() {
    override fun onCreate() {
        super.onCreate()

        startKoin<SaayaApp> {
            androidLogger()
            androidContext(this@SaayaApp)
        }
    }
}

val Context.sandboxDirectory get() = filesDir.resolveSibling("sandbox")

@Module
@ComponentScan("com.itsvks.saaya")
object SaayaModule

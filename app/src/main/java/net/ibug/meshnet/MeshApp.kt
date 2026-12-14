package net.ibug.meshnet

import android.app.Application
import net.ibug.meshnet.core.MeshCore

class MeshApp : Application() {
    override fun onCreate() {
        super.onCreate()
        MeshCore.init(this)
    }
}

package com.averythin.world

import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.averythin.world.ui.GameUpdates
import com.averythin.world.ui.Platform

/** Phone only (the PC version has no Application): gives the pause menu an Update window and looks for a new version at start-up. */
class AverythinApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val u = ApkUpdater(this)
        Platform.updates = u
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(a: Activity, b: Bundle?) { if (a is MainActivity) u.attach(a) }
            override fun onActivityDestroyed(a: Activity) { if (a is MainActivity) u.detach(a) }
            override fun onActivityStarted(a: Activity) {}
            override fun onActivityResumed(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivityStopped(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
        })
        u.check(true)
    }
}

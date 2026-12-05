package com.drillcalc.app.data

/** Where the app keeps its saved text: SharedPreferences on Android, NSUserDefaults on the iPhone. */
interface KeyValueStore {
    fun getString(key: String): String?

    /** Written without waiting for the disk; [AppViewModel.flush] runs when the app goes to the background. */
    fun putString(key: String, value: String)
}

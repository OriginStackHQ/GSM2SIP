package com.callagent.gateway

import android.content.Context
import android.content.SharedPreferences

/**
 * Where the gateway keeps its state: device-protected (DE) storage.
 *
 * Credential-encrypted storage — the default for getSharedPreferences() and
 * filesDir — stays locked after a reboot until someone enters the PIN, so a
 * gateway that kept its SIP settings there could not start until then.  A
 * phone sitting at home after a power cut would stay offline.  DE storage is
 * available from LOCKED_BOOT_COMPLETED on, which is what lets the app run
 * before the first unlock (android:directBootAware in the manifest).
 */
object Storage {
    /** Main settings: SIP server, credentials, own numbers, toggles. */
    const val GATEWAY = "gateway"

    fun de(context: Context): Context =
        if (context.isDeviceProtectedStorage) context
        else context.createDeviceProtectedStorageContext()

    fun prefs(context: Context, name: String = GATEWAY): SharedPreferences =
        de(context).getSharedPreferences(name, Context.MODE_PRIVATE)

    fun filesDir(context: Context): java.io.File = de(context).filesDir
}

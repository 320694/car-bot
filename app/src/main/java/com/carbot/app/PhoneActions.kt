package com.carbot.app

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.Settings
import android.telecom.TelecomManager

// Bluetooth and phone calls. Each function returns false when it could not act.
@SuppressLint("MissingPermission")
class PhoneActions(private val context: Context, private val launch: (Intent) -> Unit) {
    private fun has(permission: String) =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun open(intent: Intent): Boolean =
        runCatching { launch(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

    fun run(action: String, arg: String): Boolean = runCatching {
        when (action) {
            // Android shows a confirmation; apps cannot switch Bluetooth silently
            "btOn" -> if (Build.VERSION.SDK_INT < 31 || has(Manifest.permission.BLUETOOTH_CONNECT)) {
                open(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            } else open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            "btSettings" -> open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            "number" -> call(arg)
            "name" -> findNumber(arg)?.let { call(it) } ?: false
            "last" -> lastNumber()?.let { call(it) } ?: false
            "recent" -> open(Intent(Intent.ACTION_VIEW).setType(CallLog.Calls.CONTENT_TYPE))
            "answer" -> answer()
            "hangup" -> hangUp()
            "navigate" -> open(Intent(Intent.ACTION_VIEW, Uri.parse("https://waze.com/ul?navigate=yes&q=" + Uri.encode(arg))))
            "search" -> open(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(arg))))
            else -> false
        }
    }.getOrDefault(false)

    private fun call(number: String): Boolean {
        val action = if (has(Manifest.permission.CALL_PHONE)) Intent.ACTION_CALL else Intent.ACTION_DIAL
        return open(Intent(action, Uri.fromParts("tel", number, null)))
    }

    private fun findNumber(name: String): String? {
        if (!has(Manifest.permission.READ_CONTACTS)) return null
        val uri = Uri.withAppendedPath(
            ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI, Uri.encode(name)
        )
        val columns = arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER)
        val order = ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY + " DESC"
        return context.contentResolver.query(uri, columns, null, null, order)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }

    private fun lastNumber(): String? {
        if (!has(Manifest.permission.READ_CALL_LOG)) return null
        val columns = arrayOf(CallLog.Calls.NUMBER)
        return context.contentResolver.query(
            CallLog.Calls.CONTENT_URI, columns, null, null, CallLog.Calls.DATE + " DESC"
        )?.use { if (it.moveToFirst()) it.getString(0)?.ifBlank { null } else null }
    }

    @Suppress("DEPRECATION")
    private fun answer(): Boolean {
        if (!has(Manifest.permission.ANSWER_PHONE_CALLS)) return false
        context.getSystemService(TelecomManager::class.java).acceptRingingCall()
        return true
    }

    @Suppress("DEPRECATION")
    private fun hangUp(): Boolean {
        if (Build.VERSION.SDK_INT < 28 || !has(Manifest.permission.ANSWER_PHONE_CALLS)) return false
        return context.getSystemService(TelecomManager::class.java).endCall()
    }
}

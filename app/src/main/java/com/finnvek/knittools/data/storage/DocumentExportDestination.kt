package com.finnvek.knittools.data.storage

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process
import android.provider.DocumentsContract

internal fun Uri.isWritableExportDocument(context: Context): Boolean =
    scheme == ContentResolver.SCHEME_CONTENT &&
        DocumentsContract.isDocumentUri(context, this) &&
        context.checkUriPermission(this, Process.myPid(), Process.myUid(), Intent.FLAG_GRANT_WRITE_URI_PERMISSION) ==
        PackageManager.PERMISSION_GRANTED

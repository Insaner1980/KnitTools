package com.finnvek.knittools.audit;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.os.Process;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Collections;

/** A separate-UID recipient with no dependency on the target APK runtime. */
public class AuditPart16ShareReceiver extends Activity {
    private InputStream input;
    private BroadcastReceiver continuation;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            Intent request = getIntent();
            Uri uri = request.getClipData().getItemAt(0).getUri();
            // This separate test process cannot use the target app's AndroidX compatibility helpers.
            @SuppressWarnings("deprecation")
            Object stream = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                    ? request.getParcelableExtra(Intent.EXTRA_STREAM, Uri.class)
                    : request.getParcelableExtra(Intent.EXTRA_STREAM);
            if (!uri.equals(stream)) {
                throw new IllegalArgumentException("Expected a matching shared stream");
            }
            input = getContentResolver().openInputStream(uri);
            if (getIntent().getBooleanExtra("hold", false)) {
                BroadcastReceiver receiver = new BroadcastReceiver() {
                    @Override public void onReceive(Context context, Intent intent) { readAndFinish(); }
                };
                IntentFilter filter = new IntentFilter(getPackageName() + ".CONTINUE");
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    registerReceiver(receiver, filter, RECEIVER_EXPORTED);
                } else {
                    registerReceiver(receiver, filter);
                }
                continuation = receiver;
                reply("opened", null, null, false, false);
            } else {
                readAndFinish();
            }
        } catch (Exception failure) {
            reply("failed", null, failure.getClass().getSimpleName(), false, false);
            finish();
        }
    }

    private void readAndFinish() {
        try {
            byte[] contents;
            try (InputStream stream = input; ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                input = null;
                byte[] buffer = new byte[1024];
                int count;
                while ((count = stream.read(buffer)) != -1) bytes.write(buffer, 0, count);
                contents = bytes.toByteArray();
            }
            boolean denied = false;
            try (InputStream other = getContentResolver().openInputStream(Uri.parse(getIntent().getStringExtra("other")))) {
                if (other != null) other.read();
            } catch (SecurityException expected) { denied = true; }
            boolean writeDenied = false;
            Uri shared = getIntent().getClipData().getItemAt(0).getUri();
            try (android.os.ParcelFileDescriptor ignored = getContentResolver().openFileDescriptor(shared, "rw")) {
                // Opening is sufficient to detect an unintended write grant.
            } catch (SecurityException expected) { writeDenied = true; }
            reply("read", contents, null, denied, writeDenied);
        } catch (Exception failure) {
            reply("failed", null, failure.getClass().getSimpleName(), false, false);
        } finally { finish(); }
    }

    private void reply(String stage, byte[] bytes, String failure, boolean otherDenied, boolean writeDenied) {
        // Return only the delivered stream so the test can check it across UIDs even before API 33.
        Bundle stream = getIntent().getExtras();
        if (stream == null) return;
        stream.keySet().retainAll(Collections.singleton(Intent.EXTRA_STREAM));
        sendBroadcast(new Intent(getIntent().getStringExtra("replyAction"))
            .setPackage(getIntent().getStringExtra("owner"))
            .putExtras(stream)
            .putExtra("stage", stage).putExtra("bytes", bytes).putExtra("failure", failure)
            .putExtra("uid", Process.myUid()).putExtra("otherDenied", otherDenied).putExtra("writeDenied", writeDenied));
    }

    @Override public void onDestroy() {
        if (continuation != null) unregisterReceiver(continuation);
        try { if (input != null) input.close(); } catch (Exception ignored) {
            // Best-effort teardown must not replace the share result already reported to the test.
        }
        super.onDestroy();
    }
}

package com.airia.drone.ui.activity;

import android.app.Activity;
import android.content.Intent;
import android.hardware.usb.UsbManager;
import android.os.Bundle;
import android.view.View;

import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.tencent.mars.xlog.Log;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * This activity will launch when a USB accessory is attached and attempt to connect to the USB
 * accessory.
 */
public class DJIConnectionControlActivity extends Activity {

    public static final String ACCESSORY_ATTACHED = "com.dji.ux.sample.ACCESSORY_ATTACHED";

    private AtomicBoolean doing=new AtomicBoolean(false);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(new View(this));
        if (!BaseActivity.isAppInForeground()) {
            startActivity(new Intent(this, LaunchActivity.class));
            Log.e("TEST", "-life- connection activity  start launchActivity");
        }

        if(doing.compareAndSet(false,true)) {
            AiriaThreadPoolManager.execute(new Runnable() {
                @Override
                public void run() {
                    Intent usbIntent = getIntent();
                    finish();
                    try {
                        Thread.sleep(2000);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    if (usbIntent != null) {
                        String action = usbIntent.getAction();
                        if (UsbManager.ACTION_USB_ACCESSORY_ATTACHED.equals(action)) {
                            Intent attachedIntent = new Intent();
                            Log.e("TEST", "-life- connection activity  send BroadCast");
                            attachedIntent.setAction(ACCESSORY_ATTACHED);
                            sendBroadcast(attachedIntent);

                        }
                    }
                    doing.set(false);
                }
            });

        }
    }
}
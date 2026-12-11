package com.airia.drone.payload.page;

import android.widget.Spinner;
import android.widget.AdapterView;
import android.view.View;
import android.widget.ArrayAdapter;
import com.airia.drone.ui.adapter.SpinnerAdapter;
import java.lang.Math;
import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.RadioButton;
import android.widget.TextView;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.Switch;
import com.airia.drone.payload.data.PlReqDevModeControl;

import androidx.appcompat.app.AppCompatActivity;

import com.airia.drone.R;
import com.airia.drone.payload.data.AiriaCMDType;
import com.airia.drone.payload.core.PlManager;
import com.alibaba.fastjson.JSON;
import kotlin.text.Charsets;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.ToastUtils;
import com.tencent.mars.xlog.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;

public class LidarSettingActivity extends AppCompatActivity{
    private static String[] sTokenDef = new String[] {
        "26168880eb7b328d",
        "93102a86d17ad0b5",
        "51158c38381ec84a",
        "e340107d5f2ac00a",
        "cad3ee62d3b4f2fe"
    };

    private LinearLayout ll_socket;
    private TextView tv_step;
    private RadioGroup rg_connection_type;
    private EditText et_token;
    private Spinner sp_token;

    private Switch switch_server_content;

    private File exe_file;

    private Process process;

    public static void start(Activity activity) {
        activity.startActivity(new Intent(activity, LidarSettingActivity.class));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_lidar_setting);

        ll_socket = findViewById(R.id.ll_socket);
        et_token = findViewById(R.id.et_token);
        sp_token = findViewById(R.id.sp_token);
        sp_token.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                String chosenToken = sTokenDef[position];
                et_token.setText(chosenToken);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });
        SpinnerAdapter sp_token_adapter = new SpinnerAdapter(this, R.layout.spinner_checked_black_text,
                sTokenDef, sp_token);
        sp_token_adapter.setDropDownViewResource(R.layout.spinner_item_layout);
        sp_token.setAdapter(sp_token_adapter);
        int randomIndex = (int)(Math.random() * sTokenDef.length);
        sp_token.setSelection(randomIndex);

        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        switch_server_content = findViewById(R.id.switch_server_content);
        switch_server_content.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                try {
                    boolean isWired = rg_connection_type.getCheckedRadioButtonId() == R.id.rb_wired;
                    if (isChecked) {
                        if (isWired) {
                            AiriaThreadPoolManager.execute(new Runnable() {
                                @Override
                                public void run() {
                                    try {
                                        String exe_path = "data/data/com.airia.drone.zhiying/natapp";
                                        Log.i("########", "exe_path:" + exe_path);
                                        copyBigDataToSD(exe_path);
                                        exe_file = new File(exe_path);
                                        if (!exe_file.exists()) {
                                            Log.d("########", "exe_file not exists");
                                        }
                                        exe_file.setExecutable(true, true);
                                        execCmd(exe_path, " -authtoken=" + et_token.getText().toString());
                                        Log.e("########", "execCmd");
                                    } catch (IOException e1) {
                                        e1.printStackTrace();
                                        Log.e("########", "exe_file not exists exception" + e1.getMessage());
                                        //ToastUtils.setResultToToast("进程创建失败");
                                    }
                                }
                            });
                        } else {
                            String token = et_token.getText().toString();
                            if (token.isEmpty()) {
                                ToastUtils.setResultToToast("请输入token");
                                return;
                            }
                            PlReqDevModeControl reqDevModeControl = PlReqDevModeControl.build(PlReqDevModeControl.CMD_OPEN, token);
                            String content = JSON.toJSONString(reqDevModeControl);
                            PlManager.getInstance().send(AiriaCMDType.CMD_31.CMDType, content.getBytes(Charsets.UTF_8), null, null);
                        }
                    } else {
                        if (isWired) {
                            if (process != null) {
                                process.destroy();
                            }
                        } else {
                            String token = et_token.getText().toString();
                            if (token.isEmpty()) {
                                ToastUtils.setResultToToast("请输入token");
                                return;
                            }
                            PlReqDevModeControl reqDevModeControl = PlReqDevModeControl.build(PlReqDevModeControl.CMD_CLOSE, token);
                            String content = JSON.toJSONString(reqDevModeControl);
                            PlManager.getInstance().send(AiriaCMDType.CMD_31.CMDType, content.getBytes(Charsets.UTF_8), null, null);
                        }
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
        });

        tv_step = findViewById(R.id.tv_step);

        rg_connection_type = findViewById(R.id.rg_connection_type);
        rg_connection_type.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                if (checkedId == R.id.rb_wired) {
                    tv_step.setText("Step1. 确认遥控器连接互联网；\nStep2. 数据线连接遥控器和雷达USB2.0口；\nStep3. 遥控器端打开usb调试模式；\nStep 4. 输入远程token");
                } else {
                    tv_step.setText("Step1. 盒子插入 SIM 卡");
                }
            }
        });
        rg_connection_type.check(R.id.rb_wired);
    }

    private void execCmd(String cmd, String docx) throws IOException {
        Runtime runtime = Runtime.getRuntime();
        process = runtime.exec(cmd + docx);
        Log.e("########", cmd + docx);
        InputStream is = process.getInputStream();
        InputStreamReader isr = new InputStreamReader(is);
        BufferedReader br = new BufferedReader(isr);
        String line = null;
        while (null != (line = br.readLine())) {
            Log.e("########", line);
        }
        try {
            process.waitFor();
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                switch_server_content.setChecked(false);
            }
        });
        ToastUtils.setResultToToast("请核对token是否正确！");
    }

    private void copyBigDataToSD(String strOutFileName) throws IOException {
        InputStream myInput;
        OutputStream myOutput = new FileOutputStream(strOutFileName);
        myInput = this.getAssets().open("natapp");
        byte[] buffer = new byte[1024];
        int length = myInput.read(buffer);
        while (length > 0) {
            myOutput.write(buffer, 0, length);
            length = myInput.read(buffer);
        }
        myOutput.flush();
        myInput.close();
        myOutput.close();
    }

    @Override
    protected void onStop() {
        super.onStop();
        /*if (process != null){
            process.destroy();
        }*/
    }

    @Override
    protected void onPause() {
        super.onPause();
        /*if (process != null){
            process.destroy();
        }*/
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (process != null){
            process.destroy();
        }
    }
}

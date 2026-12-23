package com.airia.drone.ui.activity;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;

import com.airia.drone.R;
import com.fczw.aipatrol.util.SharedPreferencesUtil;
import com.fczw.aipatrol.util.ToastUtils;
import com.tencent.mars.xlog.Log;
import android.widget.RadioGroup;
import com.airia.drone.application.App;


public class SettingActivity extends BaseActivity implements View.OnClickListener {
    private String TAG = getClass().getSimpleName();
    private int FILE_SELECT_CODE = 12;
    private EditText et_server_port;
    private EditText et_image_server_port;
    private EditText et_live_stream_url;

    private Button btn_save_setting;
    private CheckBox cb_default_login;
    private CheckBox cb_upload_origin_photo;
    private CheckBox cb_login_verify_code;
    private CheckBox cb_http_encrypt;

    private String originalFlightCenterUrl = null;
    private String originalImageCenterUrl = null;
    private String originaLiveStreamUrl = null;
    private boolean originalChecked_login = false;
    private boolean originalChecked_upload = false;

    private int checkedCount = 0;
    private int checkedSpecialCount = 0;

    private AlertDialog alert;

    private int count = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_setting);
        findViewById(R.id.tv_setting_back).setOnClickListener(this);
        et_server_port = findViewById(R.id.et_server_port);
        et_image_server_port = findViewById(R.id.et_image_server_port);
        et_live_stream_url = findViewById(R.id.et_live_stream_url);

        btn_save_setting = findViewById(R.id.btn_save_setting);
        btn_save_setting.setOnClickListener(this);
        cb_default_login = findViewById(R.id.cb_default_login);
        cb_upload_origin_photo =
                findViewById(R.id.cb_upload_origin_photo);

        if (!TextUtils.isEmpty(SharedPreferencesUtil.getSpDefaultServerPort(this))) {
            originalFlightCenterUrl = SharedPreferencesUtil.getSpDefaultServerPort(this);
            et_server_port.setText(originalFlightCenterUrl);
        }
        if (!TextUtils.isEmpty(SharedPreferencesUtil.getDefaultImageServerPort(this))) {
            originalImageCenterUrl = SharedPreferencesUtil.getDefaultImageServerPort(this);
            et_image_server_port.setText(originalImageCenterUrl);
        }
        if (!TextUtils.isEmpty(SharedPreferencesUtil.getSpDefaultLiveStreamUrl(this))) {
            originaLiveStreamUrl = SharedPreferencesUtil.getSpDefaultLiveStreamUrl(this);
            et_live_stream_url.setText(originaLiveStreamUrl);
        }

        if (SharedPreferencesUtil.getSpDefaultUserLogin(this) == null) {
            SharedPreferencesUtil.setSpDefaultUserLogin(this, false);
            originalChecked_login = false;
            cb_default_login.setChecked(false);
        } else {
            originalChecked_login = SharedPreferencesUtil.getSpDefaultUserLogin(this);
            cb_default_login.setChecked(originalChecked_login);
        }
        cb_default_login.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                checkedCount++;
            }
        });
        if (SharedPreferencesUtil.getSpUploadOriginal(this) == null) {
            SharedPreferencesUtil.setSpUploadOriginal(this, false);
            originalChecked_upload = false;
            cb_upload_origin_photo.setChecked(false);
        } else {
            originalChecked_upload = SharedPreferencesUtil.getSpUploadOriginal(this);
            cb_upload_origin_photo.setChecked(originalChecked_upload);
        }
        cb_upload_origin_photo.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                checkedCount++;
            }
        });
        count = 0;
        checkedCount = 0;
        checkedSpecialCount = 0;
        cb_http_encrypt =
                findViewById(R.id.cb_http_encrypt);
        cb_http_encrypt.setChecked(SharedPreferencesUtil.getSpEnableHttpCrypt(this));
        cb_login_verify_code = findViewById(R.id.cb_login_verify_code);
        cb_login_verify_code.setChecked(SharedPreferencesUtil.getSpEnableVerifyCode(this));
        cb_login_verify_code.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                checkedSpecialCount++;
                if (checkedSpecialCount > 5) {
                    cb_http_encrypt.setVisibility(View.VISIBLE);
                }
            }
        });

        RadioGroup rg_protocal = findViewById(R.id.setting_rg_protocal);
        rg_protocal.check(SharedPreferencesUtil.getPayloadProtocalMop() ? R.id.setting_rb_mop : R.id.setting_rb_payload);
        rg_protocal.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                SharedPreferencesUtil.setPayloadProtocalMop(checkedId == R.id.setting_rb_mop);
                ToastUtils.setResultToToast("重启App后生效");
            }
        });

        CheckBox cb_ignore_pl_sp = findViewById(R.id.cb_ignore_pl_sp);
        cb_ignore_pl_sp.setChecked(SharedPreferencesUtil.getIgnorePlResp());
        cb_ignore_pl_sp.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                SharedPreferencesUtil.setIgnorePlResp(isChecked);
                ToastUtils.setResultToToast("重启App后生效");
            }
        });

        CheckBox cb_yanshi = findViewById(R.id.cb_yanshi);
        cb_yanshi.setChecked(SharedPreferencesUtil.getYanshi());
        cb_yanshi.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                SharedPreferencesUtil.setYanshi(isChecked);
                ToastUtils.setResultToToast("重启App后生效");
            }
        });
    }

    private boolean isConfigChanged() {
        if (et_server_port.getText() != null &&
                !et_server_port.getText().toString().equals(SharedPreferencesUtil.getSpDefaultServerPort(this))) {
            Log.i(TAG, "isConfigChanged: 11");
            return true;
        }
        if (et_image_server_port.getText() != null &&
                !et_image_server_port.getText().toString().equals(SharedPreferencesUtil.getDefaultImageServerPort(this))) {
            Log.i(TAG, "isConfigChanged: 12");
            return true;
        }
        if (et_live_stream_url.getText() != null &&
                !et_live_stream_url.getText().toString().equals(SharedPreferencesUtil.getSpDefaultLiveStreamUrl(this))) {
            Log.i(TAG, "isConfigChanged: 13");
            return true;
        }

        Log.i(TAG, "isConfigChanged: " + (cb_upload_origin_photo.isChecked() != SharedPreferencesUtil.getSpUploadOriginal(this)) +
                " " + (cb_default_login.isChecked() != SharedPreferencesUtil.getSpDefaultUserLogin(this)) +
                " " + (cb_http_encrypt.isChecked() != SharedPreferencesUtil.getSpEnableHttpCrypt(this)) +
                " " + (cb_login_verify_code.isChecked() != SharedPreferencesUtil.getSpEnableVerifyCode(this)));

        return cb_upload_origin_photo.isChecked() != SharedPreferencesUtil.getSpUploadOriginal(this)
                || cb_default_login.isChecked() != SharedPreferencesUtil.getSpDefaultUserLogin(this) ||
                cb_http_encrypt.isChecked() != SharedPreferencesUtil.getSpEnableHttpCrypt(this) ||
                cb_login_verify_code.isChecked() != SharedPreferencesUtil.getSpEnableVerifyCode(this);

    }


    @Override
    public void onBackPressed() {
        Log.i(getClass().getSimpleName(), "退出设置");
        if (isConfigChanged()) {
            alert = new AlertDialog.Builder(SettingActivity.this)
                    .setTitle("配置更改确认")
                    .setMessage("配置已发生更改,确认本次保存?")
                    .setPositiveButton("保存", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            if (et_server_port.getText() == null ||
                                    et_server_port.getText().toString().isEmpty()) {
                                ToastUtils.setResultToToast("请填写飞控平台服务器地址");
                                return;
                            }
                            if (et_image_server_port.getText() == null ||
                                    et_image_server_port.getText().toString().isEmpty()) {
                                ToastUtils.setResultToToast("请填写图片中心服务器地址");
                                return;
                            }
                            if (et_live_stream_url.getText() == null ||
                                    et_live_stream_url.getText().toString().isEmpty()) {
                                ToastUtils.setResultToToast("请填写推流服务器地址");
                                return;
                            }
                            SharedPreferencesUtil.setSpDefaultLiveStreamUrl(SettingActivity.this,
                                    et_live_stream_url.getText().toString().trim());

                            SharedPreferencesUtil.setSpDefaultImageServerPort(SettingActivity.this,
                                    et_image_server_port.getText().toString().trim());
                            SharedPreferencesUtil.setSpDefaultServerPort(SettingActivity.this,
                                    et_server_port.getText().toString().trim());
                            SharedPreferencesUtil.setSpDefaultUserLogin(SettingActivity.this,
                                    cb_default_login.isChecked());
                            SharedPreferencesUtil.setSpUploadOriginal(SettingActivity.this,
                                    cb_upload_origin_photo.isChecked());
                            SharedPreferencesUtil.setSpEnableHttpCrypt(SettingActivity.this, cb_http_encrypt.isChecked());
                            SharedPreferencesUtil.setSpEnableVerifyCode(SettingActivity.this, cb_login_verify_code.isChecked());
                            alert.dismiss();
                            finish();
                        }
                    }).setNegativeButton("放弃", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            alert.dismiss();
                            finish();
                        }
                    }).show();
        } else {
            super.onBackPressed();
        }
    }


    @Override
    public void onClick(View v) {
        switch (v.getId()) {
            case R.id.tv_setting_back:
                onBackPressed();
                break;
            case R.id.btn_save_setting:
                if (et_server_port.getText() == null || et_server_port.getText().toString().isEmpty()) {
                    ToastUtils.setResultToToast("请选择飞控中心服务器地址");
                    return;
                }
                if (et_image_server_port.getText() == null || et_image_server_port.getText().toString().isEmpty()) {
                    ToastUtils.setResultToToast("请选择图片中心服务器地址");
                    return;
                }
                if (et_live_stream_url.getText() == null || et_live_stream_url.getText().toString().isEmpty()) {
                    ToastUtils.setResultToToast("请选择推流服务器地址");
                    return;
                }
                SharedPreferencesUtil.setSpDefaultLiveStreamUrl(SettingActivity.this,
                        et_live_stream_url.getText().toString().trim());
                SharedPreferencesUtil.setSpDefaultImageServerPort(SettingActivity.this,
                        et_image_server_port.getText().toString().trim());
                SharedPreferencesUtil.setSpDefaultServerPort(this, et_server_port.getText().toString().trim());
                SharedPreferencesUtil.setSpDefaultUserLogin(this, cb_default_login.isChecked());
                SharedPreferencesUtil.setSpUploadOriginal(this,
                        cb_upload_origin_photo.isChecked());
                SharedPreferencesUtil.setSpEnableHttpCrypt(SettingActivity.this, cb_http_encrypt.isChecked());
                SharedPreferencesUtil.setSpEnableVerifyCode(SettingActivity.this, cb_login_verify_code.isChecked());
                ToastUtils.setResultToToast("保存成功");
                break;
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (alert != null && alert.isShowing()) {
            alert.dismiss();
        }
    }
}
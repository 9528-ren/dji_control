package com.airia.drone.ui.finddrone;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import com.airia.drone.R;
import com.airia.drone.data.AiriaDroneStatus;
import com.airia.drone.ui.finddrone.calback.FindDroneCallback;
import com.amap.api.maps.model.LatLng;
import com.fczw.aipatrol.util.QRCodeGenerator;

import java.lang.ref.WeakReference;


public class LocationFragment extends Fragment {

    private View rootview;
    private WeakReference<Context> weakReference;
    private RelativeLayout fragment_btn_area1;
    private RelativeLayout fragment_btn_area2;
    private ImageView image_location_qrc;
    private Location location_share = null;

    private ImageView btn_location_share;
    private ImageButton btn_locaiton_drone;
    private ImageButton btn_location_device;
    private LatLng remoteLocation = null;
    private LatLng aircarftLocation = null;
    private int currentIndex = 0; // 当前界面下标

    private static String TAG = "LocationFragment";

    private FindDroneCallback findDroneCallback;

    public LocationFragment(FindDroneCallback findDroneCallback) {
        this.findDroneCallback = findDroneCallback;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        rootview = inflater.inflate(R.layout.fragment_drone_tools, container, false);
        weakReference = new WeakReference<>(getContext());
        return rootview;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        fragment_btn_area1 = rootview.findViewById(R.id.location_area1);
        fragment_btn_area2 = rootview.findViewById(R.id.location_area2);

        fragment_btn_area1.setVisibility(View.VISIBLE);
        fragment_btn_area2.setVisibility(View.GONE);

        btn_location_share = rootview.findViewById(R.id.btn_location_qrc);
        btn_locaiton_drone = rootview.findViewById(R.id.btn_locaiton_drone);
        btn_location_device = rootview.findViewById(R.id.btn_locaiton_terminal);

        btn_locaiton_drone.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String device = "飞行设备";
                currentIndex = 1;
                aircarftLocation = new LatLng(AiriaDroneStatus.getDroneStatus().latitude, AiriaDroneStatus.getDroneStatus().longitude);
                String lat = String.format("%.7f", aircarftLocation.latitude);
                String lon = String.format("%.7f", aircarftLocation.longitude);
                String alt = String.format("%.2f", AiriaDroneStatus.getDroneStatus().absolutAlt);
                Location location = new Location(device, lat, lon, alt);
                location_share = location;
                setData(location, alt); // 1 表示设置飞行设备的信息
                //地图聚焦
                if(findDroneCallback !=null) {
                    findDroneCallback.updateDroneLocation(aircarftLocation);
                }
            }
        });
        btn_location_device.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String device = "遥控设备";
                currentIndex = 2;
                if (findDroneCallback != null) {
                    remoteLocation = findDroneCallback.getRemoteLocation();
                } else {
                    remoteLocation = new LatLng(27.690469167, 102.16560267);
                }
                String lat = String.format("%.7f", remoteLocation.latitude);
                String lon = String.format("%.7f", remoteLocation.longitude);
                Location location = new Location(device, lat, lon, null);
                location_share = location;
                setData(location, null); // 2 表示设置遥控设备的信息
                //地图聚焦
                if(findDroneCallback !=null) {
                    findDroneCallback.updateRemoteLocation(remoteLocation);
                }
            }
        });

        rootview.findViewById(R.id.location_area2).findViewById(R.id.location_area2).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Log.d(TAG, "onClick: 点击生成二维码");
                if (location_share != null) {
                    LatLng latLng = currentIndex == 1 ? aircarftLocation : remoteLocation;
                    QRCodeGenerator.generateQRCodeFromURI(latLng, 500, 500, new QRCodeGenerator.QRCodeCallBack() {
                        @Override
                        public void onSuccess(Bitmap image) {
                            Log.d(TAG, "onSuccess: 生成成功");
                            rootview.post(() -> {
                                setRightMenuFragment(image);
                            });
                        }

                        @Override
                        public void onError(Exception e) {
                            e.printStackTrace();
                            rootview.post(() -> {
                                Toast.makeText(weakReference.get(), "生成失败", Toast.LENGTH_SHORT).show();
                            });
                        }
                    });
                } else {
                    Toast.makeText(weakReference.get(), "生成二维码失败", Toast.LENGTH_SHORT).show();
                }
            }
        });

    }

    private void setData(Location location, String alt) {
        fragment_btn_area1.setVisibility(View.GONE);
        fragment_btn_area2.setVisibility(View.VISIBLE);
        TextView tv_location_device = rootview.findViewById(R.id.tv_location_device);
        TextView tv_location_latAndlong = rootview.findViewById(R.id.tv_location_latAndlong);
        TextView tv_location_alt = rootview.findViewById(R.id.tv_location_alt);
        if (alt != null) {
            tv_location_alt.setVisibility(View.VISIBLE);
            tv_location_alt.setText("ALT:" + alt + "m");
        } else tv_location_alt.setVisibility(View.GONE);

        tv_location_device.setText(location.getDevicename());
        String latAndlong = "E  " + location.getLat() + " "
                + "N  " + location.getLon();
        tv_location_latAndlong.setText(latAndlong);
    }

    public void setRightMenuFragment(Bitmap bitmap) {
        FragmentManager fragmentManager = getActivity().getSupportFragmentManager();
        Fragment fragment = fragmentManager.findFragmentByTag("QRC");
        if (fragment instanceof RightMenuFragment) {
            fragmentManager.beginTransaction()
                    .remove(fragment)
                    .commit();
            fragmentManager.popBackStack(); // 如果有需要，可以弹出回退栈
        }
        getActivity().getSupportFragmentManager().beginTransaction()
                .add(R.id.flightrecord_right_menu, new RightMenuFragment(bitmap), "QRC")
                .addToBackStack(null)
                .commit();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (btn_location_share != null) btn_location_share = null;
        if (fragment_btn_area1 != null) fragment_btn_area1 = null;
        if (fragment_btn_area2 != null) fragment_btn_area2 = null;
        if (image_location_qrc != null) image_location_qrc = null;
        if (location_share != null) location_share = null;
        if (rootview != null) rootview = null;
        if (weakReference.get() != null) weakReference.clear();
        weakReference = null;
    }

    private class Location {
        public String devicename;
        public String lat;
        public String lon;
        public String alt;

        // 默认构造函数
        public Location() {
        }

        // 带参数的构造函数
        public Location(String devicename, String lat, String lon, String alt) {
            this.devicename = devicename;
            this.lat = lat;
            this.lon = lon;
            this.alt = alt;
        }

        // Getter and Setter for devicename
        public String getDevicename() {
            return devicename;
        }

        public void setDevicename(String devicename) {
            this.devicename = devicename;
        }

        // Getter and Setter for lat
        public String getLat() {
            return lat;
        }

        public void setLat(String lat) {
            this.lat = lat;
        }

        // Getter and Setter for lon
        public String getLon() {
            return lon;
        }

        public void setLon(String lon) {
            this.lon = lon;
        }

        public String getAlt() {
            return alt;
        }

        public void setAlt(String alt) {
            this.alt = alt;
        }

        // Optionally, you can override toString method for better string representation
        @Override
        public String toString() {
            return "Location{" +
                    "devicename='" + devicename + '\'' +
                    ", lat='" + lat + '\'' +
                    ", lon='" + lon + '\'' +
                    '}';
        }
    }
}

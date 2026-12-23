package com.airia.drone.ui.activity;


import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.TextView;

import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.airia.drone.R;
import com.airia.drone.ui.adapter.OriginalPhotoGridAdapter;
import com.airia.drone.ui.adapter.SpacesItemDecoration;
import com.fczw.aipatrol.util.AiriaThreadPoolManager;
import com.fczw.aipatrol.util.GsonUtil;
import com.tencent.mars.xlog.Log;

import java.io.File;
import java.io.FileFilter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.IntFunction;
import java.util.function.Predicate;

/**
 * An example full-screen activity that shows and hides the system UI (i.e.
 * status bar and navigation/system bar) with user interaction.
 */
public class OriginalPhotoCheckActivity extends BaseActivity {

    private TextView btn_back;
    private RecyclerView rcv_original_photo_check_list;
    private String[] targetPaths = null;


    public static void startThisActivity(Context context, String[] originalPhotoFolders) {
        Intent intent = new Intent(context, OriginalPhotoCheckActivity.class);
        intent.putExtra("targetPaths", originalPhotoFolders);
        Log.i("OriginalPhotoCheckActivity", "传递过来的原图路径：" + GsonUtil.getJsonString(originalPhotoFolders));
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_original_photo_check);
        btn_back = findViewById(R.id.tv_original_photo_check_back);
        btn_back.setOnClickListener(v -> {
            finish();
        });
        rcv_original_photo_check_list = findViewById(R.id.rcv_original_photo_check_list);
        if (getIntent() != null) {
            targetPaths = getIntent().getStringArrayExtra("targetPaths");
            Log.i(TAG, "传递过来的原图路径：" + Arrays.toString(targetPaths));
            List<File> imageFiles = new ArrayList<>();
            if (targetPaths != null && targetPaths.length > 0) {
                AiriaThreadPoolManager.execute(new Runnable() {
                    @Override
                    public void run() {
                        for (int i = 0; i < targetPaths.length; i++) {
                            addMatchedFiles(new File(targetPaths[i]), imageFiles);
                        }
                        Log.i(TAG, "一共" + imageFiles.size() + "张照片");
                        File[] picFiles = imageFiles.stream().sorted(new Comparator<File>() {
                            @Override
                            public int compare(File o1, File o2) {
                                long l1 = o1.lastModified();
                                long l2 = o2.lastModified();
                                if (l1 < l2) {
                                    return -1;
                                } else if (l1 == l2) {
                                    return 0;
                                } else {
                                    return 1;
                                }
                            }
                        }).toArray(new IntFunction<File[]>() {
                            @Override
                            public File[] apply(int value) {
                                return new File[imageFiles.size()];
                            }
                        });

                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                GridLayoutManager gridLayoutManager = new GridLayoutManager(
                                        OriginalPhotoCheckActivity.this, 2);
                                OriginalPhotoGridAdapter photoGridAdapter =
                                        new OriginalPhotoGridAdapter(OriginalPhotoCheckActivity.this, picFiles);
                                rcv_original_photo_check_list.addItemDecoration(new SpacesItemDecoration(8));
                                rcv_original_photo_check_list.setLayoutManager(gridLayoutManager);
                                rcv_original_photo_check_list.setAdapter(photoGridAdapter);
                            }
                        });
                    }
                });
            }
        }
    }


    private void addMatchedFiles(File file, List<File> tmp2Files) {
        File[] childFiles = file.listFiles();
        if (childFiles != null) {
            for (File childFile : childFiles) {
                if (childFile.getName().contains(".JPG")) {
                    tmp2Files.add(childFile);
                } else if (childFile.isDirectory() && childFile.list() != null) {
                    Arrays.stream(childFile.listFiles(new FileFilter() {
                        @Override
                        public boolean accept(File pathname) {
                            return pathname.isDirectory();
                        }
                    })).forEach(file1 -> {
                        addMatchedFiles(file1, tmp2Files);
                    });
                    Arrays.stream(childFile.listFiles(new FileFilter() {
                        @Override
                        public boolean accept(File pathname1) {
                            return pathname1.isFile();
                        }
                    })).filter(new Predicate<File>() {
                        @Override
                        public boolean test(File file2) {
                            return file2.getName().contains(".JPG");
                        }
                    }).sorted(new Comparator<File>() {
                        @Override
                        public int compare(File o1, File o2) {
                            long l1 = o1.lastModified();
                            long l2 = o2.lastModified();
                            if (l1 < l2) {
                                return -1;
                            } else if (l1 == l2) {
                                return 0;
                            } else {
                                return 1;
                            }
                        }
                    }).forEach(file3 -> {
                        tmp2Files.add(file3);
                    });
                }
            }
        }
    }
}
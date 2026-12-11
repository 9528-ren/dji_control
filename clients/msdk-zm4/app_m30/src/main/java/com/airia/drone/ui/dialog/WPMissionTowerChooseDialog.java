package com.airia.drone.ui.dialog;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.ExpandableListView;

import androidx.appcompat.widget.SearchView;

import com.airia.drone.R;

public class WPMissionTowerChooseDialog extends CustomDialog {

    public WPMissionTowerChooseDialog(Context context, int width, int height) {
        super(context, width, height, R.layout.dialog_line_tower_chose, Gravity.CENTER);
        SearchView sv_line_name = findViewById(R.id.sv_line_name);
        ExpandableListView expandableListView_dialog_line_tower_chose
                = findViewById(R.id.expandableListView_dialog_line_tower_chose);
        expandableListView_dialog_line_tower_chose.setOnChildClickListener(new ExpandableListView.OnChildClickListener() {
            @Override
            public boolean onChildClick(ExpandableListView parent, View v, int groupPosition, int childPosition, long id) {
                return false;
            }
        });
        sv_line_name.setFocusable(false);
        sv_line_name.clearFocus();
        sv_line_name.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
            @Override
            public boolean onQueryTextSubmit(String query) {

//                List<FilePointData> searchedFilePointDatas = new ArrayList<>();
//                for (FilePointData filePointData : totalFilePointData) {
//                    if (filePointData.fit(query)) {
//                        searchedFilePointDatas.add(filePointData);
//                    }
//                }
//                runOnUiThread(new Runnable() {
//                    @Override
//                    public void run() {
//                        pointFileMapAdapter.updateDatas(searchedFilePointDatas);
//                    }
//                });


                return false;
            }

            @Override
            public boolean onQueryTextChange(String newText) {
//                if (TextUtils.isEmpty(newText)) {
//                    runOnUiThread(new Runnable() {
//                        @Override
//                        public void run() {
//                            pointFileMapAdapter.updateDatas(totalFilePointData);
//                        }
//                    });
//                }
                return false;
            }
        });





    }

}

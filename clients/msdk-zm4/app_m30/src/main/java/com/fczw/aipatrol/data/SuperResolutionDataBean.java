package com.fczw.aipatrol.data;

import java.util.List;

/**
 * {
 * 	"rsr_images_info":	{
 * 		"capture_region":	{
 * 			"left":	0.430208,
 * 			"top":	0.030556,
 * 			"right":	0.546875,
 * 			"bottom":	0.460417,
 * 			"row_num":	6,
 * 			"column_num":	1
 *                },
 * 		"fpv_image":	{
 * 			"file_name":	"DJI_20221214141953_0000_W.JPG",
 * 			"file_index":	9961573,
 * 			"sub_index":	0
 *        },
 * 		"zoom_images":	[{
 * 				"file_name":	"DJI_20221214141954_0001_SUPR.JPG",
 * 				"file_index":	9961573,
 * 				"sub_index":	1
 *            }, {
 * 				"file_name":	"DJI_20221214141955_0002_SUPR.JPG",
 * 				"file_index":	9961573,
 * 				"sub_index":	2
 *            }, {
 * 				"file_name":	"DJI_20221214141956_0003_SUPR.JPG",
 * 				"file_index":	9961573,
 * 				"sub_index":	3
 *            }, {
 * 				"file_name":	"DJI_20221214141957_0004_SUPR.JPG",
 * 				"file_index":	9961573,
 * 				"sub_index":	4
 *            }, {
 * 				"file_name":	"DJI_20221214141958_0005_SUPR.JPG",
 * 				"file_index":	9961573,
 * 				"sub_index":	5
 *            }, {
 * 				"file_name":	"DJI_20221214141959_0006_SUPR.JPG",
 * 				"file_index":	9961573,
 * 				"sub_index":	6
 *            }]* 	}
 * }
 */
public class SuperResolutionDataBean {

    private Rsr_images_info rsr_images_info;

    public void setRsr_images_info(Rsr_images_info rsr_images_info) {
        this.rsr_images_info = rsr_images_info;
    }

    public Rsr_images_info getRsr_images_info() {
        return rsr_images_info;
    }

    public static class Rsr_images_info {

        private Capture_region capture_region;
        private Fpv_image fpv_image;
        private List<Zoom_images> zoom_images;

        public void setCapture_region(Capture_region capture_region) {
            this.capture_region = capture_region;
        }

        public Capture_region getCapture_region() {
            return capture_region;
        }

        public void setFpv_image(Fpv_image fpv_image) {
            this.fpv_image = fpv_image;
        }

        public Fpv_image getFpv_image() {
            return fpv_image;
        }

        public void setZoom_images(List<Zoom_images> zoom_images) {
            this.zoom_images = zoom_images;
        }

        public List<Zoom_images> getZoom_images() {
            return zoom_images;
        }

        public static class Capture_region {

            private double left;
            private double top;
            private double right;
            private double bottom;
            private int row_num;
            private int column_num;

            public void setLeft(double left) {
                this.left = left;
            }

            public double getLeft() {
                return left;
            }

            public void setTop(double top) {
                this.top = top;
            }

            public double getTop() {
                return top;
            }

            public void setRight(double right) {
                this.right = right;
            }

            public double getRight() {
                return right;
            }

            public void setBottom(double bottom) {
                this.bottom = bottom;
            }

            public double getBottom() {
                return bottom;
            }

            public void setRow_num(int row_num) {
                this.row_num = row_num;
            }

            public int getRow_num() {
                return row_num;
            }

            public void setColumn_num(int column_num) {
                this.column_num = column_num;
            }

            public int getColumn_num() {
                return column_num;
            }

        }

        public static class Fpv_image {

            private String file_name;
            private long file_index;
            private int sub_index;

            public void setFile_name(String file_name) {
                this.file_name = file_name;
            }

            public String getFile_name() {
                return file_name;
            }

            public void setFile_index(long file_index) {
                this.file_index = file_index;
            }

            public long getFile_index() {
                return file_index;
            }

            public void setSub_index(int sub_index) {
                this.sub_index = sub_index;
            }

            public int getSub_index() {
                return sub_index;
            }

        }

        public static class Zoom_images {

            private String file_name;
            private long file_index;
            private int sub_index;

            public void setFile_name(String file_name) {
                this.file_name = file_name;
            }

            public String getFile_name() {
                return file_name;
            }

            public void setFile_index(long file_index) {
                this.file_index = file_index;
            }

            public long getFile_index() {
                return file_index;
            }

            public void setSub_index(int sub_index) {
                this.sub_index = sub_index;
            }

            public int getSub_index() {
                return sub_index;
            }

        }

    }
}

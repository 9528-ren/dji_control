package com.airia.drone.payload.data;


import java.util.List;

public class PlRespReportListInfo {
    private Integer err_code;
    private Integer count;
    private Integer page_num;
    private Integer type;
    private List<PlRespReportItem> reports;

    public PlRespReportListInfo() {
    }

    public Integer getPage_num() {
        return page_num;
    }

    public void setPage_num(Integer page_num) {
        this.page_num = page_num;
    }

    public Integer getType() {
        return type;
    }

    public void setType(Integer type) {
        this.type = type;
    }

    public Integer getErr_code() {
        return err_code;
    }

    public void setErr_code(Integer err_code) {
        this.err_code = err_code;
    }

    public Integer getCount() {
        return count;
    }

    public void setCount(Integer count) {
        this.count = count;
    }

    public List<PlRespReportItem> getReports() {
        return reports;
    }

    public void setReports(List<PlRespReportItem> reports) {
        this.reports = reports;
    }

    @Override
    public String toString() {
        return "PlRespReportListInfo{" +
                "err_code=" + err_code +
                ", count=" + count +
                ", page_num=" + page_num +
                ", type=" + type +
                ", reports=" + reports +
                '}';
    }

    public class PlRespReportItem {
        private Integer id;
        private String name;
        private String gen_time;
        private int pdf;

        public PlRespReportItem() {
        }

        public Integer getId() {
            return id;
        }

        public void setId(Integer id) {
            this.id = id;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getGen_time() {
            return gen_time;
        }

        public void setGen_time(String gen_time) {
            this.gen_time = gen_time;
        }

        public int getPdf() {
            return pdf;
        }

        public void setPdf(int pdf) {
            this.pdf = pdf;
        }

        @Override
        public String toString() {
            return "PlRespReportItem{" +
                    "id=" + id +
                    ", name='" + name + '\'' +
                    ", gen_time='" + gen_time + '\'' +
                    ", pdf='" + pdf + '\'' +
                    '}';
        }
    }
}

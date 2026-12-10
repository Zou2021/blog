package com.zou.blog.model.dto;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

public class ArchiveYearBo implements Serializable {

    private static final long serialVersionUID = -7708428590371307650L;

    private String year;
    private int articleCount;
    private final List<ArchiveBo> months = new ArrayList<>();

    public ArchiveYearBo(String year) {
        this.year = year;
    }

    public String getYear() {
        return year;
    }

    public void setYear(String year) {
        this.year = year;
    }

    public int getArticleCount() {
        return articleCount;
    }

    public List<ArchiveBo> getMonths() {
        return months;
    }

    public void addMonth(ArchiveBo month) {
        months.add(month);
        articleCount += month.getArticleCount();
    }
}

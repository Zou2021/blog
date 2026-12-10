package com.zou.blog.service.miniapp;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import lombok.Getter;

/**
 * 小程序后端的分页结果，字段名与 macros.html 里 pageAdminNav 片段用到的 PageInfo 一致
 * （pages / pageNum / hasPreviousPage / prePage / hasNextPage / nextPage / navigatepageNums），
 * 模板里也可以直接拿 list / total 用。页码从 1 开始。
 */
@Getter
public class MiniappPage<T> {

    /** 与 PageHelper 默认一致，导航条最多显示 8 个页码。 */
    private static final int NAVIGATE_PAGES = 8;

    private final List<T> list;
    private final int pageNum;
    private final int pageSize;
    private final long total;
    private final int pages;
    private final boolean hasPreviousPage;
    private final boolean hasNextPage;
    private final int prePage;
    private final int nextPage;
    private final int[] navigatepageNums;

    public MiniappPage(List<T> list, int pageNum, int pageSize, long total, int pages) {
        this.list = list == null ? Collections.<T>emptyList() : list;
        this.pageNum = Math.max(1, pageNum);
        this.pageSize = Math.max(1, pageSize);
        this.total = Math.max(0, total);
        int computedPages = pages > 0 ? pages : (int) Math.ceil(this.total / (double) this.pageSize);
        this.pages = Math.max(0, computedPages);
        this.hasPreviousPage = this.pageNum > 1;
        this.hasNextPage = this.pageNum < this.pages;
        this.prePage = hasPreviousPage ? this.pageNum - 1 : 1;
        this.nextPage = hasNextPage ? this.pageNum + 1 : this.pageNum;
        this.navigatepageNums = navigate(this.pageNum, this.pages);
    }

    public static <T> MiniappPage<T> empty(int pageNum, int pageSize) {
        return new MiniappPage<T>(new ArrayList<T>(), pageNum, pageSize, 0, 0);
    }

    public boolean isEmpty() {
        return list.isEmpty();
    }

    public int getSize() {
        return list.size();
    }

    /** 与 PageHelper 的 calcNavigatepageNums 相同的居中算法。 */
    private static int[] navigate(int pageNum, int pages) {
        if (pages <= 0) {
            return new int[0];
        }
        if (pages <= NAVIGATE_PAGES) {
            int[] nums = new int[pages];
            for (int i = 0; i < pages; i++) {
                nums[i] = i + 1;
            }
            return nums;
        }
        int[] nums = new int[NAVIGATE_PAGES];
        int start = pageNum - NAVIGATE_PAGES / 2;
        int end = pageNum + NAVIGATE_PAGES / 2;
        if (start < 1) {
            start = 1;
            end = NAVIGATE_PAGES;
        } else if (end > pages) {
            end = pages;
            start = pages - NAVIGATE_PAGES + 1;
        }
        for (int i = 0, n = start; n <= end && i < NAVIGATE_PAGES; i++, n++) {
            nums[i] = n;
        }
        return nums;
    }
}

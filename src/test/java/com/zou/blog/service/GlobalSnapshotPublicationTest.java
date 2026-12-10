package com.zou.blog.service;

import com.zou.blog.model.domain.Menu;
import com.zou.blog.model.domain.Options;
import com.zou.blog.model.dto.MaydayConst;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class GlobalSnapshotPublicationTest {
    @Test
    void replacingOptionsAndMenusNeverClearsInFlightReadersOrMutatesCachedSourceList() {
        Map<String, String> originalOptions = MaydayConst.OPTIONS;
        List<Menu> originalMenus = MaydayConst.MENUS;
        try {
            Options flag = new Options();
            flag.setOptionName("is_install");
            flag.setOptionValue("true");
            MaydayConst.replaceOptions(Collections.singletonList(flag));
            Map<String, String> inFlightOptions = MaydayConst.OPTIONS;
            MaydayConst.replaceOptions(Collections.emptyList());
            assertEquals("true", inFlightOptions.get("is_install"));
            assertThrows(UnsupportedOperationException.class, () -> inFlightOptions.clear());
            List<Menu> cachedMenus = new ArrayList<>();
            cachedMenus.add(new Menu());
            MaydayConst.replaceMenus(cachedMenus);
            List<Menu> inFlightMenus = MaydayConst.MENUS;
            MaydayConst.replaceMenus(Collections.emptyList());
            assertEquals(1, cachedMenus.size());
            assertEquals(1, inFlightMenus.size());
            cachedMenus.clear();
            assertEquals(1, inFlightMenus.size());
        } finally {
            MaydayConst.OPTIONS = originalOptions;
            MaydayConst.MENUS = originalMenus;
        }
    }
}

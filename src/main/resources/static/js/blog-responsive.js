(function () {
    "use strict";

    var COMMENT_LOCATE_PULSE_DURATION_MS = 5000;
    var COMMENT_LOCATE_FRAME_KEY = "__airCommentLocateFrame";
    var COMMENT_LOCATE_TIMER_KEY = "__airCommentLocateTimer";

    function clearCommentLocatePulse(element) {
        if (!element) return;

        if (element[COMMENT_LOCATE_FRAME_KEY]) {
            window.cancelAnimationFrame(element[COMMENT_LOCATE_FRAME_KEY]);
            element[COMMENT_LOCATE_FRAME_KEY] = null;
        }
        if (element[COMMENT_LOCATE_TIMER_KEY]) {
            window.clearTimeout(element[COMMENT_LOCATE_TIMER_KEY]);
            element[COMMENT_LOCATE_TIMER_KEY] = null;
        }

        element.classList.remove("comment-locate-marker-active");
    }

    function showCommentLocatePulse(element) {
        if (!element) return false;

        clearCommentLocatePulse(element);
        element[COMMENT_LOCATE_FRAME_KEY] = window.requestAnimationFrame(function () {
            element[COMMENT_LOCATE_FRAME_KEY] = null;
            element.classList.add("comment-locate-marker-active");
            element[COMMENT_LOCATE_TIMER_KEY] = window.setTimeout(function () {
                clearCommentLocatePulse(element);
            }, COMMENT_LOCATE_PULSE_DURATION_MS);
        });
        return true;
    }

    function showCommentLocatePulseOnce(element, key) {
        if (!element) return false;

        var pulseKey = String(key || "comment-location");
        if (element.getAttribute("data-comment-locate-pulse-key") === pulseKey) {
            return false;
        }

        element.setAttribute("data-comment-locate-pulse-key", pulseKey);
        return showCommentLocatePulse(element);
    }

    window.CommentLocatePulse = {
        clear: clearCommentLocatePulse,
        show: showCommentLocatePulse,
        showOnce: showCommentLocatePulseOnce
    };

    function ready(fn) {
        if (document.readyState === "loading") {
            document.addEventListener("DOMContentLoaded", fn);
        } else {
            fn();
        }
    }

    ready(function () {
        document.querySelectorAll("img").forEach(function (img, index) {
            if (!img.hasAttribute("decoding")) {
                img.setAttribute("decoding", "async");
            }
            if (index > 1 && !img.hasAttribute("loading")) {
                img.setAttribute("loading", "lazy");
            }
        });

        document.querySelectorAll('a[target="_blank"]').forEach(function (link) {
            var rel = (link.getAttribute("rel") || "").split(/\s+/);
            ["noopener", "noreferrer"].forEach(function (item) {
                if (rel.indexOf(item) === -1) {
                    rel.push(item);
                }
            });
            link.setAttribute("rel", rel.join(" ").trim());
        });

        var tableCount = 0;
        document.querySelectorAll(".post-content table, .airjournal-article table, .markdown-body table").forEach(function (table) {
            if (table.parentElement && table.parentElement.classList.contains("responsive-table")) {
                table.setAttribute("data-responsive-table", "true");
                return;
            }
            var wrapper = document.createElement("div");
            wrapper.className = "responsive-table";
            wrapper.setAttribute("tabindex", "0");
            wrapper.setAttribute("role", "region");
            // 区块名称要各不相同（以前每张表都叫英文的 Scrollable table，读屏分不出是哪张）
            tableCount += 1;
            wrapper.setAttribute("aria-label", "表格 " + tableCount);
            wrapper.style.overflowX = "auto";
            wrapper.style.webkitOverflowScrolling = "touch";
            table.setAttribute("data-responsive-table", "true");
            table.parentNode.insertBefore(wrapper, table);
            wrapper.appendChild(table);
        });
    });
})();
